;; Copyright (c) 2024 Metabase contributors
;; This file is part of Metabase, licensed under the GNU Affero General Public License v3.
;; See the LICENSE-AGPL.txt file in the root directory for details.

(ns metabase.integrations.sso.oidc
  "OIDC backend implementation for generic SSO integration."
  (:require
   [buddy.sign.jwt :as jwt]
   [clj-http.client :as http]
   [clojure.data.json :as json]
   [clojure.string :as str]
   [metabase.integrations.sso.core :as sso-core]
   [metabase.models.session :as session]
   [metabase.models.user :as user]
   [metabase.server.request.util :as request.util]
   [metabase.util :as u]
   [metabase.util.crypto :as crypto]
   [metabase.util.date-2 :as u.date]
   [metabase.util.i18n :refer [deferred-tru tru]]
   [metabase.util.log :as log]
   [ring.util.response :as response]))

;;; ============================================================
;;; OIDC Configuration
;;; ============================================================

(def ^:private oidc-config-cache (atom nil))
(def ^:private oidc-config-cache-ttl 300) ; 5 minutes

(defn- fetch-oidc-configuration
  "Fetch OIDC configuration from discovery endpoint."
  [issuer-uri]
  (let [discovery-url (str issuer-uri "/.well-known/openid-configuration")]
    (try
      (let [response (http/get discovery-url {:accept :json
                                               :throw-exceptions false})]
        (if (= 200 (:status response))
          (json/read-str (:body response) :key-fn keyword)
          (throw (ex-info "Failed to fetch OIDC configuration"
                          {:status (:status response)
                           :body (:body response)}))))
      (catch Exception e
        (throw (ex-info "Error fetching OIDC configuration" {:error e}))))))

(defn- get-oidc-configuration
  "Get OIDC configuration with caching."
  []
  (let [issuer-uri (sso-core/sso-identity-provider-uri)]
    (when issuer-uri
      (let [now (System/currentTimeMillis)
            cached @oidc-config-cache]
        (if (and cached
                 (< (- now (:timestamp cached)) (* oidc-config-cache-ttl 1000))
                 (= issuer-uri (:issuer-uri cached)))
          (:config cached)
          (let [config (fetch-oidc-configuration issuer-uri)]
            (reset! oidc-config-cache {:config config
                                       :issuer-uri issuer-uri
                                       :timestamp now})
            config))))))

(defn- get-jwks-keys
  "Fetch JWKS keys from IdP."
  [jwks-uri]
  (try
    (let [response (http/get jwks-uri {:accept :json
                                       :throw-exceptions false})]
      (if (= 200 (:status response))
        (-> (:body response)
            (json/read-str :key-fn keyword)
            :keys)
        (throw (ex-info "Failed to fetch JWKS keys"
                        {:status (:status response)
                         :body (:body response)}))))
    (catch Exception e
      (throw (ex-info "Error fetching JWKS keys" {:error e})))))

;;; ============================================================
;;; JWT Validation
;;; ============================================================

