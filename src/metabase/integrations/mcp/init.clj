;; Copyright (c) 2024 Metabase contributors
;; This file is part of Metabase, licensed under the GNU Affero General Public License v3.
;; See the LICENSE-AGPL.txt file in the root directory for details.

(ns metabase.integrations.mcp.init
  "Initialization namespace for MCP integration.
   Required in main application startup to register MCP server."
  (:require
   [metabase.integrations.mcp.auth]
   [metabase.integrations.mcp.server]
   [metabase.integrations.mcp.tools]))
