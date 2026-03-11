# Metabase AGPL Edition Helm Chart

Helm chart for deploying the **AGPL (OSS) edition** of Metabase to Kubernetes. This chart only includes AGPL-licensed features and excludes all enterprise functionality.

## Features

- **AGPL Compliance**: Only OSS edition, no enterprise features
- **Production Ready**: Includes health checks, resource limits, security contexts
- **Database Options**: PostgreSQL (production) or H2 (development)
- **Redis Caching**: Optional Redis for session and query caching
- **Persistence**: PVC for data storage
- **Monitoring**: Ready for Prometheus and Grafana integration
- **Security**: Non-root containers, security contexts, network policies

## Prerequisites

- Kubernetes 1.19+
- Helm 3.2.0+
- PV provisioner support in the underlying infrastructure
- (Optional) PostgreSQL 12+ for production
- (Optional) Redis for caching

## Installation

### Add Helm Repository

```bash
# If publishing to a repository
helm repo add metabase-agpl https://charts.metabase.com/agpl
helm repo update
```

### Install Chart

```bash
# Create namespace
kubectl create namespace metabase

# Install with default values
helm install metabase metabase-agpl/metabase-agpl \
  --namespace metabase \
  --set image.tag=latest

# Install with custom values
helm install metabase metabase-agpl/metabase-agpl \
  --namespace metabase \
  --values values/production.yaml
```

### Local Development

```bash
# Use H2 database (development)
helm install metabase ./helm/metabase-agpl \
  --namespace metabase \
  --set database.type=h2 \
  --set persistence.enabled=false

# Port forward for local access
kubectl port-forward svc/metabase-metabase-agpl 3000:3000 -n metabase
```

## Configuration

### Database Configuration

#### PostgreSQL (Production)
```yaml
database:
  type: postgres
  postgres:
    host: postgresql.metabase.svc.cluster.local
    port: 5432
    dbname: metabase
    username: metabase
    password: "changeme"
    ssl: true
    sslMode: require
```

#### H2 (Development)
```yaml
database:
  type: h2
```

### Redis Caching
```yaml
redis:
  enabled: true
  host: redis.metabase.svc.cluster.local
  port: 6379
  password: "changeme"
  database: 0
```

### Resources
```yaml
resources:
  requests:
    memory: "512Mi"
    cpu: "250m"
  limits:
    memory: "2Gi"
    cpu: "1000m"
```

### Ingress
```yaml
ingress:
  enabled: true
  className: nginx
  hosts:
    - host: metabase.example.com
      paths:
        - path: /
          pathType: Prefix
  tls:
    - secretName: metabase-tls
      hosts:
        - metabase.example.com
```

## AGPL Compliance

This chart ensures AGPL compliance by:

1. **Enforcing OSS Edition**: Sets `MB_EDITION=oss` environment variable
2. **License Annotations**: All resources include AGPL license annotations
3. **Compliance Checks**: Optional init container for AGPL compliance verification
4. **No Enterprise Dependencies**: Excludes enterprise charts and dependencies

### Compliance Verification

```yaml
agplCompliance:
  enabled: true
  checkInterval: "24h"
  reportUrl: ""  # Optional URL for compliance reporting
```

## Values

See [values.yaml](values.yaml) for all configurable options.

## Persistence

The chart uses PersistentVolumeClaim for data storage. For production, configure appropriate storage classes:

```yaml
persistence:
  enabled: true
  data:
    size: 20Gi
    storageClass: "standard"
    accessModes:
      - ReadWriteOnce
```

## Upgrading

```bash
# Check for updates
helm repo update

# Upgrade release
helm upgrade metabase metabase-agpl/metabase-agpl \
  --namespace metabase \
  --reuse-values
```

## Uninstalling

```bash
# Delete the release
helm uninstall metabase --namespace metabase

# Delete PVC (optional)
kubectl delete pvc -l app.kubernetes.io/instance=metabase --namespace metabase
```

## Monitoring

### Prometheus Metrics

Metabase exposes metrics at `/api/metrics`. Configure Prometheus to scrape:

```yaml
podMonitor:
  enabled: true
  interval: 30s
  scrapeTimeout: 10s
```

### Grafana Dashboard

Import the [Metabase dashboard](https://grafana.com/grafana/dashboards/15357) to monitor:

- Request rates and latency
- Database connection pool
- JVM metrics
- Cache hit rates

## Troubleshooting

### Common Issues

1. **Database Connection Issues**
   ```bash
   # Check database pod
   kubectl get pods -n metabase -l app=postgresql
   
   # Check logs
   kubectl logs deployment/metabase-metabase-agpl -n metabase
   ```

2. **PVC Not Bound**
   ```bash
   # Check PVC status
   kubectl get pvc -n metabase
   
   # Check storage class
   kubectl get storageclass
   ```

3. **Health Check Failures**
   ```bash
   # Increase initial delay
   --set probes.liveness.initialDelaySeconds=180
   ```

### Logs

```bash
# View Metabase logs
kubectl logs deployment/metabase-metabase-agpl -n metabase -f

# View database logs
kubectl logs deployment/metabase-postgresql -n metabase -f
```

## License

This Helm chart and the deployed application are licensed under the **GNU Affero General Public License v3 (AGPL-3.0)**.

**Important**: If you modify this software and run it on a server accessible to users over a network, you must make the modified source code available to those users.

For full license text, see [LICENSE-AGPL.txt](../../LICENSE-AGPL.txt).
