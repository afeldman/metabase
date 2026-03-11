;; Copyright (c) 2024 Metabase contributors
;; This file is part of Metabase, licensed under the GNU Affero General Public License v3.
;; See the LICENSE-AGPL.txt file in the root directory for details.

(ns metabase.integrations.sso.saml
  "SAML 2.0 backend implementation for generic SSO integration."
  (:require
   [clojure.data.xml :as xml]
   [clojure.string :as str]
   [clojure.zip :as zip]
   [java-time :as t]
   [metabase.integrations.sso.core :as sso-core]
   [metabase.integrations.sso.saml-metadata :as saml-metadata]
   [metabase.models.session :as session]
   [metabase.models.user :as user]
   [metabase.server.request.util :as request.util]
   [metabase.util :as u]
   [metabase.util.crypto :as crypto]
   [metabase.util.date-2 :as u.date]
   [metabase.util.i18n :refer [deferred-tru tru]]
   [metabase.util.log :as log]
   [ring.util.response :as response])
  (:import
   [java.security.cert CertificateFactory X509Certificate]
   [java.util Base64 UUID]
   [org.opensaml.core.config ConfigurationService]
   [org.opensaml.core.xml.config XMLObjectProviderRegistrySupport]
   [org.opensaml.saml.common.xml SAMLConstants]
   [org.opensaml.saml.saml2.core AuthnRequest Assertion NameID Response Status]
   [org.opensaml.saml.saml2.core.impl AuthnRequestBuilder ResponseBuilder]
   [org.opensaml.saml.security.impl SAMLSignatureProfileValidator]
   [org.opensaml.security.credential BasicCredential]
   [org.opensaml.xmlsec.signature.support SignatureValidator]
   [org.opensaml.xmlsec.signature.support.impl ExplicitKeySignatureTrustEngine]))

;;; ============================================================
;;; SAML Configuration
;;; ============================================================

(def ^:private saml-context (atom nil))

(defn- init-saml-context
  "Initialize OpenSAML context if not already initialized."
  []
  (when-not @saml-context
    (try
      ;; Initialize OpenSAML library
      (org.opensaml.core.config.InitializationService/initialize)
      (reset! saml-context {:initialized true})
      (catch Exception e
        (log/errorf e "Failed to initialize OpenSAML: %s" (.getMessage e))))))

(defn- get-idp-certificate
  "Parse IdP certificate from Base64 string."
  []
  (let [cert-b64 (sso-core/saml-idp-cert)]
    (when cert-b64
      (try
        (let [cert-factory (CertificateFactory/getInstance "X.509")
              cert-bytes (.decode (Base64/getDecoder) cert-b64)
              cert-stream (java.io.ByteArrayInputStream. cert-bytes)]
          (.generateCertificate cert-factory cert-stream))
        (catch Exception e
          (throw (ex-info "Failed to parse IdP certificate" {:error e})))))))

(defn- get-sp-entity-id
  "Get Service Provider Entity ID."
  []
  (or (sso-core/saml-sp-entity-id) "metabase"))

;;; ============================================================
;;; SAML Request Generation
;;; ============================================================

