;; Copyright (c) 2024 Metabase contributors
;; This file is part of Metabase, licensed under the GNU Affero General Public License v3.
;; See the LICENSE-AGPL.txt file in the root directory for details.

(ns metabase.integrations.sso.saml-metadata
  "SAML 2.0 Service Provider metadata generation."
  (:require
   [clojure.data.xml :as xml]
   [clojure.string :as str]
   [metabase.integrations.sso.core :as sso-core]
   [metabase.server.request.util :as request.util]
   [metabase.util :as u]
   [metabase.util.crypto :as crypto]
   [metabase.util.date-2 :as u.date]
   [metabase.util.i18n :refer [deferred-tru tru]]
   [ring.util.response :as response])
  (:import
   [java.util Base64 UUID]))

;;; ============================================================
;;; SAML Metadata Generation
;;; ============================================================

(def ^:private saml-ns
  {:md "urn:oasis:names:tc:SAML:2.0:metadata"
   :ds "http://www.w3.org/2000/09/xmldsig#"
   :saml "urn:oasis:names:tc:SAML:2.0:assertion"})

(defn- generate-entity-id
  "Generate Entity ID for Service Provider."
  [request]
  (let [sp-entity-id (sso-core/saml-sp-entity-id)
        site-url (request.util/site-url request)]
    (if (= sp-entity-id "metabase")
      (str site-url "/auth/sso/metadata")
      sp-entity-id)))

(defn- generate-certificate
  "Generate self-signed certificate for SP metadata (simplified version).
   In production, use a proper certificate."
  []
  (comment
    ;; This would generate a proper certificate in production
    ;; For now, we return a placeholder
    "MIIE..."))

(defn generate-metadata
  "Generate SAML Service Provider metadata XML."
  [request]
  (let [entity-id (generate-entity-id request)
        site-url (request.util/site-url request)
        acs-url (str site-url "/auth/sso/callback")
        slo-url (str site-url "/auth/sso/logout")
        cert-b64 (generate-certificate)
        
        metadata-xml
        (xml/sexp-as-element
         [:md:EntityDescriptor
          {:xmlns:md "urn:oasis:names:tc:SAML:2.0:metadata"
           :xmlns:ds "http://www.w3.org/2000/09/xmldsig#"
           :xmlns:saml "urn:oasis:names:tc:SAML:2.0:assertion"
           :entityID entity-id
           :ID (str "_" (UUID/randomUUID))}
          
          [:md:SPSSODescriptor
           {:AuthnRequestsSigned "false"
            :WantAssertionsSigned "true"
            :protocolSupportEnumeration "urn:oasis:names:tc:SAML:2.0:protocol"}
           
           [:md:KeyDescriptor
            {:use "signing"}
            [:ds:KeyInfo
             {:xmlns:ds "http://www.w3.org/2000/09/xmldsig#"}
             [:ds:X509Data
              [:ds:X509Certificate cert-b64]]]]
           
           [:md:KeyDescriptor
            {:use "encryption"}
            [:ds:KeyInfo
             {:xmlns:ds "http://www.w3.org/2000/09/xmldsig#"}
             [:ds:X509Data
              [:ds:X509Certificate cert-b64]]]]
           
           [:md:SingleLogoutService
            {:Binding "urn:oasis:names:tc:SAML:2.0:bindings:HTTP-Redirect"
             :Location slo-url
             :ResponseLocation slo-url}]
           
           [:md:NameIDFormat "urn:oasis:names:tc:SAML:1.1:nameid-format:emailAddress"]
           [:md:NameIDFormat "urn:oasis:names:tc:SAML:2.0:nameid-format:transient"]
           [:md:NameIDFormat "urn:oasis:names:tc:SAML:2.0:nameid-format:persistent"]
           [:md:NameIDFormat "urn:oasis:names:tc:SAML:1.1:nameid-format:unspecified"]
           
           [:md:AssertionConsumerService
            {:Binding "urn:oasis:names:tc:SAML:2.0:bindings:HTTP-POST"
             :Location acs-url
             :index "0"
             :isDefault "true"}]]])]
    
    {:status 200
     :headers {"Content-Type" "application/samlmetadata+xml"
               "Content-Disposition" "attachment; filename=\"metabase-saml-metadata.xml\""}
     :body (xml/indent-str metadata-xml)}))

(defn get-metadata-url
  "Get URL for SAML metadata endpoint."
  [request]
  (str (request.util/site-url request) "/auth/sso/metadata"))

(comment
  ;; Example usage
  (generate-metadata {:headers {"host" "localhost:3000" "x-forwarded-proto" "http"}})
  
  ;; Example metadata XML structure:
  ;; <?xml version="1.0" encoding="UTF-8"?>
  ;; <md:EntityDescriptor xmlns:md="urn:oasis:names:tc:SAML:2.0:metadata"
  ;;                      entityID="http://localhost:3000/auth/sso/metadata">
  ;;   <md:SPSSODescriptor AuthnRequestsSigned="false" WantAssertionsSigned="true"
  ;;                       protocolSupportEnumeration="urn:oasis:names:tc:SAML:2.0:protocol">
  ;;     <md:KeyDescriptor use="signing">
  ;;       <ds:KeyInfo xmlns:ds="http://www.w3.org/2000/09/xmldsig#">
  ;;         <ds:X509Data>
  ;;           <ds:X509Certificate>MIIE...</ds:X509Certificate>
  ;;         </ds:X509Data>
  ;;       </ds:KeyInfo>
  ;;     </md:KeyDescriptor>
  ;;     <md:SingleLogoutService Binding="urn:oasis:names:tc:SAML:2.0:bindings:HTTP-Redirect"
  ;;                             Location="http://localhost:3000/auth/sso/logout"/>
  ;;     <md:NameIDFormat>urn:oasis:names:tc:SAML:1.1:nameid-format:emailAddress</md:NameIDFormat>
  ;;     <md:AssertionConsumerService Binding="urn:oasis:names:tc:SAML:2.0:bindings:HTTP-POST"
  ;;                                  Location="http://localhost:3000/auth/sso/callback"
  ;;                                  index="0" isDefault="true"/>
  ;;   </md:SPSSODescriptor>
  ;; </md:EntityDescriptor>
  )
