(ns metabase.driver.sap-hana
  (:refer-clojure :exclude [mapv])
  (:require
   [clojure.string :as str]
   [java-time.api :as t]
   [metabase.driver :as driver]
   [metabase.driver-api.core :as driver-api]
   [metabase.driver.common :as driver.common]
   [metabase.driver.sql :as driver.sql]
   [metabase.driver.sql-jdbc.connection :as sql-jdbc.conn]
   [metabase.driver.sql-jdbc.execute :as sql-jdbc.execute]
   [metabase.driver.sql-jdbc.sync :as sql-jdbc.sync]
   [metabase.driver.sql-jdbc.sync.describe-table :as sql-jdbc.describe-table]
   [metabase.driver.sql.query-processor :as sql.qp]
   [metabase.util.date-2 :as u.date]
   [metabase.util.honey-sql-2 :as h2x]
   [metabase.util.i18n :refer [tru]]
   [metabase.util.malli :as mu]
   [metabase.util.performance :refer [mapv]])
  (:import
   (java.sql Connection ResultSet Types)
   (java.time LocalDate LocalDateTime LocalTime OffsetDateTime OffsetTime ZonedDateTime)))

(set! *warn-on-reflection* true)

;; Registriere den SAP HANA Driver als Child von sql-jdbc
(driver/register! :sap-hana, :parent :sql-jdbc)

;; Definiere unterstützte Features für SAP HANA
(doseq [[feature supported?] {:right-join                             true
                              :full-join                              true
                              :regex                                  true
                              :percentile-aggregations                false
                              :advanced-math-expressions              true
                              :standard-deviation-aggregations        true
                              :schemas                                true
                              :datetime-diff                          true
                              :expression-literals                    true
                              :now                                    true
                              :identifiers-with-spaces                true
                              :case-sensitivity-string-filter-options true
                              :index-info                             false
                              :database-routing                       true
                              :describe-default-expr                  true
                              :describe-is-nullable                   true
                              :describe-is-generated                  true}]
  (defmethod driver/database-supports? [:sap-hana feature] [_driver _feature _db] supported?))

;; Schema für Connection Details
(mu/def ::details
  "SAP HANA database details map."
  [:map
   [:host                          {:optional true} [:maybe string?]]
   [:port                          {:optional true} [:maybe integer?]]
   [:database                      {:optional true} [:maybe string?]]
   [:user                          {:optional true} [:maybe string?]]
   [:password                      {:optional true} [:maybe string?]]
   [:schema                        {:optional true} [:maybe string?]]
   [:encrypt                       {:optional true} [:maybe boolean?]]
   [:validateCertificate           {:optional true} [:maybe boolean?]]
   [:hostnameInCertificate         {:optional true} [:maybe string?]]
   [:keyStore                      {:optional true} [:maybe string?]]
   [:keyStorePassword              {:optional true} [:maybe string?]]])

;; Konvertiere Connection Details zu JDBC Spec
(mu/defmethod sql-jdbc.conn/connection-details->spec :sap-hana
  [_driver
   {:keys [host port database user password schema encrypt validateCertificate
           hostnameInCertificate keyStore keyStorePassword]
    :or   {host "localhost", port 30015, database "SYSTEMDB", encrypt true, validateCertificate true}
    :as   details} :- ::details]
  
  (let [base-spec {:classname   "com.sap.db.jdbc.Driver"
                   :subprotocol "sap"
                   :subname     (str "//" host ":" port)}
        
        ;; Baue die JDBC URL zusammen
        jdbc-url (str "jdbc:sap://" host ":" port
                      (when database (str "/" database))
                      "?encrypt=" (if encrypt "true" "false")
                      "&validateCertificate=" (if validateCertificate "true" "false")
                      (when hostnameInCertificate (str "&hostnameInCertificate=" hostnameInCertificate))
                      (when keyStore (str "&keyStore=" keyStore))
                      (when keyStorePassword (str "&keyStorePassword=" keyStorePassword)))]
    
    (merge {:connection-uri jdbc-url}
           (when user {:user user})
           (when password {:password password})
           (when schema {:currentSchema schema})
           (dissoc details :host :port :database :user :password :schema
                   :encrypt :validateCertificate :hostnameInCertificate
                   :keyStore :keyStorePassword))))

