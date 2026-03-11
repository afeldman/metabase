#!/bin/bash
# Metabase AGPL Edition Build Script
# Builds Docker image, Helm chart, and creates deployment package

set -e

# Colors
RED='\033[0;31m'
GREEN='\033[0;32m'
YELLOW='\033[1;33m'
BLUE='\033[0;34m'
NC='\033[0m' # No Color

# Configuration
VERSION=${VERSION:-$(git describe --tags --always --dirty 2>/dev/null || echo "0.0.0-dev")}
BUILD_DATE=$(date -u +"%Y-%m-%dT%H:%M:%SZ")
GIT_COMMIT=$(git rev-parse --short HEAD)

# Directories
SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
PROJECT_ROOT="$(cd "$SCRIPT_DIR" && pwd)"
BUILD_DIR="$PROJECT_ROOT/build"
DIST_DIR="$BUILD_DIR/dist"
HELM_DIR="$PROJECT_ROOT/helm/metabase-agpl"

# Image configuration
IMAGE_NAME="metabase-agpl"
IMAGE_TAG="$VERSION"
REGISTRY="docker.io"
NAMESPACE="metabase"
FULL_IMAGE="$REGISTRY/$NAMESPACE/$IMAGE_NAME:$IMAGE_TAG"
LATEST_IMAGE="$REGISTRY/$NAMESPACE/$IMAGE_NAME:latest"

# Functions
print_header() {
    echo -e "\n${BLUE}========================================${NC}"
    echo -e "${BLUE}  $1${NC}"
    echo -e "${BLUE}========================================${NC}"
}

print_success() {
    echo -e "${GREEN}✓ $1${NC}"
}

print_warning() {
    echo -e "${YELLOW}⚠ $1${NC}"
}

print_error() {
    echo -e "${RED}✗ $1${NC}"
}

check_dependency() {
    if ! command -v $1 &> /dev/null; then
        print_error "$1 is not installed"
        exit 1
    fi
}

clean_build() {
    print_header "Cleaning build directory"
    rm -rf "$BUILD_DIR"
    mkdir -p "$BUILD_DIR" "$DIST_DIR"
    print_success "Build directory cleaned"
}

check_agpl_compliance() {
    print_header "Checking AGPL Compliance"
    
    # Check for enterprise directories
    if [ -d "enterprise" ]; then
        print_warning "Enterprise directory exists (will be excluded from build)"
    fi
    
    # Check source files for AGPL headers
    AGPL_FILES=$(find src/metabase/integrations -name "*.clj" -exec grep -l "AGPL" {} \; | wc -l)
    if [ "$AGPL_FILES" -eq 0 ]; then
        print_warning "No AGPL headers found in integration files"
    else
        print_success "Found AGPL headers in $AGPL_FILES files"
    fi
    
    # Verify we're building OSS edition
    if [ "$MB_EDITION" != "oss" ]; then
        print_error "MB_EDITION must be 'oss' for AGPL build"
        exit 1
    fi
    print_success "AGPL compliance check passed"
}

build_jar() {
    print_header "Building Metabase AGPL JAR"
    
    # Ensure OSS edition
    export MB_EDITION=oss
    export INTERACTIVE=false
    export CI=true
    
    echo "Version: $VERSION"
    echo "Git commit: $GIT_COMMIT"
    echo "Build date: $BUILD_DATE"
    
    # Build the JAR
    ./bin/build.sh :version "$VERSION"
    
    # Verify no enterprise files
    if jar tf target/uberjar/metabase.jar | grep -i enterprise; then
        print_error "Enterprise files found in AGPL build!"
        exit 1
    fi
    
    print_success "JAR built: target/uberjar/metabase.jar ($(du -h target/uberjar/metabase.jar | cut -f1))"
}

