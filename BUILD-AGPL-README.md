# Metabase AGPL Edition - Build Infrastructure

Complete build system for the **AGPL (OSS) edition** of Metabase with SSO and MCP integration. This system only builds the AGPL licensed version without any enterprise features.

## 📦 What's Included

### 1. **Docker Build**
- `Dockerfile.agpl` - Multi-stage Docker build for AGPL edition
- Optimized for production with security best practices
- Excludes all enterprise modules
- Health checks and monitoring ready

### 2. **Build Automation**
- `Makefile.agpl` - Traditional Make-based build system
- `Taskfile.agpl.yml` - Modern Task-based alternative
- `build-agpl.sh` - Complete build pipeline script

### 3. **Kubernetes Deployment**
- `helm/metabase-agpl/` - Production-ready Helm charts
- Supports PostgreSQL, Redis, persistence, ingress
- AGPL compliance enforcement
- Monitoring and security configurations

### 4. **Development Tools**
- `scripts/setup-mcp-integration.sh` - MCP/Goose integration setup
- `docs/mcp-goose-integration.md` - Integration documentation
- Test and lint automation

## 🚀 Quick Start

### Option 1: Using Make (Traditional)
```bash
# Build everything
make -f Makefile.agpl build

# Build and run Docker
make -f Makefile.agpl docker-run

# Run tests
make -f Makefile.agpl test
```

### Option 2: Using Task (Modern)
```bash
# Install task: https://taskfile.dev/installation/
# Rename Taskfile.agpl.yml to Taskfile.yml or use -t flag

# Build everything
task build

# Build and run Docker
task docker:run

# Run tests
task test
```

### Option 3: Using Build Script
```bash
# Complete build pipeline
./build-agpl.sh

# Build specific components
./build-agpl.sh jar      # Build JAR only
./build-agpl.sh docker   # Build Docker only
./build-agpl.sh helm     # Package Helm chart
./build-agpl.sh test     # Run tests
```

## 🐳 Docker Build

### Build Image
```bash
# Using Dockerfile.agpl
docker build -f Dockerfile.agpl -t metabase-agpl:latest .

# Using make
make -f Makefile.agpl docker-build

# Using task
task docker:build
```

### Run Container
```bash
# Simple run
docker run -p 3000:3000 metabase-agpl:latest

# With persistent storage
docker run -p 3000:3000 \
  -v metabase-data:/metabase.db \
  -e MB_DB_TYPE=h2 \
  metabase-agpl:latest
```

## ☸️ Kubernetes Deployment

### Install Helm Chart
```bash
# Install from local chart
helm install metabase ./helm/metabase-agpl

# With custom values
helm install metabase ./helm/metabase-agpl \
  --set database.type=postgres \
  --set database.postgres.host=postgresql \
  --set ingress.enabled=true \
  --set ingress.hosts[0].host=metabase.example.com
```

### Production Configuration
Create `values/production.yaml`:
```yaml
# Production values
replicaCount: 2
database:
  type: postgres
  postgres:
    host: postgresql.production.svc.cluster.local
    dbname: metabase
    username: metabase
    password: "{{ .Values.dbPassword }}"
    ssl: true
    sslMode: require

redis:
  enabled: true
  host: redis.production.svc.cluster.local

ingress:
  enabled: true
  className: nginx
  hosts:
    - host: metabase.example.com
  tls:
    - secretName: metabase-tls
      hosts:
        - metabase.example.com

resources:
  requests:
    memory: "1Gi"
    cpu: "500m"
  limits:
    memory: "2Gi"
    cpu: "2000m"
```

## 🔧 Development

### Local Development
```bash
# Start development server
make -f Makefile.agpl dev
# or
task dev

# Access at http://localhost:3000
```

### Testing
```bash
# Run all tests
make -f Makefile.agpl test

# Run specific test suites
clojure -X:test :patterns '["metabase.integrations.sso.*"]'
clojure -X:test :patterns '["metabase.integrations.mcp.*"]'
```

### Linting
```bash
# Run code linting
make -f Makefile.agpl lint
# or
task lint
```

## 📊 Build Pipeline

The complete build pipeline includes:

1. **AGPL Compliance Check** - Ensures no enterprise code
2. **JAR Build** - Compiles Metabase AGPL edition
3. **Docker Build** - Creates optimized container image
4. **Helm Packaging** - Packages Kubernetes deployment
5. **Testing** - Runs integration tests
6. **Security Scan** - Vulnerability scanning with Trivy
7. **Size Analysis** - Optimizes container size

Run complete pipeline:
```bash
./build-agpl.sh
```

## 🔒 AGPL Compliance