;; Teste ob Verbindung möglich ist
(mu/defmethod driver/can-connect? :sap-hana
  [driver
   details :- ::details]
  (sql-jdbc.conn/can-connect? driver details))

;; Start der Woche (SAP HANA verwendet Montag als Start)
(defmethod driver/db-start-of-week :sap-hana
  [_driver]
  :monday)

;; Quote Style für SAP HANA
(defmethod sql.qp/quote-style :sap-hana
  [_driver]
  :ansi)

;; Mapping von SAP HANA Datentypen zu Metabase Basistypen
(def ^:private database-type->base-type
  (sql-jdbc.sync/pattern-based-database-type->base-type
   [[#"TINYINT"      :type/Integer]
    [#"SMALLINT"     :type/Integer]
    [#"INTEGER"      :type/Integer]
    [#"BIGINT"       :type/BigInteger]
    [#"DECIMAL"      :type/Decimal]
    [#"SMALLDECIMAL" :type/Decimal]
    [#"REAL"         :type/Float]
    [#"DOUBLE"       :type/Float]
    [#"FLOAT"        :type/Float]
    [#"CHAR"         :type/Text]
    [#"VARCHAR"      :type/Text]
    [#"NVARCHAR"     :type/Text]
    [#"NCHAR"        :type/Text]
    [#"SHORTTEXT"    :type/Text]
    [#"ALPHANUM"     :type/Text]
    [#"DATE"         :type/Date]
    [#"TIME"         :type/Time]
    [#"SECONDDATE"   :type/DateTime]
    [#"TIMESTAMP"    :type/DateTime]
    [#"BLOB"         :type/*]
    [#"CLOB"        :type/Text]
    [#"NCLOB"       :type/Text]
    [#"TEXT"        :type/Text]
    [#"BINTEXT"     :type/*]
    [#"BOOLEAN"     :type/Boolean]]))

(defmethod sql-jdbc.sync/database-type->base-type :sap-hana
  [_ column-type]
  (database-type->base-type column-type))

;; Aktuelle Zeit
(defmethod sql.qp/current-datetime-honeysql-form :sap-hana
  [_]
  [:current_timestamp])

;; Unix Timestamp Konvertierung
(defmethod sql.qp/unix-timestamp->honeysql [:sap-hana :seconds]
  [_driver _unit field-or-value]
  [:add_seconds [:timestamp '1970-01-01 00:00:00'] field-or-value])

(defmethod sql.qp/unix-timestamp->honeysql [:sap-hana :milliseconds]
  [driver _ field-or-value]
  (sql.qp/unix-timestamp->honeysql driver :seconds (h2x// field-or-value [:inline 1000])))

(defmethod sql.qp/unix-timestamp->honeysql [:sap-hana :microseconds]
  [driver _ field-or-value]
  (sql.qp/unix-timestamp->honeysql driver :seconds (h2x// field-or-value [:inline 1000000])))

;; Date/Time Funktionen
(defmethod sql.qp/date [:sap-hana :default] [_driver _unit expr] expr)

(defmethod sql.qp/date [:sap-hana :minute-of-hour] [_driver _ expr] [::h2x/extract :minute expr])
(defmethod sql.qp/date [:sap-hana :hour-of-day]    [_driver _ expr] [::h2x/extract :hour expr])
(defmethod sql.qp/date [:sap-hana :day-of-month]   [_driver _ expr] [::h2x/extract :day expr])
(defmethod sql.qp/date [:sap-hana :day-of-year]    [_driver _ expr] [::h2x/extract :dayofyear expr])
(defmethod sql.qp/date [:sap-hana :month-of-year]  [_driver _ expr] [::h2x/extract :month expr])
(defmethod sql.qp/date [:sap-hana :year-of-era]    [_driver _ expr] [::h2x/extract :year expr])
(defmethod sql.qp/date [:sap-hana :quarter-of-year] [_driver _ expr] [::h2x/extract :quarter expr])

;; Day of week: SAP HANAs dayofweek() returns 1 (Sunday) to 7 (Saturday)
(defmethod sql.qp/date [:sap-hana :day-of-week]
  [driver _ expr]
  (sql.qp/adjust-day-of-week
   driver
   (h2x/->integer [:dayofweek expr])
   (driver.common/start-of-week-offset driver)))

;; Week of year (ISO)
(defmethod sql.qp/date [:sap-hana :week-of-year-iso]
  [_ _ expr]
  [:week expr])

;; Truncation functions
(defn- trunc
  "Truncate a date/time value to the specified unit."
  [unit expr]
  [:trunc expr (h2x/literal unit)])

(defmethod sql.qp/date [:sap-hana :minute] [_ _ expr] (trunc :mi expr))
(defmethod sql.qp/date [:sap-hana :hour]   [_ _ expr] (trunc :hh expr))
(defmethod sql.qp/date [:sap-hana :day]    [_ _ expr] (trunc :dd expr))
(defmethod sql.qp/date [:sap-hana :month]  [_ _ expr] (trunc :mm expr))
(defmethod sql.qp/date [:sap-hana :quarter] [_ _ expr] (trunc :q expr))
(defmethod sql.qp/date [:sap-hana :year]   [_ _ expr] (trunc :yyyy expr))

;; Week truncation needs special handling
(defmethod sql.qp/date [:sap-hana :week]
  [driver _ expr]
  (sql.qp/adjust-start-of-week driver (partial trunc :ww) expr))

;; Interval addition
(defmethod sql.qp/add-interval-honeysql-form :sap-hana
  [_driver hsql-form amount unit]
  (let [interval-expr (case unit
                        :second  [:seconds amount]
                        :minute  [:minutes amount]
                        :hour    [:hours amount]
                        :day     [:days amount]
                        :week    [:days (h2x/* amount [:inline 7])]
                        :month   [:months amount]
                        :quarter [:months (h2x/* amount [:inline 3])]
                        :year    [:years amount])]
    [:add_interval hsql-form interval-expr]))

;; String functions
(defmethod sql.qp/->honeysql [:sap-hana :substring]
  [driver [_ arg start length]]
  (if length
    [:substring (sql.qp/->honeysql driver arg) (sql.qp/->honeysql driver start) (sql.qp/->honeysql driver length)]
    [:substring (sql.qp/->honeysql driver arg) (sql.qp/->honeysql driver start)]))

(defmethod sql.qp/->honeysql [:sap-hana :concat]
  [driver [_ & args]]
  (into
   [:concat]
   (mapv (partial sql.qp/->honeysql driver) args)))

;; Boolean handling
(defmethod sql.qp/->honeysql [:sap-hana Boolean]
  [_ bool]
  (if bool "TRUE" "FALSE"))

;; Date/Time literal formatting
(defmethod sql.qp/->honeysql [:sap-hana LocalDate]
  [_ t]
  [:date (h2x/literal (u.date/format-sql t))])

(defmethod sql.qp/->honeysql [:sap-hana LocalDateTime]
  [_ t]
  [:timestamp (h2x/literal (u.date/format-sql t))])

(defmethod sql.qp/->honeysql [:sap-hana LocalTime]
  [_ t]
  [:time (h2x/literal (u.date/format-sql t))])

;; Default timezone
(defmethod driver/db-default-timezone :sap-hana
  [_driver _database]
  "UTC")

;; Exclude system schemas
(defmethod sql-jdbc.sync/excluded-schemas :sap-hana
  [_]
  #{"_SYS_BI"
    "_SYS_EPM"
    "_SYS_REPO"
    "_SYS_STATISTICS"
    "_SYS_TASK"
    "_SYS_WORKLOAD"
    "SAPABAP1"
    "SYS"
    "SYSTEM"})

;; LLM SQL Dialect Resource
(defmethod driver/llm-sql-dialect-resource :sap-hana [_]
  "llm/prompts/dialects/sap-hana.md")

;; Kommentar: Weitere SAP HANA spezifische Features können hier implementiert werden:
;; - Spatial Data Types
;; - Graph Engine
;; - Predictive Analysis Library (PAL)
;; - Business Function Library (BFL)
;; - Text Analysis
