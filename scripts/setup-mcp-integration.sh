#!/bin/bash
# Metabase MCP Integration Setup Script
# This script helps set up Metabase MCP integration with Goose AI agent

set -e

# Colors for output
RED='\033[0;31m'
GREEN='\033[0;32m'
YELLOW='\033[1;33m'
NC='\033[0m' # No Color

echo -e "${GREEN}Metabase MCP Integration Setup${NC}"
echo "======================================"

# Check dependencies
check_dependency() {
    if ! command -v $1 &> /dev/null; then
        echo -e "${RED}Error: $1 is not installed${NC}"
        echo "Please install $1 to continue"
        exit 1
    fi
}

echo -e "${YELLOW}Checking dependencies...${NC}"
check_dependency curl
check_dependency jq

# Configuration
METABASE_URL="${METABASE_URL:-http://localhost:3000}"
CONFIG_DIR="${HOME}/.config/goose"
CONFIG_FILE="${CONFIG_DIR}/config.yaml"
EXAMPLE_CONFIG="${CONFIG_DIR}/metabase-example.yaml"

# Get credentials
read -p "Metabase URL [${METABASE_URL}]: " input_url
METABASE_URL="${input_url:-${METABASE_URL}}"

echo -e "\n${YELLOW}Select authentication method:${NC}"
echo "1) Username/Password (get session token)"
echo "2) API Key (already have one)"
echo "3) SSO Token (if using SSO)"
read -p "Choice [1]: " auth_choice
auth_choice="${auth_choice:-1}"

case $auth_choice in
    1)
        read -p "Username/Email: " username
        read -sp "Password: " password
        echo
        
        echo -e "${YELLOW}Getting session token...${NC}"
        TOKEN=$(curl -s -X POST "${METABASE_URL}/api/session" \
            -H "Content-Type: application/json" \
            -d "{\"username\":\"${username}\",\"password\":\"${password}\"}" \
            | jq -r '.id')
        
        if [ "$TOKEN" = "null" ] || [ -z "$TOKEN" ]; then
            echo -e "${RED}Failed to get session token${NC}"
            exit 1
        fi
        ;;
    
    2)
        read -p "API Key (starts with 'mb_'): " TOKEN
        if [[ ! "$TOKEN" =~ ^mb_ ]]; then
            echo -e "${RED}Invalid API key format${NC}"
            exit 1
        fi
        ;;
    
    3)
        read -p "SSO Token (starts with 'sso_'): " TOKEN
        echo -e "${YELLOW}Note: SSO token support is experimental${NC}"
        ;;
    
    *)
        echo -e "${RED}Invalid choice${NC}"
        exit 1
        ;;
esac

echo -e "${GREEN}✓ Authentication successful${NC}"

# Test connection
echo -e "\n${YELLOW}Testing MCP connection...${NC}"
if curl -s -H "Authorization: Bearer ${TOKEN}" \
    "${METABASE_URL}/api/mcp/info" > /dev/null 2>&1; then
    echo -e "${GREEN}✓ MCP endpoint is accessible${NC}"
else
    echo -e "${RED}✗ MCP endpoint not accessible${NC}"
    echo "Make sure Metabase has MCP integration enabled"
    exit 1
fi

# Create Goose config directory
mkdir -p "${CONFIG_DIR}"

# Create example Goose config
cat > "${EXAMPLE_CONFIG}" << EOF
# Metabase MCP Configuration for Goose
# Save this as ~/.config/goose/config.yaml or merge with existing config

extensions:
  metabase:
    type: sse
    uri: ${METABASE_URL}/api/mcp/sse
    name: metabase
    display_name: Metabase BI
    description: Query dashboards and run analytics via Metabase
    enabled: true
    timeout: 60
    env_keys:
      - METABASE_SESSION_TOKEN

# Example environment setup
# export METABASE_SESSION_TOKEN="${TOKEN}"
# goose "List all dashboards in Metabase"
EOF

