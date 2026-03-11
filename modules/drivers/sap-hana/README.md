# SAP HANA Driver für Metabase

Dieser Driver ermöglicht die Verbindung von Metabase mit SAP HANA Datenbanken.

## Voraussetzungen

### SAP HANA JDBC Treiber
Der SAP HANA JDBC Treiber (ngdbc.jar) ist erforderlich und muss manuell installiert werden:

1. **Treiber herunterladen:**
   - Von der SAP Software Download Center
   - Oder aus Ihrer SAP HANA Installation

2. **Treiber in lokales Maven Repository installieren:**
   ```bash
   mvn install:install-file \
     -Dfile=ngdbc.jar \
     -DgroupId=com.sap.cloud.db.jdbc \
     -DartifactId=ngdbc \
     -Dversion=2.21.24 \
     -Dpackaging=jar
   ```

3. **Alternative:** Treiber im Projektverzeichnis ablegen und in `deps.edn` mit `:local/root` referenzieren.

## Installation

### Driver bauen
```bash
# Aus dem Metabase Hauptverzeichnis
./bin/build-driver.sh sap-hana
```

### Driver in Metabase einbinden
Der gebaute Driver wird automatisch in das Metabase Build integriert.

## Konfiguration

### Verbindungsparameter
- **Host:** Hostname oder IP-Adresse des SAP HANA Servers
- **Port:** Port (Standard: 30015)
- **Database:** Datenbankname (z.B. SYSTEMDB oder Tenant-Datenbank)
- **User:** Benutzername
- **Password:** Passwort
- **Schema:** Optionales Standardschema
- **SSL/TLS:** Verschlüsselung aktivieren/deaktivieren
- **Zertifikatvalidierung:** Serverzertifikat validieren

### Beispielkonfiguration
```yaml
host: hana.example.com
port: 30015
database: SYSTEMDB
user: METABASE_USER
password: secure_password
schema: METABASE_SCHEMA
encrypt: true
validateCertificate: true
```

## Unterstützte Features

### SQL Features
- ✅ JOINs (INNER, LEFT, RIGHT, FULL)
- ✅ Unterabfragen
- ✅ Aggregatfunktionen
- ✅ Fensterfunktionen
- ✅ Reguläre Ausdrücke
- ✅ Common Table Expressions (CTEs)

### Datentypen
- Numerische Typen: TINYINT, SMALLINT, INTEGER, BIGINT, DECIMAL, REAL, DOUBLE, FLOAT
- Zeichenketten: CHAR, VARCHAR, NVARCHAR, NCHAR, SHORTTEXT, ALPHANUM, CLOB, NCLOB, TEXT
- Datum/Zeit: DATE, TIME, SECONDDATE, TIMESTAMP
- Boolean: BOOLEAN
- Binary: BLOB, BINTEXT

### SAP HANA spezifische Features
- Spatial Data Types
- Graph Engine
- Predictive Analysis Library (PAL)
- Business Function Library (BFL)
- Text Analysis

## Bekannte Einschränkungen

1. **JDBC Treiber Verfügbarkeit:** Der Treiber muss manuell installiert werden
2. **SAP HANA Version:** Getestet mit HANA 2.0 SPSxx
3. **Lizenz:** SAP HANA erfordert entsprechende Lizenzen

## Entwicklung

### Projektstruktur
```
sap-hana/
├── deps.edn                    # Abhängigkeiten
├── resources/
│   └── metabase-plugin.yaml   # Plugin-Konfiguration
├── src/
│   └── metabase/driver/
│       └── sap-hana.clj       # Hauptimplementierung
└── test/
    └── metabase/driver/
        └── sap-hana_test.clj  # Unit Tests
```

### Tests ausführen
```bash
# Aus dem Metabase Hauptverzeichnis
clojure -X:test:drivers :driver :sap-hana
```

### Debugging
- Log-Level erhöhen für JDBC Debugging
- SAP HANA Trace aktivieren bei Verbindungsproblemen

## Troubleshooting

### Verbindungsfehler
1. **"Class not found: com.sap.db.jdbc.Driver"**
   - JDBC Treiber nicht korrekt installiert
   - `deps.edn` Abhängigkeit prüfen

2. **SSL/TLS Verbindungsfehler**
   - Zertifikatvalidierung deaktivieren (nur für Tests!)
   - Korrektes Keystore/Truststore konfigurieren

3. **"Invalid database name"**
   - SYSTEMDB für Systemdatenbank verwenden
   - Tenant-Datenbanknamen prüfen

### Performance Probleme
1. **Langsame Abfragen**
   - SAP HANA Statistics aktualisieren
   - Indizes prüfen
   - Partitionierung verwenden

2. **Speichernutzung**
   - Column Store vs. Row Store berücksichtigen
   - Komprimierung aktivieren

## Beitragen

1. Fork das Repository
2. Feature-Branch erstellen
3. Änderungen implementieren
4. Tests schreiben und ausführen
5. Pull Request erstellen

## Lizenz
Dieser Driver unterliegt der gleichen Lizenz wie Metabase (AGPL v3).