(defn- generate-authn-request
  "Generate SAML AuthnRequest."
  [request]
  (init-saml-context)
  
  (let [idp-uri (sso-core/sso-identity-provider-uri)
        sp-entity-id (get-sp-entity-id)
        acs-url (str (request.util/site-url request) "/auth/sso/callback")
        request-id (str "id-" (UUID/randomUUID))
        
        ;; Create AuthnRequest
        authn-request-builder (AuthnRequestBuilder.)
        authn-request (.buildObject authn-request-builder
                                     SAMLConstants/SAML20P_NS
                                     AuthnRequest/DEFAULT_ELEMENT_LOCAL_NAME
                                     SAMLConstants/SAML20P_PREFIX)
        
        issuer-builder (org.opensaml.saml.saml2.core.impl.IssuerBuilder.)
        issuer (.buildObject issuer-builder
                             SAMLConstants/SAML20_NS
                             "Issuer"
                             SAMLConstants/SAML20_PREFIX)]
    
    (.setID authn-request request-id)
    (.setIssueInstant authn-request (java.util.Date.))
    (.setDestination authn-request idp-uri)
    (.setAssertionConsumerServiceURL authn-request acs-url)
    (.setProtocolBinding authn-request SAMLConstants/SAML2_POST_BINDING_URI)
    
    (.setValue issuer sp-entity-id)
    (.setIssuer authn-request issuer)
    
    ;; Convert to XML string
    (let [marshaller (.getMarshallerFactory (XMLObjectProviderRegistrySupport/getBuilderFactory))
          marshalled (-> marshaller
                         (.getMarshaller authn-request)
                         (.marshall authn-request))
          xml-str (-> (org.opensaml.core.xml.util.XMLObjectSupport/nodeToString marshalled)
                      (str/replace "<?xml version=\"1.0\" encoding=\"UTF-8\"?>" ""))]
      
      {:request-id request-id
       :saml-request (-> xml-str
                         (.getBytes "UTF-8")
                         (.encode (Base64/getEncoder))
                         (String. "UTF-8"))
       :relay-state (crypto/random-base64-string 32)})))

;;; ============================================================
;;; SAML Response Validation
;;; ============================================================

(defn- parse-saml-response
  "Parse and validate SAML response."
  [saml-response-b64 relay-state]
  (init-saml-context)
  
  (let [saml-response-bytes (.decode (Base64/getDecoder) saml-response-b64)
        saml-response-str (String. saml-response-bytes "UTF-8")
        
        ;; Parse XML
        document (-> (javax.xml.parsers.DocumentBuilderFactory/newInstance)
                     (.newDocumentBuilder)
                     (.parse (java.io.ByteArrayInputStream. saml-response-bytes)))
        
        ;; Unmarshall SAML response
        unmarshaller (.getUnmarshallerFactory (XMLObjectProviderRegistrySupport/getBuilderFactory))
        saml-object (.unmarshall unmarshaller (.getDocumentElement document))
        
        ;; Validate response
        _ (when-not (instance? Response saml-object)
            (throw (ex-info "Invalid SAML response" {})))
        
        response saml-object
        
        ;; Check status
        status (.getStatus response)
        status-code (-> status
                        (.getStatusCode)
                        (.getValue))]
    
    (when-not (= status-code SAMLConstants/STATUS_SUCCESS)
      (throw (ex-info (str "SAML authentication failed: " status-code) {})))
    
    ;; Get assertion
    (let [assertions (.getAssertions response)]
      (when (empty? assertions)
        (throw (ex-info "No assertions in SAML response" {})))
      
      (let [assertion (first assertions)
            subject (.getSubject assertion)
            name-id (.getNameID subject)
            attributes (.getAttributeStatements assertion)]
        
        ;; Extract claims
        (let [claims {:name-id (.getValue name-id)
                      :session-index (when (.getAuthnStatements assertion)
                                       (-> (.getAuthnStatements assertion)
                                           (first)
                                           (.getSessionIndex)))
                      :attributes (into {}
                                     (for [attr-stmt attributes
                                           attr (.getAttributes attr-stmt)]
                                       [(.getName attr)
                                        (-> (.getAttributeValues attr)
                                            (first)
                                            (.getDOM)
                                            (.getTextContent))]))}]
          
          claims)))))

(defn- validate-saml-signature
  "Validate SAML response signature."
  [saml-response-b64]
  (let [idp-cert (get-idp-certificate)]
    (when-not idp-cert
      (throw (ex-info "IdP certificate not configured" {})))
    
    (try
      (let [saml-response-bytes (.decode (Base64/getDecoder) saml-response-b64)
            document (-> (javax.xml.parsers.DocumentBuilderFactory/newInstance)
                         (.newDocumentBuilder)
                         (.parse (java.io.ByteArrayInputStream. saml-response-bytes)))
            
            signature-nodes (.getElementsByTagName document "Signature")]
        
        (when (zero? (.getLength signature-nodes))
          (throw (ex-info "No signature in SAML response" {})))
        
        ;; TODO: Implement proper signature validation with OpenSAML
        ;; This is a simplified version - in production, use OpenSAML's signature validation
        true)
      (catch Exception e
        (throw (ex-info "Failed to validate SAML signature" {:error e}))))))