echo -e "\n${GREEN}Configuration created:${NC} ${EXAMPLE_CONFIG}"

# Create setup script
cat > "${CONFIG_DIR}/setup-metabase.sh" << 'EOF'
#!/bin/bash
# Setup Metabase MCP environment

export METABASE_URL="http://localhost:3000"
export METABASE_SESSION_TOKEN="your-token-here"

echo "Metabase MCP environment set up"
echo "Run: goose 'List all dashboards in Metabase'"
EOF

chmod +x "${CONFIG_DIR}/setup-metabase.sh"

# Create test script
cat > "${CONFIG_DIR}/test-metabase.sh" << EOF
#!/bin/bash
# Test Metabase MCP integration

set -e

if [ -z "\${METABASE_SESSION_TOKEN}" ]; then
    echo "Error: METABASE_SESSION_TOKEN not set"
    echo "Run: source ${CONFIG_DIR}/setup-metabase.sh"
    exit 1
fi

echo "Testing Metabase MCP integration..."
echo "======================================"

# Test 1: Get MCP info
echo -e "\n1. Testing MCP info endpoint:"
curl -s -H "Authorization: Bearer \${METABASE_SESSION_TOKEN}" \\
    "\${METABASE_URL:-http://localhost:3000}/api/mcp/info" | jq .

# Test 2: List tools via SSE (first message)
echo -e "\n2. Testing SSE connection (timeout after 5s):"
timeout 5 curl -N -H "Authorization: Bearer \${METABASE_SESSION_TOKEN}" \\
    "\${METABASE_URL:-http://localhost:3000}/api/mcp/sse" 2>/dev/null | head -20 || true

# Test 3: List tools via JSON-RPC
echo -e "\n3. Testing tools listing:"
curl -s -X POST "\${METABASE_URL:-http://localhost:3000}/api/mcp/message" \\
    -H "Authorization: Bearer \${METABASE_SESSION_TOKEN}" \\
    -H "Content-Type: application/json" \\
    -d '{
        "jsonrpc": "2.0",
        "method": "tools/list",
        "id": "test-1"
    }' | jq .

echo -e "\n\${GREEN}✓ All tests completed\${NC}"
echo "You can now use Metabase tools with Goose AI agent"
EOF

chmod +x "${CONFIG_DIR}/test-metabase.sh"

# Summary
echo -e "\n${GREEN}Setup Complete!${NC}"
echo "======================"
echo -e "1. ${YELLOW}Add to your Goose config:${NC}"
echo "   Copy the configuration from: ${EXAMPLE_CONFIG}"
echo "   to: ${CONFIG_FILE}"
echo ""
echo -e "2. ${YELLOW}Set environment variable:${NC}"
echo "   export METABASE_SESSION_TOKEN=\"${TOKEN}\""
echo ""
echo -e "3. ${YELLOW}Test the integration:${NC}"
echo "   ${CONFIG_DIR}/test-metabase.sh"
echo ""
echo -e "4. ${YELLOW}Use with Goose:${NC}"
echo "   goose 'List all dashboards in Metabase'"
echo ""
echo -e "5. ${YELLOW}Example API calls:${NC}"
echo "   # List dashboards"
echo "   curl -X POST ${METABASE_URL}/api/mcp/message \\"
echo "     -H 'Authorization: Bearer ${TOKEN}' \\"
echo "     -H 'Content-Type: application/json' \\"
echo "     -d '{\"jsonrpc\":\"2.0\",\"method\":\"tools/call\",\"params\":{\"toolName\":\"list_dashboards\",\"arguments\":{}},\"id\":1}'"
echo ""
echo -e "${GREEN}For more information, see:${NC}"
echo "- ${METABASE_URL}/api/mcp/example-config"
echo "- docs/mcp-goose-integration.md"

# Clean up sensitive data
unset password
unset TOKEN
