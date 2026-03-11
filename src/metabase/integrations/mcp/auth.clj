;; Copyright (c) 2024 Metabase contributors
;; This file is part of Metabase, licensed under the GNU Affero General Public License v3.
;; See the LICENSE-AGPL.txt file in the root directory for details.

(ns metabase.integrations.mcp.auth
  "MCP session authentication and validation.
   Supports multiple authentication methods: session tokens, API keys, and SSO tokens."
  (:require
   [clojure.string :as str]
   [metabase.api.common :as api]
   [metabase.api-keys.core :as api-keys]
   [metabase.integrations.sso.core :as sso]
   [metabase.models.session :as session]
   [metabase.models.user :as user]
   [metabase.util :as u]
   [metabase.util.i18n :refer [deferred-tru tru]]
   [metabase.util.log :as log]
   [ring.util.request :as ring-request]
   [toucan2.core :as t2]))

;;; ============================================================
;;; Authentication Methods
;;; ============================================================

(defn- get-session-token
  "Extract session token from request."
  [request]
  (or (get-in request [:headers "x-metabase-session"])
      (get-in request [:headers "authorization"])
      (get-in request [:cookies "metabase.SESSION" :value])
      (when-let [auth-header (get-in request [:headers "authorization"])]
        (when (str/starts-with? auth-header "Bearer ")
          (subs auth-header 7)))))

(defn- get-api-key
  "Extract API key from request."
  [request]
  (when-let [auth-header (get-in request [:headers "authorization"])]
    (when (str/starts-with? auth-header "Bearer ")
      (let [token (subs auth-header 7)]
        (when (str/starts-with? token "mb_")
          token)))))

(defn- get-sso-token
  "Extract SSO token from request (future extension)."
  [request]
  (when-let [auth-header (get-in request [:headers "authorization"])]
    (when (str/starts-with? auth-header "Bearer ")
      (let [token (subs auth-header 7)]
        (when (str/starts-with? token "sso_")
          token)))))

;;; ============================================================
;;; Session Validation
;;; ============================================================

(defn- validate-session-token
  "Validate Metabase session token."
  [session-token]
  (when session-token
    (try
      (when-let [session (session/with-session session-token nil)]
        (let [user-id (:user_id session)
              user (t2/select-one user/User :id user-id)]
          (when (and user (:is_active user))
            {:id (:id user)
             :email (:email user)
             :first_name (:first_name user)
             :last_name (:last_name user)
             :is_superuser (:is_superuser user)
             :is_sso_user (:is_sso_user user)
             :session-token session-token})))
      (catch Exception e
        (log/debugf e "Invalid session token: %s" (.getMessage e))
        nil))))

(defn- validate-api-key
  "Validate API key."
  [api-key]
  (when api-key
    (try
      (when-let [api-key-info (api-keys/validate-api-key api-key)]
        (let [user-id (:user_id api-key-info)
              user (t2/select-one user/User :id user-id)]
          (when (and user (:is_active user))
            {:id (:id user)
             :email (:email user)
             :first_name (:first_name user)
             :last_name (:last_name user)
             :is_superuser (:is_superuser user)
             :api-key api-key
             :api-key-id (:id api-key-info)})))
      (catch Exception e
        (log/debugf e "Invalid API key: %s" (.getMessage e))
        nil))))

(defn- validate-sso-token
  "Validate SSO token (future extension).
   This would validate tokens issued by SSO providers directly."
  [sso-token]
  ;; TODO: Implement SSO token validation
  ;; For now, return nil to fall back to other methods
  nil)

;;; ============================================================
;;; Combined Authentication
;;; ============================================================

(defn authenticate-request
  "Authenticate request using multiple methods.
   Returns user session map or nil."
  [request]
  (or
   ;; 1. Try session token
   (when-let [session-token (get-session-token request)]
     (validate-session-token session-token))
   
   ;; 2. Try API key
   (when-let [api-key (get-api-key request)]
     (validate-api-key api-key))
   
   ;; 3. Try SSO token (future)
   (when-let [sso-token (get-sso-token request)]
     (validate-sso-token sso-token))
   
   ;; 4. Try cookie session (standard Metabase auth)
   (when-let [session-id (get-in request [:cookies "metabase.SESSION" :value])]
     (validate-session-token session-id))))

(defn validate-mcp-session!
  "Validate MCP session and return user session.
   Throws exception if authentication fails."
  [request]
  (if-let [session (authenticate-request request)]
    (do
      (log/debugf "MCP authenticated user: %s (%s)" 
                  (:email session) (:id session))
      session)
    (throw (ex-info "MCP: unauthorized - invalid or missing authentication"
                    {:status-code 401
                     :request (select-keys request [:headers :cookies])}))))

;;; ============================================================
;;; SSO Integration
;;; ============================================================

(defn create-sso-mcp-session
  "Create MCP session from SSO login.
   This bridges SSO authentication to MCP sessions."
  [sso-user-info]
  (let [user (sso/provision-user-from-sso sso-user-info)
        session-id (session/create-session! (:id user))]
    
    {:id (:id user)
     :email (:email user)
     :first_name (:first_name user)
     :last_name (:last_name user)
     :is_sso_user true
     :session-token session-id
     :sso-source :generic}))

(defn get-sso-mcp-token
  "Get MCP token for SSO-authenticated user.
   Returns token that can be used for MCP requests."
  [user-id]
  (when-let [user (t2/select-one user/User :id user-id)]
    (when (:is_sso_user user)
      ;; Create a special SSO token for MCP
      (let [token (str "sso_" (u/generate-nano-id))]
        ;; TODO: Store token in database with expiration
        token))))

;;; ============================================================
;;; API Key Management for MCP
;;; ============================================================

(defn create-mcp-api-key
  "Create API key specifically for MCP access."
  [user-id name]
  (api-keys/create-api-key! user-id name))

(defn revoke-mcp-api-key
  "Revoke API key used for MCP access."
  [api-key-id]
  (api-keys/delete-api-key! api-key-id))

;;; ============================================================
;;; Public API
;;; ============================================================

(defn get-current-user
  "Get current user from request (for use in API endpoints)."
  [request]
  (authenticate-request request))

(defn require-authentication
  "Middleware to require authentication for MCP endpoints."
  [handler]
  (fn [request respond raise]
    (if-let [session (authenticate-request request)]
      (handler (assoc request :mcp-session session) respond raise)
      (respond {:status 401
                :headers {"Content-Type" "application/json"}
                :body "{\"error\":\"Unauthorized\"}"}))))

(comment
  ;; Example authentication
  (authenticate-request
   {:headers {"authorization" "Bearer mb_abc123"}
    :cookies {"metabase.SESSION" {:value "session-id"}}})
  
  ;; Create SSO MCP session
  (create-sso-mcp-session
   {:email "user@example.com"
    :first-name "John"
    :last-name "Doe"
    :groups ["analysts"]}))