(defn- validate-jwt-token
  "Validate JWT token signature and claims."
  [token]
  (let [config (get-oidc-configuration)
        jwks-uri (:jwks_uri config)
        jwks-keys (get-jwks-keys jwks-uri)]
    
    (try
      (let [claims (jwt/unsign token jwks-keys {:alg :rs256})]
        ;; Validate required claims
        (when-not (:iss claims)
          (throw (ex-info "Missing iss claim" {})))
        (when-not (= (:iss claims) (sso-core/sso-identity-provider-uri))
          (throw (ex-info "Invalid issuer" {:expected (sso-core/sso-identity-provider-uri)
                                            :actual (:iss claims)})))
        
        (when-not (:aud claims)
          (throw (ex-info "Missing aud claim" {})))
        (when-not (or (= (:aud claims) (sso-core/sso-client-id))
                      (and (vector? (:aud claims))
                           (some #(= % (sso-core/sso-client-id)) (:aud claims))))
          (throw (ex-info "Invalid audience" {:expected (sso-core/sso-client-id)
                                              :actual (:aud claims)})))
        
        (when-not (:exp claims)
          (throw (ex-info "Missing exp claim" {})))
        (when (< (:exp claims) (/ (System/currentTimeMillis) 1000))
          (throw (ex-info "Token expired" {:exp (:exp claims)})))
        
        claims)
      (catch Exception e
        (throw (ex-info "Invalid JWT token" {:error e}))))))

;;; ============================================================
;;; OIDC Flow Implementation
;;; ============================================================

(defn- generate-state
  "Generate random state parameter for OIDC flow."
  []
  (crypto/random-base64-string 32))

(defn- generate-nonce
  "Generate random nonce parameter for OIDC flow."
  []
  (crypto/random-base64-string 32))

(defn initiate-login
  "Initiate OIDC login flow."
  [request]
  (let [config (get-oidc-configuration)
        authorization-endpoint (:authorization_endpoint config)
        client-id (sso-core/sso-client-id)
        redirect-uri (str (request.util/site-url request) "/auth/sso/callback")
        state (generate-state)
        nonce (generate-nonce)
        
        ;; Store state and nonce in session
        session (assoc (:session request)
                       :oidc-state state
                       :oidc-nonce nonce
                       :oidc-redirect-uri redirect-uri)]
    
    (when-not authorization-endpoint
      (throw (ex-info "OIDC authorization endpoint not found" {})))
    
    (let [auth-url (str authorization-endpoint
                        "?response_type=code"
                        "&client_id=" (u/url-encode client-id)
                        "&redirect_uri=" (u/url-encode redirect-uri)
                        "&scope=" (u/url-encode "openid profile email")
                        "&state=" state
                        "&nonce=" nonce)]
      
      (-> (response/redirect auth-url)
          (assoc :session session)))))

(defn handle-callback
  "Handle OIDC callback with authorization code."
  [request]
  (let [config (get-oidc-configuration)
        token-endpoint (:token_endpoint config)
        client-id (sso-core/sso-client-id)
        client-secret (sso-core/sso-client-secret)
        {:keys [code state error error_description]} (:params request)
        session (:session request)
        stored-state (:oidc-state session)
        stored-nonce (:oidc-nonce session)
        redirect-uri (:oidc-redirect-uri session)]
    
    (when error
      (throw (ex-info (str "OIDC error: " error_description)
                      {:error error :description error_description})))
    
    (when-not (= state stored-state)
      (throw (ex-info "Invalid state parameter" {})))
    
    (when-not token-endpoint
      (throw (ex-info "OIDC token endpoint not found" {})))
    
    ;; Exchange code for tokens
    (let [token-response (http/post token-endpoint
                                    {:form-params {:grant_type "authorization_code"
                                                   :code code
                                                   :redirect_uri redirect-uri
                                                   :client_id client-id
                                                   :client_secret client-secret}
                                     :accept :json
                                     :throw-exceptions false})
          
          token-body (json/read-str (:body token-response) :key-fn keyword)]
      
      (when-not (= 200 (:status token-response))
        (throw (ex-info "Failed to exchange code for tokens"
                        {:status (:status token-response)
                         :body token-body})))
      
      (let [id-token (:id_token token-body)
            claims (validate-jwt-token id-token)]
        
        ;; Verify nonce
        (when-not (= (:nonce claims) stored-nonce)
          (throw (ex-info "Invalid nonce" {})))
        
        ;; Extract user information
        (let [user-info {:email (:email claims)
                         :first-name (:given_name claims)
                         :last-name (:family_name claims)
                         :groups (:groups claims [])
                         :claims claims}]
          
          ;; Provision user
          (let [user (sso-core/provision-user-from-sso user-info)]
            
            ;; Create session
            (let [session-id (session/create-session! (:id user))]
              (-> (response/redirect "/")
                  (assoc :session (dissoc session :oidc-state :oidc-nonce :oidc-redirect-uri))
                  (assoc-in [:cookies "metabase.SESSION"] 
                           {:value session-id
                            :path "/"
                            :http-only true
                            :max-age (* 60 60 24 30)})))))))))

(defn handle-logout
  "Handle OIDC logout."
  [request]
  (let [config (get-oidc-configuration)
        end-session-endpoint (:end_session_endpoint config)
        id-token-hint (get-in request [:session :id-token])]
    
    ;; Clear local session
    (let [response (-> (response/redirect "/auth/logout")
                       (assoc :session nil)
                       (assoc-in [:cookies "metabase.SESSION"] 
                                {:value ""
                                 :path "/"
                                 :http-only true
                                 :max-age 0}))]
      
      ;; If IdP supports logout, redirect there
      (if (and end-session-endpoint id-token-hint)
        (let [logout-url (str end-session-endpoint
                              "?id_token_hint=" (u/url-encode id-token-hint)
                              "&post_logout_redirect_uri=" 
                              (u/url-encode (str (request.util/site-url request) "/")))]
          (response/redirect logout-url))
        response))))

(defn metadata
  "Return OIDC discovery document."
  [request]
  (let [config (get-oidc-configuration)]
    {:status 200
     :headers {"Content-Type" "application/json"}
     :body (json/write-str config)}))

;;; ============================================================
;;; Configuration Validation
;;; ============================================================

(defn validate-configuration
  "Validate OIDC configuration."
  [config]
  (let [required-keys [:sso-identity-provider-uri :sso-client-id :sso-client-secret]]
    (doseq [k required-keys]
      (when-not (get config k)
        (throw (ex-info (str "Missing required configuration: " k) {}))))
    
    ;; Test connection to IdP
    (try
      (let [discovery-config (fetch-oidc-configuration (:sso-identity-provider-uri config))]
        (when-not (:authorization_endpoint discovery-config)
          (throw (ex-info "Invalid OIDC configuration: missing authorization_endpoint" {})))
        (when-not (:token_endpoint discovery-config)
          (throw (ex-info "Invalid OIDC configuration: missing token_endpoint" {})))
        (when-not (:jwks_uri discovery-config)
          (throw (ex-info "Invalid OIDC configuration: missing jwks_uri" {}))))
      (catch Exception e
        (throw (ex-info "Failed to connect to OIDC IdP" {:error e}))))
    
    true))

(comment
  ;; Example usage
  (initiate-login {:session {}})
  (handle-callback {:params {:code "abc123" :state "xyz456"}
                    :session {:oidc-state "xyz456"}}))
