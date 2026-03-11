;; Copyright (c) 2024 Metabase contributors
;; This file is part of Metabase, licensed under the GNU Affero General Public License v3.
;; See the LICENSE-AGPL.txt file in the root directory for details.

(ns metabase.integrations.mcp.tools
  "MCP tool implementations for Metabase.
   Provides tools for querying dashboards, running queries, and accessing database metadata."
  (:require
   [clojure.data.json :as json]
   [metabase.api.common :as api]
   [metabase.models.card :as card]
   [metabase.models.dashboard :as dashboard]
   [metabase.models.database :as database]
   [metabase.models.table :as table]
   [metabase.query-processor :as qp]
   [metabase.query-processor.util :as qp.util]
   [metabase.util :as u]
   [metabase.util.i18n :refer [deferred-tru tru]]
   [metabase.util.log :as log]
   [toucan2.core :as t2]))

;;; ============================================================
;;; Tool Registry
;;; ============================================================

(def ^:private mcp-tools
  "Registry of available MCP tools."
  [{:name        "run_query"
    :description "Execute a Metabase question/query by ID and return results as JSON."
    :inputSchema {:type       "object"
                  :properties {:card_id {:type "integer" :description "Metabase Card (Question) ID"}
                               :parameters {:type "array" :description "Optional dashboard filters"
                                            :items {:type "object"
                                                    :properties {:id {:type "string"}
                                                                 :type {:type "string"}
                                                                 :value {:type ["string" "number" "boolean" "array"]}}
                                                    :required ["id" "type" "value"]}}}
                  :required   ["card_id"]}}

   {:name        "list_dashboards"
    :description "List all dashboards the current user has access to."
    :inputSchema {:type "object" :properties {} :required []}}

   {:name        "get_card"
    :description "Get metadata and results for a specific Metabase Card (Question)."
    :inputSchema {:type       "object"
                  :properties {:card_id {:type "integer"}}
                  :required   ["card_id"]}}

   {:name        "list_databases"
    :description "List all connected databases and their tables."
    :inputSchema {:type "object" :properties {} :required []}}

   {:name        "run_native_query"
    :description "Run a native SQL query against a connected database (requires admin)."
    :inputSchema {:type       "object"
                  :properties {:database_id {:type "integer"}
                               :sql         {:type "string"}}
                  :required   ["database_id" "sql"]}}])

;;; ============================================================
;;; Tool Management
;;; ============================================================

(defn get-tools
  "Get list of available MCP tools."
  []
  mcp-tools)

