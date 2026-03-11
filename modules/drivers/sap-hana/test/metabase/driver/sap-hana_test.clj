(ns metabase.driver.sap-hana-test
  (:require
   [clojure.test :refer :all]
   [metabase.driver.sap-hana :as sap-hana]
   [metabase.test :as mt]))

(deftest connection-details-test
  (testing "Connection details to JDBC spec conversion"
    (let [details {:host "localhost"
                   :port 30015
                   :database "SYSTEMDB"
                   :user "testuser"
                   :password "testpass"
                   :schema "TESTSCHEMA"
                   :encrypt true
                   :validateCertificate true}
          spec (sap-hana/connection-details->spec :sap-hana details)]
      
      (is (string? (:connection-uri spec)))
      (is (str/includes? (:connection-uri spec) "jdbc:sap://localhost:30015/SYSTEMDB"))
      (is (str/includes? (:connection-uri spec) "encrypt=true"))
      (is (str/includes? (:connection-uri spec) "validateCertificate=true"))
      (is (= "testuser" (:user spec)))
      (is (= "testpass" (:password spec)))
      (is (= "TESTSCHEMA" (:currentSchema spec))))))

(deftest database-type-mapping-test
  (testing "SAP HANA database type to base type mapping"
    (are [db-type expected] (= expected (sap-hana/database-type->base-type :sap-hana db-type))
      "INTEGER"        :type/Integer
      "DECIMAL(10,2)"  :type/Decimal
      "VARCHAR(255)"   :type/Text
      "DATE"           :type/Date
      "TIMESTAMP"      :type/DateTime
      "BOOLEAN"        :type/Boolean
      "BLOB"           :type/*)))

(deftest features-test
  (testing "Supported features"
    (is (true? (sap-hana/database-supports? :sap-hana :schemas nil)))
    (is (true? (sap-hana/database-supports? :sap-hana :datetime-diff nil)))
    (is (false? (sap-hana/database-supports? :sap-hana :index-info nil)))))

(deftest start-of-week-test
  (testing "Start of week"
    (is (= :monday (sap-hana/db-start-of-week :sap-hana)))))

;; Weitere Tests können hier hinzugefügt werden:
;; - SQL Query Generation
;; - Date/Time Funktionen
;; - Connection Tests (mit Mock)
;; - Schema Synchronization
