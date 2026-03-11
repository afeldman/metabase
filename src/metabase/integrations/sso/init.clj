(ns metabase.integrations.sso.init
  "Initialization namespace for generic SSO integration.
   Required in main application startup to register multimethods and load settings."
  (:require
   [metabase.integrations.sso.core]
   [metabase.integrations.sso.oidc]
   [metabase.integrations.sso.saml]
   [metabase.integrations.sso.saml-metadata]
   [metabase.integrations.sso.user]))
