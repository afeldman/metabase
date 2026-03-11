;; Copyright (c) 2024 Metabase contributors
;; This file is part of Metabase, licensed under the GNU Affero General Public License v3.
;; See the LICENSE-AGPL.txt file in the root directory for details.

(ns metabase.api.mcp
  "API endpoints for MCP (Model Context Protocol) integration."
  (:require
   [compojure.core :refer [GET POST context]]
   [metabase.api.common :as api]
   [metabase.integrations.mcp.server :as mcp-server]
   [metabase.util.i18n :refer [deferred-tru tru]]
   [ring.util.response :as response]))

;;; ============================================================
;;; MCP API Endpoints
;;; ============================================================

(api/defendpoint GET "/api/mcp/sse"
  "SSE endpoint for MCP connections.
   Establishes long-lived Server-Sent Events stream for tool notifications.
   
   Authentication: Bearer token (session token or API key) in Authorization header.
   Returns: SSE stream with MCP protocol messages."
  []
  (mcp-server/sse-handler api/*request*))

(api/defendpoint POST "/api/mcp/message"
  "JSON-RPC 2.0 endpoint for MCP tool calls.
   
   Authentication: Bearer token (session token or API key) in Authorization header.
   Content-Type: application/json
   Body: JSON-RPC 2.0 request
   Returns: JSON-RPC 2.0 response"
  []
  (mcp-server/message-handler api/*request*))

(api/defendpoint GET "/api/mcp/info"
  "Get MCP server information.
   Returns version and capabilities."
  []
  (api/check-superuser)
  (mcp-server/get-mcp-info))

;;; ============================================================
;;; MCP Configuration Endpoints
;;; ============================================================

(api/defendpoint GET "/api/mcp/config"
  "Get MCP configuration for external clients.
   Returns connection information and authentication requirements."
  []
  (api/check-superuser)
  {:version (-> (mcp-server/get-mcp-info) :version)
   :endpoints {:sse "/api/mcp/sse"
               :message "/api/mcp/message"}
   :authentication {:methods ["session_token" "api_key"]
                    :header "Authorization: Bearer <token>"
                    :cookie "metabase.SESSION"}
   :tools_endpoint "/api/mcp/sse"})

(api/defendpoint GET "/api/mcp/example-config"
  "Get example configuration for Goose AI agent."
  []
  (api/check-superuser)
  {:goose_config
   {:extensions
    {:metabase
     {:type "sse"
      :uri "/api/mcp/sse"
      :name "metabase"
      :display_name "Metabase BI"
      :description "Query dashboards and run analytics via Metabase"
      :enabled true
      :timeout 60
      :env_keys ["METABASE_SESSION_TOKEN"]}}}
   
   :curl_examples
   {:get_session_token
    "curl -X POST http://localhost:3000/api/session \\\n  -H \"Content-Type: application/json\" \\\n  -d '{\"username\":\"admin@example.com\",\"password\":\"...\"}'"
    
    :test_sse
    "curl -N -H \"Authorization: Bearer $METABASE_SESSION_TOKEN\" \\\n  http://localhost:3000/api/mcp/sse"
    
    :test_tool_call
    "curl -X POST http://localhost:3000/api/mcp/message \\\n  -H \"Authorization: Bearer $METABASE_SESSION_TOKEN\" \\\n  -H \"Content-Type: application/json\" \\\n  -d '{\"jsonrpc\":\"2.0\",\"method\":\"tools/list\",\"id\":1}'"}})

;;; ============================================================
;;; SSO-MCP Bridge Endpoints
;;; ============================================================

(api/defendpoint POST "/api/mcp/sso-token"
  "Get MCP token for SSO-authenticated user.
   Requires valid SSO session."
  []
  (api/check-authentication)
  
  (let [user-id api/*current-user-id*
        user (t2/select-one User :id user-id)]
    
    (when-not (:is_sso_user user)
      (api/throw-403 (deferred-tru "User is not an SSO user")))
    
    ;; TODO: Implement SSO token generation
    {:token "sso_placeholder_token"
     :expires_in 3600
     :user {:id user-id
            :email (:email user)}}))

;;; ============================================================
;;; Route Definitions
;;; ============================================================

(def ^:private mcp-routes
  (context "/mcp" []
    (GET "/sse" [] (mcp-server/sse-handler api/*request*))
    (POST "/message" [] (mcp-server/message-handler api/*request*))
    (GET "/info" [] (api/check-superuser) (mcp-server/get-mcp-info))
    (GET "/config" [] (api/check-superuser) 
         {:version (-> (mcp-server/get-mcp-info) :version)
          :endpoints {:sse "/api/mcp/sse" :message "/api/mcp/message"}})
    (GET "/example-config" [] (api/check-superuser)
         {:goose_config {:extensions {:metabase {:type "sse" :uri "/api/mcp/sse"}}}})))

(def mcp-api-routes
  "MCP API routes for integration into main router."
  mcp-routes)

(api/define-routes)