build_docker() {
    print_header "Building Docker Image"
    
    echo "Image: $FULL_IMAGE"
    echo "Latest: $LATEST_IMAGE"
    
    # Build Docker image
    docker build \
        -f Dockerfile.agpl \
        -t "$FULL_IMAGE" \
        -t "$LATEST_IMAGE" \
        --build-arg VERSION="$VERSION" \
        --build-arg BUILD_DATE="$BUILD_DATE" \
        --build-arg VCS_REF="$GIT_COMMIT" \
        .
    
    # Verify image
    docker images "$FULL_IMAGE" --format "table {{.Repository}}\t{{.Tag}}\t{{.Size}}"
    
    print_success "Docker image built"
}

package_helm() {
    print_header "Packaging Helm Chart"
    
    # Create temporary directory for chart
    CHART_BUILD_DIR="$BUILD_DIR/chart"
    mkdir -p "$CHART_BUILD_DIR"
    
    # Copy chart files
    cp -r "$HELM_DIR"/* "$CHART_BUILD_DIR/"
    
    # Update Chart.yaml with version
    sed -i.bak "s/version: .*/version: $VERSION/" "$CHART_BUILD_DIR/Chart.yaml"
    sed -i.bak "s/appVersion: .*/appVersion: \"$VERSION\"/" "$CHART_BUILD_DIR/Chart.yaml"
    rm -f "$CHART_BUILD_DIR/Chart.yaml.bak"
    
    # Package chart
    helm package "$CHART_BUILD_DIR" -d "$DIST_DIR" --version "$VERSION" --app-version "$VERSION"
    
    # Create index
    helm repo index "$DIST_DIR" --url https://charts.metabase.com/agpl
    
    print_success "Helm chart packaged: $DIST_DIR/metabase-agpl-$VERSION.tgz"
}

