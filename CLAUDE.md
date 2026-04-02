# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

# Metabase Development Guide

Metabase is an open-source BI tool with a Clojure backend and a React/TypeScript frontend, assembled into a single JAR.

## Architecture Overview

### Backend (Clojure)
- Source: `src/metabase/` — organized by feature domain (e.g., `api/`, `query_processor/`, `driver/`, `models/`, `permissions/`)
- Enterprise source: `enterprise/backend/src/metabase_enterprise/` — enterprise-only features using Clojure's multimethod/protocol extension pattern
- Database drivers: `modules/drivers/` — each driver is a separate project (e.g., `postgres`, `mysql`, `mongo`, `sap-hana`)
- Tests: `test/` (OSS) and `enterprise/backend/test/` (EE)
- Entry point: `clojure -M:run` starts the Jetty server on port 3000

### Frontend (TypeScript/React)
- Source: `frontend/src/metabase/` — main application; `frontend/src/metabase-lib/` — query building; `frontend/src/metabase-types/` — shared types; `metabase/ui/` — design system (Mantine v8)
- Enterprise frontend: `enterprise/frontend/src/` — enterprise components using the plugin system
- Build: Rspack (primary), with shadow-cljs for ClojureScript
- State management: Redux Toolkit

### Key Design Patterns
- **Enterprise features** MUST use the plugin system — never expose EE code in the OSS build
- **Driver multimethods**: Drivers implement Clojure multimethods dispatched on driver keyword (e.g., `:postgres`)
- **Application DB**: Defaults to H2 in dev; use Postgres for realistic dev (configure via `mb.db.*` JVM props or env vars)

## Development Commands

### Full Stack Dev Server
```sh
bun run dev          # OSS: backend + frontend with hot reload
bun run dev-ee       # Enterprise edition
```

### Frontend Only
```sh
bun install                # Install JS dependencies
bun run build-hot          # Frontend with hot reload (connects to running backend)
bun run build              # Production frontend build
```

### Backend Only
```sh
clojure -M:run             # Start backend server (port 3000)
clojure -M:run:ee          # Start EE backend
```

### Building Drivers
```sh
./bin/build-driver.sh mongo     # Build a single driver
./bin/build-drivers.sh          # Build all drivers
```

## Testing

### Backend Tests (Clojure)
```sh
# Run all OSS tests
clojure -X:dev:test

# Run all OSS + EE tests
clojure -X:dev:ee:ee-dev:test

# Run a specific namespace
clojure -X:dev:test :only metabase.session.api-test

# Run a specific test
clojure -X:dev:test :only metabase.session.api-test/my-test

# Run tests in a directory
clojure -X:dev:test :only '"test/metabase/util"'

# Run against specific drivers (default: h2)
DRIVERS=h2,postgres,mysql clojure -X:dev:drivers:drivers-dev:test
```

### Frontend Tests
```sh
bun run test-unit            # Run all Jest unit tests
bun run test-unit-watch      # Watch mode
bun run test                 # All frontend tests (Jest + Cypress)
```

### Type Checking & Linting
```sh
bun run type-check-pure      # TypeScript type check (project-wide)
bun run lint-eslint-pure     # ESLint (project-wide)
clojure -X:dev:ee:ee-dev:drivers:drivers-dev:eastwood  # Clojure linting
```

## Skills

For detailed guidance on writing and reviewing code and documentation, see the skills in [.claude/skills/](.claude/skills/):

### Clojure
- **[clojure-write](.claude/skills/clojure-write/SKILL.md)** - Clojure/ClojureScript development with REPL-driven workflow and coding conventions
- **[clojure-review](.claude/skills/clojure-review/SKILL.md)** - Clojure/ClojureScript code review guidelines and style enforcement

### TypeScript
- **[typescript-write](.claude/skills/typescript-write/SKILL.md)** - TypeScript/JavaScript development and best practices
- **[typescript-review](.claude/skills/typescript-review/SKILL.md)** - TypeScript/JavaScript code review guidelines

### Documentation
- **[docs-write](.claude/skills/docs-write/SKILL.md)** - Documentation writing with Metabase style guide
- **[docs-review](.claude/skills/docs-review/SKILL.md)** - Documentation review checklist

### Frontend
- **[analytics-events](.claude/skills/analytics-events/SKILL.md)** - Add product analytics events to track user interactions

**Important**: When working with frontend code, read [frontend/CLAUDE.md](frontend/CLAUDE.md) for component preferences, styling rules, TypeScript migration policy, testing requirements, and available scripts.

## Tool Preferences

If `clojure-mcp` tools are available, prefer them over shell-based alternatives for Clojure development.
