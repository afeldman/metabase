# Metabase MCP Integration for Goose AI Agent

> **License**: GNU Affero General Public License v3 (AGPL-3.0)
> **Copyright**: (c) 2024 Metabase contributors
> 
> This program is free software: you can redistribute it and/or modify
> it under the terms of the GNU Affero General Public License as published by
> the Free Software Foundation, either version 3 of the License, or
> (at your option) any later version.
> 
> This program is distributed in the hope that it will be useful,
> but WITHOUT ANY WARRANTY; without even the implied warranty of
> MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
> GNU Affero General Public License for more details.
> 
> You should have received a copy of the GNU Affero General Public License
> along with this program.  If not, see <http://www.gnu.org/licenses/>.
> 
> **AGPL Compliance Note**: If you modify this software and run it on a server
> accessible to users over a network, you must make the modified source code
> available to those users.

This document describes how to configure Goose AI agent to use Metabase as an MCP (Model Context Protocol) tool provider.

## Prerequisites

1. **Metabase Instance**: Running Metabase with MCP integration enabled
2. **Goose AI Agent**: Version supporting MCP extensions
3. **Authentication Token**: Metabase session token or API key

## Configuration

### 1. Goose Configuration File

Add the following to your Goose configuration (`~/.config/goose/config.yaml`):

```yaml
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

### 2. Environment Variables

Set the authentication token as an environment variable:

```bash
# Get session token (password login)
export METABASE_SESSION_TOKEN=$(curl -s -X POST http://localhost:3000/api/session \
  -H "Content-Type: application/json" \
  -d '{"username":"admin@example.com","password":"your-password"}' | jq -r .id)

# Or use API key (admin required)
export METABASE_SESSION_TOKEN="mb_your-api-key-here"
```

### 3. API Key Creation (Optional)

For machine-to-machine (M2M) access without browser login:

```bash
# Create API key (requires admin session)
curl -X POST http://localhost:3000/api/api-key \
  -H "X-Metabase-Session: <admin-session-token>" \
  -H "Content-Type: application/json" \
  -d '{
    "name": "goose-agent",
    "group_id": 1
  }'
```

## Available Tools

Once connected, Goose can use these Metabase tools:

### 1. `run_query`
Execute a Metabase question/query by ID.

**Parameters:**
- `card_id` (integer): Metabase Card (Question) ID
- `parameters` (array, optional): Dashboard filters

**Example:**
```json
{
  "toolName": "run_query",
  "arguments": {
    "card_id": 42,
    "parameters": [
      {
        "id": "date_filter",
        "type": "date",
        "value": "2024-01-01~2024-12-31"
      }
    ]
  }
}
```

### 2. `list_dashboards`
List all dashboards the current user has access to.

**Example:**
```json
{
  "toolName": "list_dashboards",
  "arguments": {}
}
```

### 3. `get_card`
Get metadata and results for a specific card.

**Parameters:**
- `card_id` (integer): Metabase Card ID

**Example:**
```json
{
  "toolName": "get_card",
  "arguments": {
    "card_id": 42
  }
}
```

### 4. `list_databases`
List all connected databases and their tables.

**Example:**
```json
{
  "toolName": "list_databases",
  "arguments": {}
}
```

### 5. `run_native_query`
Run native SQL query (admin only).

**Parameters:**
- `database_id` (integer): Database ID
- `sql` (string): SQL query

**Example:**
```json
{
  "toolName": "run_native_query",
  "arguments": {
    "database_id": 1,
    "sql": "SELECT * FROM users LIMIT 10"
  }
}
```

## SSO Integration

### SSO to MCP Flow

Users authenticated via SSO can use MCP with their existing session:

1. **SSO Login**: User logs in via `/auth/sso`
2. **Session Cookie**: Browser receives `metabase.SESSION` cookie
3. **MCP Access**: Use cookie or extract token for MCP

### Direct SSO Token (Future)

Planned feature for direct SSO token usage:

```bash
# After SSO login, get MCP token
export METABASE_SESSION_TOKEN="sso_generated-token"
```

## Testing the Integration

### 1. Test SSE Connection

```bash
curl -N -H "Authorization: Bearer $METABASE_SESSION_TOKEN" \
  http://localhost:3000/api/mcp/sse
```

### 2. Test Tool Listing

```bash
curl -X POST http://localhost:3000/api/mcp/message \
  -H "Authorization: Bearer $METABASE_SESSION_TOKEN" \
  -H "Content-Type: application/json" \
  -d '{
    "jsonrpc": "2.0",
    "method": "tools/list",
    "id": 1
  }'
```

### 3. Test Query Execution

```bash
curl -X POST http://localhost:3000/api/mcp/message \
  -H "Authorization: Bearer $METABASE_SESSION_TOKEN" \
  -H "Content-Type: application/json" \
  -d '{
    "jsonrpc": "2.0",
    "method": "tools/call",
    "params": {
      "toolName": "list_dashboards",
      "arguments": {}
    },
    "id": 2
  }'
```

## Troubleshooting

### Common Issues

1. **401 Unauthorized**
   - Check token validity
   - Ensure user is active
   - Verify token has not expired

2. **404 Not Found**
   - Ensure MCP routes are enabled
   - Check Metabase version supports MCP

3. **SSE Connection Drops**
   - Increase timeout in Goose config
   - Check network stability
   - Verify server supports long-lived connections

### Logging

Enable debug logging in Metabase:

```bash
# Set log level
export MB_LOG_LEVEL=debug

# Or in Metabase admin panel
# Admin → Settings → Logs → Log Level = DEBUG
```

## Security Considerations

1. **Token Security**
   - Store tokens securely (env vars, secret manager)
   - Rotate tokens regularly
   - Use minimal required permissions

2. **Network Security**
   - Use HTTPS in production
   - Restrict access to trusted IPs
   - Enable rate limiting

3. **Data Access**
   - MCP respects Metabase permissions
   - Users only see data they have access to
   - Audit logs track all MCP activity

## Example Use Cases

### 1. Automated Reporting
```bash
# Goose can automatically generate reports
goose "Generate weekly sales report from Metabase dashboard 42"
```

### 2. Data Exploration
```bash
# Explore database schema
goose "List all tables in the production database"
```

### 3. Query Assistance
```bash
# Help write and execute queries
goose "Show me the top 10 customers by revenue"
```

## Support

- **Documentation**: `/api/mcp/example-config` endpoint
- **API Reference**: `/api/mcp/info` endpoint
- **Admin Panel**: SSO configuration under Admin → Authentication