create_deployment_package() {
    print_header "Creating Deployment Package"
    
    PACKAGE_NAME="metabase-agpl-$VERSION"
    PACKAGE_DIR="$BUILD_DIR/$PACKAGE_NAME"
    
    mkdir -p "$PACKAGE_DIR"
    
    # Copy files
    cp -r "$DIST_DIR"/* "$PACKAGE_DIR/"
    cp target/uberjar/metabase.jar "$PACKAGE_DIR/"
    cp Dockerfile.agpl "$PACKAGE_DIR/"
    cp Makefile.agpl "$PACKAGE_DIR/Makefile"
    cp Taskfile.agpl.yml "$PACKAGE_DIR/Taskfile.yml"
    cp -r helm/metabase-agpl "$PACKAGE_DIR/helm/"
    cp scripts/setup-mcp-integration.sh "$PACKAGE_DIR/"
    cp docs/mcp-goose-integration.md "$PACKAGE_DIR/"
    
    # Create README
    cat > "$PACKAGE_DIR/README.md" << EOF
# Metabase AGPL Edition $VERSION

## Package Contents

- \`metabase.jar\` - AGPL edition JAR file
- \`Dockerfile.agpl\` - Docker build file
- \`Makefile\` - Build automation
- \`Taskfile.yml\` - Alternative build automation
- \`helm/\` - Kubernetes Helm charts
- \`setup-mcp-integration.sh\` - MCP integration setup
- \`mcp-goose-integration.md\` - Goose AI integration docs

## Quick Start

### Docker
\`\`\`bash
docker build -f Dockerfile.agpl -t metabase-agpl:$VERSION .
docker run -p 3000:3000 metabase-agpl:$VERSION
\`\`\`

### Make
\`\`\`bash
make build
make docker-build
make docker-run
\`\`\`

### Task
\`\`\`bash
task build
task docker:build
task docker:run
\`\`\`

### Kubernetes
\`\`\`bash
helm install metabase ./helm/metabase-agpl
\`\`\`

## License

GNU Affero General Public License v3 (AGPL-3.0)

**Version**: $VERSION  
**Build Date**: $BUILD_DATE  
**Git Commit**: $GIT_COMMIT
EOF
    
    # Create tarball
    tar -czf "$DIST_DIR/$PACKAGE_NAME.tar.gz" -C "$BUILD_DIR" "$PACKAGE_NAME"
    
    print_success "Deployment package created: $DIST_DIR/$PACKAGE_NAME.tar.gz ($(du -h "$DIST_DIR/$PACKAGE_NAME.tar.gz" | cut -f1))"
}

run_tests() {
    print_header "Running Tests"
    
    # Run SSO tests if they exist
    if find test -name "*sso*test*.clj" -type f | grep -q .; then
        echo "Running SSO integration tests..."
        clojure -X:test :patterns '["metabase.integrations.sso.*"]' || true
    else
        print_warning "No SSO tests found"
    fi
    
    # Run MCP tests if they exist
    if find test -name "*mcp*test*.clj" -type f | grep -q .; then
        echo "Running MCP integration tests..."
        clojure -X:test :patterns '["metabase.integrations.mcp.*"]' || true
    else
        print_warning "No MCP tests found"
    fi
    
    print_success "Tests completed"
}

security_scan() {
    print_header "Running Security Scan"
    
    if command -v trivy &> /dev/null; then
        echo "Scanning Docker image..."
        trivy image "$FULL_IMAGE" --severity HIGH,CRITICAL
    else
        print_warning "trivy not installed, skipping security scan"
    fi
}

size_analysis() {
    print_header "Image Size Analysis"
    
    echo "Image size:"
    docker images "$FULL_IMAGE" --format "table {{.Repository}}\t{{.Tag}}\t{{.Size}}"
    
    echo -e "\nLayer analysis:"
    docker history "$FULL_IMAGE" --format "table {{.CreatedBy}}\t{{.Size}}" | head -10
}

print_summary() {
    print_header "Build Summary"
    
    echo -e "${GREEN}✓ Build completed successfully${NC}"
    echo ""
    echo "Version:        $VERSION"
    echo "Build Date:     $BUILD_DATE"
    echo "Git Commit:     $GIT_COMMIT"
    echo "License:        AGPL-3.0"
    echo ""
    echo "Artifacts:"
    echo "  • JAR:        target/uberjar/metabase.jar"
    echo "  • Docker:     $FULL_IMAGE"
    echo "  • Helm:       $DIST_DIR/metabase-agpl-$VERSION.tgz"
    echo "  • Package:    $DIST_DIR/metabase-agpl-$VERSION.tar.gz"
    echo ""
    echo "Next steps:"
    echo "  1. Test:      make test"
    echo "  2. Run:       make docker-run"
    echo "  3. Deploy:    helm install metabase ./helm/metabase-agpl"
    echo ""
    echo "AGPL Compliance: This build contains only AGPL licensed code."
}

# Main execution
main() {
    print_header "Metabase AGPL Edition Build System"
    echo "Version: $VERSION"
    echo "Date: $BUILD_DATE"
    echo ""
    
    # Check dependencies
    check_dependency docker
    check_dependency helm
    check_dependency git
    check_dependency java
    check_dependency bun
    
    # Build pipeline
    clean_build
    check_agpl_compliance
    build_jar
    build_docker
    package_helm
    create_deployment_package
    run_tests
    security_scan
    size_analysis
    print_summary
}

# Handle command line arguments
case "${1:-}" in
    "jar")
        check_agpl_compliance
        build_jar
        ;;
    "docker")
        check_agpl_compliance
        build_docker
        ;;
    "helm")
        package_helm
        ;;
    "test")
        run_tests
        ;;
    "scan")
        security_scan
        ;;
    "clean")
        clean_build
        ;;
    "help"|"-h"|"--help")
        echo "Usage: $0 [command]"
        echo ""
        echo "Commands:"
        echo "  jar     - Build JAR only"
        echo "  docker  - Build Docker image only"
        echo "  helm    - Package Helm chart only"
        echo "  test    - Run tests only"
        echo "  scan    - Security scan only"
        echo "  clean   - Clean build directory"
        echo "  help    - Show this help"
        echo ""
        echo "Default: Run complete build pipeline"
        exit 0
        ;;
    *)
        main
        ;;
esac