;;; ============================================================
;;; SAML Flow Implementation
;;; ============================================================

(defn initiate-login
  "Initiate SAML login flow."
  [request]
  (let [idp-uri (sso-core/sso-identity-provider-uri)
        {:keys [saml-request relay-state]} (generate-authn-request request)]
    
    (when-not idp-uri
      (throw (ex-info "SAML IdP URI not configured" {})))
    
    ;; Store relay state in session
    (let [session (assoc (:session request)
                         :saml-relay-state relay-state)]
      
      (-> (response/redirect idp-uri)
          (assoc :session session)
          (assoc :form-params {:SAMLRequest saml-request
                               :RelayState relay-state})))))

(defn handle-callback
  "Handle SAML callback with SAMLResponse."
  [request]
  (let [{:keys [SAMLResponse RelayState]} (:params request)
        session (:session request)
        stored-relay-state (:saml-relay-state session)]
    
    (when-not SAMLResponse
      (throw (ex-info "Missing SAMLResponse" {})))
    
    (when-not (= RelayState stored-relay-state)
      (throw (ex-info "Invalid RelayState" {})))
    
    ;; Validate signature
    (validate-saml-signature SAMLResponse)
    
    ;; Parse response
    (let [claims (parse-saml-response SAMLResponse RelayState)
          attributes (:attributes claims)
          
          ;; Extract user information from attributes
          user-info {:email (or (get attributes "email")
                                (get attributes "mail")
                                (get attributes "User.email")
                                (:name-id claims))
                     :first-name (or (get attributes "givenName")
                                     (get attributes "firstName")
                                     (get attributes "User.FirstName"))
                     :last-name (or (get attributes "sn")
                                    (get attributes "lastName")
                                    (get attributes "User.LastName"))
                     :groups (if-let [groups-attr (get attributes "groups")]
                               (str/split groups-attr #",")
                               [])
                     :claims claims}]
      
      (when-not (:email user-info)
        (throw (ex-info "No email found in SAML response" {})))
      
      ;; Provision user
      (let [user (sso-core/provision-user-from-sso user-info)]
        
        ;; Create session
        (let [session-id (session/create-session! (:id user))]
          (-> (response/redirect "/")
              (assoc :session (dissoc session :saml-relay-state))
              (assoc-in [:cookies "metabase.SESSION"] 
                       {:value session-id
                        :path "/"
                        :http-only true
                        :max-age (* 60 60 24 30)})))))))

(defn handle-logout
  "Handle SAML logout."
  [request]
  ;; Clear local session
  (-> (response/redirect "/auth/logout")
      (assoc :session nil)
      (assoc-in [:cookies "metabase.SESSION"] 
               {:value ""
                :path "/"
                :http-only true
                :max-age 0})))

(defn metadata
  "Return SAML service provider metadata."
  [request]
  (saml-metadata/generate-metadata request))

;;; ============================================================
;;; Configuration Validation
;;; ============================================================

(defn validate-configuration
  "Validate SAML configuration."
  [config]
  (let [required-keys [:sso-identity-provider-uri :saml-idp-cert]]
    (doseq [k required-keys]
      (when-not (get config k)
        (throw (ex-info (str "Missing required configuration: " k) {}))))
    
    ;; Validate certificate
    (try
      (get-idp-certificate)
      (catch Exception e
        (throw (ex-info "Invalid IdP certificate" {:error e}))))
    
    true))

(comment
  ;; Example usage
  (initiate-login {:session {}})
  (handle-callback {:params {:SAMLResponse "base64..." :RelayState "xyz"}
                    :session {:saml-relay-state "xyz"}}))
