(ns metabase.integrations.mcp.init
  "Initialization namespace for MCP integration.
   Required in main application startup to register MCP server."
  (:require
   [metabase.integrations.mcp.auth]
   [metabase.integrations.mcp.server]
   [metabase.integrations.mcp.tools]))
