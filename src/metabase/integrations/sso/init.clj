;; Copyright (c) 2024 Metabase contributors
;; This file is part of Metabase, licensed under the GNU Affero General Public License v3.
;; See the LICENSE-AGPL.txt file in the root directory for details.

(ns metabase.integrations.sso.init
  "Initialization namespace for generic SSO integration.
   Required in main application startup to register multimethods and load settings."
  (:require
   [metabase.integrations.sso.core]
   [metabase.integrations.sso.oidc]
   [metabase.integrations.sso.saml]
   [metabase.integrations.sso.saml-metadata]
   [metabase.integrations.sso.user]))