This build system enforces AGPL compliance:

1. **Edition Enforcement**: `MB_EDITION=oss` environment variable
2. **Enterprise Exclusion**: Removes enterprise directories during build
3. **License Headers**: All source files include AGPL headers
4. **Compliance Checks**: Build fails if enterprise code is detected
5. **Documentation**: Clear license information in all artifacts

### Compliance Verification
```bash
# Check for enterprise files in build
jar tf target/uberjar/metabase.jar | grep -i enterprise

# Verify Docker image
docker run --rm metabase-agpl:latest printenv MB_EDITION
# Should output: oss
```

## 🗂️ Project Structure

```
.
├── Dockerfile.agpl              # AGPL Docker build
├── Makefile.agpl                # Make build system
├── Taskfile.agpl.yml            # Task build system
├── build-agpl.sh                # Complete build script
├── helm/metabase-agpl/          # Kubernetes Helm charts
│   ├── Chart.yaml              # Chart metadata
│   ├── values.yaml             # Default values
│   ├── templates/              # Kubernetes manifests
│   └── README.md               # Chart documentation
├── scripts/
│   └── setup-mcp-integration.sh # MCP integration setup
└── docs/
    └── mcp-goose-integration.md # Integration documentation
```

## 📈 Monitoring & Observability

### Built-in Metrics
Metabase AGPL exposes metrics at `/api/metrics`:
- Request rates and latency
- Database connection pool stats
- JVM metrics (memory, GC, threads)
- Cache hit rates

### Prometheus Integration
```yaml
# Enable Prometheus monitoring
podMonitor:
  enabled: true
  interval: 30s
  scrapeTimeout: 10s
```

### Grafana Dashboard
Import dashboard ID `15357` for Metabase monitoring.

## 🔐 Security

### Container Security
- Non-root user execution
- Read-only root filesystem (where possible)
- Dropped capabilities
- Seccomp profiles
- Regular security scanning

### Network Security
- Network policies (optional)
- TLS termination at ingress
- Database SSL connections
- Redis authentication

### Secret Management
- Kubernetes Secrets for credentials
- Environment variable injection
- Optional external secret managers

## 🚢 Deployment Strategies

### Blue-Green Deployment
```bash
# Install new version
helm upgrade metabase ./helm/metabase-agpl \
  --set image.tag=new-version \
  --set replicaCount=0

# Scale up new version
kubectl scale deployment/metabase --replicas=2

# Scale down old version
kubectl scale deployment/metabase-old --replicas=0
```

### Canary Deployment
```yaml
# values/canary.yaml
replicaCount: 3
strategy:
  type: RollingUpdate
  rollingUpdate:
    maxSurge: 1
    maxUnavailable: 0
```

## 🛠️ Troubleshooting

### Common Issues

1. **Build fails with enterprise code detected**
   ```bash
   # Remove enterprise directories
   rm -rf enterprise/
   # Rebuild
   ./build-agpl.sh clean
   ./build-agpl.sh
   ```

2. **Docker build out of memory**
   ```bash
   # Increase Docker memory
   # Docker Desktop: Preferences → Resources → Memory
   # Then rebuild
   make -f Makefile.agpl clean docker-build
   ```

3. **Helm deployment failing**
   ```bash
   # Check logs
   kubectl logs deployment/metabase-metabase-agpl
   
   # Describe pod
   kubectl describe pod -l app.kubernetes.io/name=metabase-agpl
   
   # Check events
   kubectl get events --sort-by='.lastTimestamp'
   ```

### Logs
```bash
# Application logs
kubectl logs deployment/metabase-metabase-agpl -f

# Database logs (if using PostgreSQL chart)
kubectl logs deployment/metabase-postgresql -f

# Ingress controller logs
kubectl logs deployment/nginx-ingress-controller -n ingress-nginx
```

## 📄 License

All code in this build infrastructure is licensed under the **GNU Affero General Public License v3 (AGPL-3.0)**.

**Important AGPL Requirements:**
- If you modify this software and run it on a network server, you must make the modified source code available to users
- Derivative works must be licensed under AGPL
- Copyright notices must be preserved

For the full license text, see [LICENSE-AGPL.txt](../LICENSE-AGPL.txt).

## 🤝 Contributing

Contributions must:
1. Be licensed under AGPL v3
2. Exclude enterprise features
3. Include appropriate license headers
4. Pass AGPL compliance checks
5. Include tests for new functionality

## 📞 Support

- **Documentation**: This README and inline documentation
- **Issues**: GitHub issues for bugs and feature requests
- **Community**: Metabase community forums
- **License Questions**: Consult the AGPL license text and legal counsel
