;; Copyright (c) 2024 Metabase contributors
;; This file is part of Metabase, licensed under the GNU Affero General Public License v3.
;; See the LICENSE-AGPL.txt file in the root directory for details.

(ns metabase.api.sso
  "API endpoints for generic SSO integration."
  (:require
   [compojure.core :refer [GET POST context]]
   [metabase.api.common :as api]
   [metabase.integrations.sso.core :as sso]
   [metabase.util.i18n :refer [deferred-tru tru]]
   [ring.util.response :as response]))

;;; ============================================================
;;; SSO Authentication Routes
;;; ============================================================

(api/defendpoint GET "/auth/sso"
  "Initiate SSO login flow.
   Redirects to configured Identity Provider."
  []
  (api/check-sso-enabled)
  (if-let [result (sso/initiate-sso-login api/*request*)]
    result
    (api/throw-404 (deferred-tru "SSO not configured"))))

(api/defendpoint POST "/auth/sso/callback"
  "Handle SSO callback from Identity Provider.
   Processes authentication response and creates session."
  []
  (api/check-sso-enabled)
  (if-let [result (sso/handle-sso-callback api/*request*)]
    result
    (api/throw-400 (deferred-tru "SSO callback failed"))))

(api/defendpoint GET "/auth/sso/logout"
  "Initiate SSO logout.
   Clears local session and optionally redirects to IdP for global logout."
  []
  (api/check-sso-enabled)
  (if-let [result (sso/handle-sso-logout api/*request*)]
    result
    (response/redirect "/auth/logout")))

(api/defendpoint GET "/auth/sso/metadata"
  "Get SAML Service Provider metadata.
   Returns XML metadata for IdP configuration."
  []
  (api/check-sso-enabled)
  (if-let [result (sso/get-sso-metadata api/*request*)]
    result
    (api/throw-404 (deferred-tru "SSO metadata not available"))))

;;; ============================================================
;;; Helper Middleware
;;; ============================================================

(defn- check-sso-enabled
  "Middleware to check if SSO is enabled."
  [handler]
  (fn [request respond raise]
    (if (sso/sso-enabled)
      (handler request respond raise)
      (respond {:status 404
                :body "SSO not enabled"}))))

;;; ============================================================
;;; Route Definitions
;;; ============================================================

(def ^:private sso-auth-routes
  (context "/auth" []
    (GET "/sso" [] (api/check-sso-enabled) (sso/initiate-sso-login api/*request*))
    (POST "/sso/callback" [] (api/check-sso-enabled) (sso/handle-sso-callback api/*request*))
    (GET "/sso/logout" [] (api/check-sso-enabled) (sso/handle-sso-logout api/*request*))
    (GET "/sso/metadata" [] (api/check-sso-enabled) (sso/get-sso-metadata api/*request*))))

(def sso-routes
  "SSO routes for integration into main router."
  sso-auth-routes)

(api/define-routes)
