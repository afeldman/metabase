;; Copyright (c) 2024 Metabase contributors
;; This file is part of Metabase, licensed under the GNU Affero General Public License v3.
;; See the LICENSE-AGPL.txt file in the root directory for details.

(ns metabase.api.admin.sso-settings
  "Admin API endpoints for generic SSO settings management."
  (:require
   [metabase.api.common :as api]
   [metabase.integrations.sso.core :as sso]
   [metabase.models.setting :as setting]
   [metabase.util.i18n :refer [deferred-tru tru]]
   [metabase.util.malli :as mu]))

;;; ============================================================
;;; Schema Definitions
;;; ============================================================

(def ^:private OIDCConfig
  [:map
   [:sso-enabled :boolean]
   [:sso-type [:enum :oidc]]
   [:sso-identity-provider-uri :string]
   [:sso-client-id :string]
   [:sso-client-secret :string]
   [:sso-user-provisioning {:optional true} :boolean]
   [:sso-group-sync {:optional true} :boolean]])

(def ^:private SAMLConfig
  [:map
   [:sso-enabled :boolean]
   [:sso-type [:enum :saml]]
   [:sso-identity-provider-uri :string]
   [:saml-idp-cert :string]
   [:saml-sp-entity-id {:optional true} :string]
   [:sso-user-provisioning {:optional true} :boolean]
   [:sso-group-sync {:optional true} :boolean]])

(def ^:private SSOConfig
  [:or OIDCConfig SAMLConfig])

;;; ============================================================
;;; API Endpoints
;;; ============================================================

(api/defendpoint GET "/api/admin/sso-settings"
  "Get current SSO configuration.
   Returns all SSO settings (sensitive values masked)."
  []
  (api/check-superuser)
  
  (let [settings {:sso-enabled              (sso/sso-enabled)
                  :sso-type                 (sso/sso-type)
                  :sso-identity-provider-uri (sso/sso-identity-provider-uri)
                  :sso-client-id            (when (sso/sso-client-id) "••••••••")
                  :sso-client-secret        (when (sso/sso-client-secret) "••••••••")
                  :sso-user-provisioning    (sso/sso-user-provisioning)
                  :sso-group-sync           (sso/sso-group-sync)
                  :saml-idp-cert            (when (sso/saml-idp-cert) "••••••••")
                  :saml-sp-entity-id        (sso/saml-sp-entity-id)}]
    
    ;; Filter out nil values
    (into {} (remove (comp nil? second) settings))))

(api/defendpoint PUT "/api/admin/sso-settings"
  "Update SSO configuration.
   Validates configuration and applies settings."
  [:as {body :body}]
  (api/check-superuser)
  
  (mu/validate! SSOConfig body)
  
  (let [config-type (:sso-type body)]
    
    ;; Validate configuration based on type
    (case config-type
      :oidc (sso/validate-configuration (assoc body :sso-type :oidc))
      :saml (sso/validate-configuration (assoc body :sso-type :saml))
      (api/throw-400 (deferred-tru "Unsupported SSO type: {0}" config-type)))
    
    ;; Apply settings
    (doseq [[setting-key value] body]
      (when (not= setting-key :sso-type) ; sso-type is handled specially
        (let [setting-var (resolve (symbol (str "metabase.integrations.sso.core/" (name setting-key))))]
          (when setting-var
            (setting/set-value-of-type! setting-var value)))))
    
    ;; Set SSO type separately (it's a keyword setting)
    (setting/set-value-of-type! #'sso/sso-type config-type)
    
    ;; Return updated settings (with masked secrets)
    (api/check-superuser)
    (let [updated-settings {:sso-enabled              (sso/sso-enabled)
                            :sso-type                 (sso/sso-type)
                            :sso-identity-provider-uri (sso/sso-identity-provider-uri)
                            :sso-client-id            (when (sso/sso-client-id) "••••••••")
                            :sso-client-secret        (when (sso/sso-client-secret) "••••••••")
                            :sso-user-provisioning    (sso/sso-user-provisioning)
                            :sso-group-sync           (sso/sso-group-sync)
                            :saml-idp-cert            (when (sso/saml-idp-cert) "••••••••")
                            :saml-sp-entity-id        (sso/saml-sp-entity-id)}]
      
      (into {} (remove (comp nil? second) updated-settings)))))

(api/defendpoint DELETE "/api/admin/sso-settings"
  "Disable SSO and clear configuration."
  []
  (api/check-superuser)
  
  ;; Disable SSO
  (setting/set-value-of-type! #'sso/sso-enabled false)
  
  ;; Clear sensitive settings
  (doseq [setting-var [#'sso/sso-client-id
                       #'sso/sso-client-secret
                       #'sso/saml-idp-cert]]
    (setting/set-value-of-type! setting-var nil))
  
  {:status "disabled"})

(api/defendpoint POST "/api/admin/sso-settings/test"
  "Test SSO configuration.
   Validates configuration without applying changes."
  [:as {body :body}]
  (api/check-superuser)
  
  (mu/validate! SSOConfig body)
  
  (let [config-type (:sso-type body)]
    (try
      (case config-type
        :oidc (sso/validate-configuration (assoc body :sso-type :oidc))
        :saml (sso/validate-configuration (assoc body :sso-type :saml)))
      
      {:status "valid"
       :message "Configuration is valid"}
      
      (catch Exception e
        {:status "invalid"
         :error (.getMessage e)
         :details (ex-data e)}))))

;;; ============================================================
;;; Example Configuration Helpers
;;; ============================================================

(api/defendpoint GET "/api/admin/sso-settings/examples"
  "Get example configurations for common IdPs."
  []
  (api/check-superuser)
  
  {:azure-ad-oidc
   {:sso-enabled true
    :sso-type :oidc
    :sso-identity-provider-uri "https://login.microsoftonline.com/{tenant}/v2.0"
    :sso-client-id "{client-id}"
    :sso-client-secret "{client-secret}"
    :sso-user-provisioning true
    :sso-group-sync true}
   
   :azure-ad-saml
   {:sso-enabled true
    :sso-type :saml
    :sso-identity-provider-uri "https://login.microsoftonline.com/{tenant}/saml2"
    :saml-idp-cert "{base64-certificate}"
    :saml-sp-entity-id "metabase"
    :sso-user-provisioning true
    :sso-group-sync false}
   
   :keycloak-oidc
   {:sso-enabled true
    :sso-type :oidc
    :sso-identity-provider-uri "https://keycloak.example.com/realms/{realm}"
    :sso-client-id "metabase"
    :sso-client-secret "{client-secret}"
    :sso-user-provisioning true
    :sso-group-sync true}})

(api/define-routes)
