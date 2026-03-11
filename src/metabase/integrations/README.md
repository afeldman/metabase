# Metabase SSO & MCP Integration

This module provides generic SSO integration and MCP (Model Context Protocol) server functionality for Metabase.

## License

Copyright (c) 2024 Metabase contributors

This program is free software: you can redistribute it and/or modify
it under the terms of the GNU Affero General Public License as published by
the Free Software Foundation, either version 3 of the License, or
(at your option) any later version.

This program is distributed in the hope that it will be useful,
but WITHOUT ANY WARRANTY; without even the implied warranty of
MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
GNU Affero General Public License for more details.

You should have received a copy of the GNU Affero General Public License
along with this program.  If not, see <http://www.gnu.org/licenses/>.

## Overview

### SSO Integration
- Generic OIDC (OpenID Connect) support
- SAML 2.0 support
- User provisioning and group synchronization
- Support for Azure AD, Keycloak, Google Workspace, and other IdPs

### MCP Server
- Model Context Protocol implementation
- JSON-RPC 2.0 with Server-Sent Events (SSE)
- 5 integrated Metabase tools
- Multi-method authentication

### Integration Features
- SSO to MCP session flow
- API key support for machine-to-machine access
- Goose AI agent integration
- Comprehensive documentation

## AGPL Compliance Notes

As this software is licensed under the GNU Affero General Public License v3:

1. **Source Code Availability**: If you modify this software and run it on a server accessible to users over a network, you must make the modified source code available to those users.

2. **Network Interaction**: The AGPL specifically covers software that interacts with users over a network. This includes:
   - The SSO authentication endpoints
   - The MCP server endpoints
   - Any API endpoints exposed by this module

3. **Derivative Works**: Any modifications to this code must be released under the same AGPL license.

4. **Commercial Use**: You may use this software commercially, but you must comply with the AGPL requirements, including source code availability for network-interactive versions.

## Installation

See the main Metabase documentation for installation instructions. This module is integrated into the Metabase codebase.

## Configuration

### SSO Configuration
```bash
curl -X PUT http://localhost:3000/api/admin/sso-settings \
  -H "X-Metabase-Session: <superuser-session>" \
  -H "Content-Type: application/json" \
  -d '{
    "sso-enabled": true,
    "sso-type": "oidc",
    "sso-identity-provider-uri": "https://login.microsoftonline.com/<tenant>/v2.0",
    "sso-client-id": "...",
    "sso-client-secret": "..."
  }'
```

### MCP Configuration
```yaml
# Goose configuration example
extensions:
  metabase:
    type: sse
    uri: http://localhost:3000/api/mcp/sse
    name: metabase
    display_name: Metabase BI
    description: Query dashboards and run analytics via Metabase
    enabled: true
    timeout: 60
    env_keys:
      - METABASE_SESSION_TOKEN
```

## Development

### Building
```bash
# Build Metabase with SSO & MCP integration
clojure -M:run
```

### Testing
```bash
# Run SSO tests
clojure -X:test :patterns '["metabase.integrations.sso.*"]'

# Run MCP tests  
clojure -X:test :patterns '["metabase.integrations.mcp.*"]'
```

## Contributing

Contributions are welcome! Please ensure that:
1. All contributions are licensed under AGPL v3
2. Code follows Metabase development conventions
3. Tests are included for new functionality
4. Documentation is updated

## Legal

This software is provided "as is", without warranty of any kind, express or implied, including but not limited to the warranties of merchantability, fitness for a particular purpose and noninfringement.

For the full license text, see [LICENSE-AGPL.txt](../LICENSE-AGPL.txt) in the root directory.
