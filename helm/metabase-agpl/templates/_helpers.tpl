{{/*
Expand the name of the chart.
*/}}
{{- define "metabase-agpl.name" -}}
{{- default .Chart.Name .Values.nameOverride | trunc 63 | trimSuffix "-" }}
{{- end }}

{{/*
Create a default fully qualified app name.
We truncate at 63 chars because some Kubernetes name fields are limited to this (by the DNS naming spec).
If release name contains chart name it will be used as a full name.
*/}}
{{- define "metabase-agpl.fullname" -}}
{{- if .Values.fullnameOverride }}
{{- .Values.fullnameOverride | trunc 63 | trimSuffix "-" }}
{{- else }}
{{- $name := default .Chart.Name .Values.nameOverride }}
{{- if contains $name .Release.Name }}
{{- .Release.Name | trunc 63 | trimSuffix "-" }}
{{- else }}
{{- printf "%s-%s" .Release.Name $name | trunc 63 | trimSuffix "-" }}
{{- end }}
{{- end }}
{{- end }}

{{/*
Create chart name and version as used by the chart label.
*/}}
{{- define "metabase-agpl.chart" -}}
{{- printf "%s-%s" .Chart.Name .Chart.Version | replace "+" "_" | trunc 63 | trimSuffix "-" }}
{{- end }}

{{/*
Common labels
*/}}
{{- define "metabase-agpl.labels" -}}
helm.sh/chart: {{ include "metabase-agpl.chart" . }}
{{ include "metabase-agpl.selectorLabels" . }}
{{- if .Chart.AppVersion }}
app.kubernetes.io/version: {{ .Chart.AppVersion | quote }}
{{- end }}
app.kubernetes.io/managed-by: {{ .Release.Service }}
license: AGPL-3.0
edition: oss
{{- end }}

{{/*
Selector labels
*/}}
{{- define "metabase-agpl.selectorLabels" -}}
app.kubernetes.io/name: {{ include "metabase-agpl.name" . }}
app.kubernetes.io/instance: {{ .Release.Name }}
{{- end }}

{{/*
Create the name of the service account to use
*/}}
{{- define "metabase-agpl.serviceAccountName" -}}
{{- if .Values.serviceAccount.create }}
{{- default (include "metabase-agpl.fullname" .) .Values.serviceAccount.name }}
{{- else }}
{{- default "default" .Values.serviceAccount.name }}
{{- end }}
{{- end }}

{{/*
Create PostgreSQL connection string
*/}}
{{- define "metabase-agpl.postgresConnection" -}}
{{- if eq .Values.database.type "postgres" }}
postgres://{{ .Values.database.postgres.username }}:{{ .Values.database.postgres.password }}@{{ .Values.database.postgres.host | default (printf "%s-postgresql" (include "metabase-agpl.fullname" .)) }}:{{ .Values.database.postgres.port }}/{{ .Values.database.postgres.dbname }}
{{- end }}
{{- end }}

{{/*
Create Redis connection string
*/}}
{{- define "metabase-agpl.redisConnection" -}}
{{- if .Values.redis.enabled }}
redis://{{ if .Values.redis.password }}{{ .Values.redis.password }}@{{ end }}{{ .Values.redis.host | default (printf "%s-redis-master" (include "metabase-agpl.fullname" .)) }}:{{ .Values.redis.port }}/{{ .Values.redis.database }}
{{- end }}
{{- end }}

{{/*
AGPL license notice
*/}}
{{- define "metabase-agpl.licenseNotice" -}}
# Metabase AGPL Edition
# License: GNU Affero General Public License v3
# This deployment contains only AGPL licensed code.
# No enterprise features are included.
{{- end }}