(defn get-tool
  "Get tool definition by name."
  [tool-name]
  (first (filter #(= tool-name (:name %)) mcp-tools)))

;;; ============================================================
;;; Tool Implementations
;;; ============================================================

(defn- check-card-permission
  "Check if user has permission to access card."
  [user-id card-id]
  (when-let [card (t2/select-one card/Card :id card-id)]
    (api/check-403 (api/read-check card))))

(defn- execute-card-query
  "Execute card query with optional parameters."
  [card-id parameters]
  (let [card (t2/select-one card/Card :id card-id)
        query (assoc (:dataset_query card)
                     :parameters parameters)]
    
    (log/infof "Executing card query: %s" card-id)
    
    (let [result (qp/process-query query)]
      {:card    (select-keys card [:id :name :description :dataset_query])
       :results result
       :rows    (get-in result [:data :rows])
       :cols    (get-in result [:data :cols])
       :row_count (count (get-in result [:data :rows]))})))

(defn run-query-tool
  "Execute run_query tool."
  [session {:keys [card_id parameters]}]
  (let [user-id (:id session)]
    (check-card-permission user-id card_id)
    (execute-card-query card_id parameters)))

(defn list-dashboards-tool
  "Execute list_dashboards tool."
  [session _]
  (let [user-id (:id session)
        dashboards (t2/select dashboard/Dashboard
                     {:where [:and
                              [:= :archived false]
                              [:in :id (api/current-user-permitted-objects :read dashboard/Dashboard)]]})]
    
    (map (fn [dashboard]
           {:id          (:id dashboard)
            :name        (:name dashboard)
            :description (:description dashboard)
            :created_at  (:created_at dashboard)
            :updated_at  (:updated_at dashboard)})
         dashboards)))

(defn get-card-tool
  "Execute get_card tool."
  [session {:keys [card_id]}]
  (let [user-id (:id session)]
    (check-card-permission user-id card_id)
    
    (let [card (t2/select-one card/Card :id card_id)
          result (execute-card-query card_id [])]
      
      {:card    (select-keys card [:id :name :description :dataset_query :created_at :updated_at])
       :results {:row_count (:row_count result)
                 :columns   (:cols result)
                 :sample_rows (take 5 (:rows result))}})))

(defn list-databases-tool
  "Execute list_databases tool."
  [session _]
  (let [user-id (:id session)
        databases (t2/select database/Database
                    {:where [:= :archived false]})]
    
    (map (fn [db]
           (let [tables (t2/select table/Table
                          {:where [:and
                                   [:= :db_id (:id db)]
                                   [:= :active true]
                                   [:not= :visibility-type "hidden"]]})]
             
             {:id          (:id db)
              :name        (:name db)
              :engine      (:engine db)
              :tables      (map (fn [table]
                                  {:id          (:id table)
                                   :name        (:name table)
                                   :schema      (:schema table)
                                   :description (:description table)})
                                tables)
              :created_at  (:created_at db)
              :updated_at  (:updated_at db)}))
         databases)))

(defn run-native-query-tool
  "Execute run_native_query tool (admin only)."
  [session {:keys [database_id sql]}]
  (let [user-id (:id session)]
    ;; Check if user is admin
    (api/check-superuser)
    
    (let [database (t2/select-one database/Database :id database_id)
          query {:database database_id
                 :type     :native
                 :native   {:query sql}}]
      
      (log/infof "Executing native query on database %s: %s" database_id sql)
      
      (let [result (qp/process-query query)]
        {:database  (select-keys database [:id :name :engine])
         :sql       sql
         :results   result
         :rows      (get-in result [:data :rows])
         :cols      (get-in result [:data :cols])
         :row_count (count (get-in result [:data :rows]))}))))

;;; ============================================================
;;; Tool Dispatch
;;; ============================================================

(defn call-tool
  "Call MCP tool by name with arguments."
  [session tool-name arguments]
  (log/debugf "Calling MCP tool: %s with args %s" tool-name (pr-str arguments))
  
  (case tool-name
    "run_query"         (run-query-tool session arguments)
    "list_dashboards"   (list-dashboards-tool session arguments)
    "get_card"          (get-card-tool session arguments)
    "list_databases"    (list-databases-tool session arguments)
    "run_native_query"  (run-native-query-tool session arguments)
    
    (throw (ex-info (str "Unknown tool: " tool-name)
                    {:tool tool-name :arguments arguments}))))

;;; ============================================================
;;; Public API
;;; ============================================================

(defn validate-tool-arguments
  "Validate tool arguments against schema."
  [tool-name arguments]
  (when-let [tool (get-tool tool-name)]
    ;; Simplified validation - in production, use proper JSON schema validation
    (let [schema (:inputSchema tool)
          required (get schema :required [])]
      
      (doseq [field required]
        (when-not (contains? arguments (keyword field))
          (throw (ex-info (str "Missing required field: " field)
                          {:field field :arguments arguments}))))
      
      true)))

(comment
  ;; Example tool calls
  (run-query-tool {:id 1} {:card_id 42})
  (list-dashboards-tool {:id 1} {})
  (get-card-tool {:id 1} {:card_id 42})
  (list-databases-tool {:id 1} {})
  (run-native-query-tool {:id 1 :is_superuser true} 
                         {:database_id 1 :sql "SELECT * FROM users LIMIT 10"}))
