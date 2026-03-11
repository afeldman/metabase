;; Copyright (c) 2024 Metabase contributors
;; This file is part of Metabase, licensed under the GNU Affero General Public License v3.
;; See the LICENSE-AGPL.txt file in the root directory for details.

(ns metabase.integrations.sso.core
  "Generic SSO integration core protocol and settings.
  Supports OIDC and SAML 2.0 backends via multimethod dispatch."
  (:require
   [metabase.integrations.sso.oidc :as oidc]
   [metabase.integrations.sso.saml :as saml]
   [metabase.integrations.sso.user :as sso-user]
   [metabase.models.setting :as setting :refer [defsetting]]
   [metabase.util :as u]
   [metabase.util.i18n :refer [deferred-tru tru]]
   [potemkin :as p]))

;;; ============================================================
;;; SSO Protocol Definition
;;; ============================================================

(defprotocol SSOBackend
  "Protocol for SSO backend implementations (OIDC, SAML)."
  (initiate-login [this request]
    "Initiate SSO login flow. Returns Ring response to redirect to IdP.")
  
  (handle-callback [this request]
    "Handle callback from IdP. Returns Ring response with session.")
  
  (handle-logout [this request]
    "Handle logout request. Returns Ring response to clear session.")
  
  (metadata [this request]
    "Return service provider metadata (SAML) or discovery document (OIDC)."))

;;; ============================================================
;;; Multimethod Dispatch
;;; ============================================================

(defmulti backend-instance
  "Get SSO backend instance based on configured type."
  :type)

(defmethod backend-instance :oidc [_]
  (reify SSOBackend
    (initiate-login [_ request] (oidc/initiate-login request))
    (handle-callback [_ request] (oidc/handle-callback request))
    (handle-logout [_ request] (oidc/handle-logout request))
    (metadata [_ request] (oidc/metadata request))))

(defmethod backend-instance :saml [_]
  (reify SSOBackend
    (initiate-login [_ request] (saml/initiate-login request))
    (handle-callback [_ request] (saml/handle-callback request))
    (handle-logout [_ request] (saml/handle-logout request))
    (metadata [_ request] (saml/metadata request))))

(defmethod backend-instance :default [_]
  (throw (ex-info "Unsupported SSO type" {:status-code 400})))

;;; ============================================================
;;; Settings
;;; ============================================================

(defsetting sso-enabled
  (deferred-tru "Enable generic SSO integration.")
  :type       :boolean
  :default    false
  :visibility :public
  :setter     :none
  :sensitive? false)

(defsetting sso-type
  (deferred-tru "SSO type: 'oidc' or 'saml'.")
  :type       :keyword
  :default    nil
  :visibility :authenticated
  :setter     :none
  :sensitive? false)

(defsetting sso-identity-provider-uri
  (deferred-tru "Identity Provider URI (e.g., https://login.microsoftonline.com/<tenant>/v2.0).")
  :type       :string
  :default    nil
  :visibility :authenticated
  :setter     :none
  :sensitive? false)

(defsetting sso-client-id
  (deferred-tru "OIDC Client ID.")
  :type       :string
  :default    nil
  :visibility :authenticated
  :setter     :none
  :sensitive? true)

(defsetting sso-client-secret
  (deferred-tru "OIDC Client Secret.")
  :type       :string
  :default    nil
  :visibility :authenticated
  :setter     :none
  :sensitive? true)

(defsetting sso-user-provisioning
  (deferred-tru "Automatically provision new users from SSO.")
  :type       :boolean
  :default    true
  :visibility :authenticated
  :setter     :none
  :sensitive? false)

(defsetting sso-group-sync
  (deferred-tru "Synchronize user groups from SSO claims.")
  :type       :boolean
  :default    false
  :visibility :authenticated
  :setter     :none
  :sensitive? false)

;; SAML-specific settings
(defsetting saml-idp-cert
  (deferred-tru "SAML IdP certificate (Base64 without headers).")
  :type       :string
  :default    nil
  :visibility :authenticated
  :setter     :none
  :sensitive? true)

(defsetting saml-sp-entity-id
  (deferred-tru "SAML Service Provider Entity ID.")
  :type       :string
  :default    "metabase"
  :visibility :authenticated
  :setter     :none
  :sensitive? false)

;;; ============================================================
;;; Public API
;;; ============================================================

(defn get-backend
  "Get configured SSO backend instance, or nil if SSO is not enabled."
  []
  (when (sso-enabled)
    (let [type (sso-type)]
      (when type
        (backend-instance {:type type})))))

(defn initiate-sso-login
  "Initiate SSO login flow if configured."
  [request]
  (when-let [backend (get-backend)]
    (initiate-login backend request)))

(defn handle-sso-callback
  "Handle SSO callback if configured."
  [request]
  (when-let [backend (get-backend)]
    (handle-callback backend request)))

(defn handle-sso-logout
  "Handle SSO logout if configured."
  [request]
  (when-let [backend (get-backend)]
    (handle-logout backend request)))

(defn get-sso-metadata
  "Get SSO metadata if configured."
  [request]
  (when-let [backend (get-backend)]
    (metadata backend request)))

;;; ============================================================
;;; User Provisioning
;;; ============================================================

(defn provision-user-from-sso
  "Provision or update user from SSO claims."
  [claims]
  (sso-user/provision-user claims (sso-group-sync)))

(p/import-vars
 [sso-user
  sync-group-memberships!])

;;; ============================================================
;;; Validation
;;; ============================================================

(defn validate-configuration
  "Validate SSO configuration based on type."
  [config]
  (let [type (:sso-type config)]
    (case type
      :oidc (oidc/validate-configuration config)
      :saml (saml/validate-configuration config)
      (throw (ex-info "Unsupported SSO type" {:type type})))))

(comment
  ;; Example configuration validation
  (validate-configuration
   {:sso-type :oidc
    :sso-identity-provider-uri "https://login.microsoftonline.com/tenant/v2.0"
    :sso-client-id "client-id"
    :sso-client-secret "client-secret"}))
