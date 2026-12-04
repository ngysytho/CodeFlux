# CodeMesh

A backend-focused collaborative development platform built with Java and PostgreSQL, with a lightweight React demo.

CodeMesh explores how shared editing can remain consistent, authorized and recoverable while developers work in the same workspace. Workspace, membership, file and task management provide the foundation; durable collaboration is the main engineering focus. Asynchronous code execution and AI assistance are planned extensions.

## Project scope

- **Workspace management** — manage workspaces, OWNER/EDITOR/VIEWER membership and read-only archives.
- **File and task management** — organize file/folder metadata, assign work and link tasks to files within a workspace.
- **Collaboration** — a dedicated Java WebFlux gateway with authenticated file rooms, presence and a custom RGA-style sequence CRDT.
- **Durability and recovery** — PostgreSQL-backed updates, operation deduplication, revision replay, checkpoints and named snapshots.
- **Minimal web demo** — authentication, CRUD controls and a Monaco editor with connection and pending-edit diagnostics.

## Architecture

```mermaid
flowchart LR
    UI[React / Monaco demo] -->|REST + JWT| API[Spring MVC backend]
    UI <-->|WebSocket + JWT| GW[Java WebFlux gateway]
    API -->|Private snapshot commands| GW
    API --> DB[(PostgreSQL)]
    GW --> DB
```

The REST backend is a modular monolith organized by feature. It owns authentication and business CRUD. A separate collaboration gateway owns WebSocket sessions and document processing. PostgreSQL is the durable source of truth shared by both applications.

The collaboration model uses stable atom IDs, deterministic ordering and tombstones for plain-text insertion/deletion. A durable ACK represents a committed database transaction. Server revisions track committed batches separately from CRDT logical clocks. This custom protocol is not Yjs compatible.

## Technology

| Layer | Stack |
|---|---|
| REST backend | Java 21, Spring Boot, Spring MVC, Spring Security, Spring Data JPA, Maven |
| Collaboration gateway | Java 21, Spring WebFlux, Reactor Netty, JDBC, HikariCP |
| Persistence | PostgreSQL, Spring Boot Flyway migrations, Hibernate schema validation |
| Authentication | BCrypt, RS256 JWT access tokens, workspace roles |
| Demo frontend | React, TypeScript, Vite, Ant Design, Tailwind CSS, Monaco Editor |
| Testing | JUnit, Reactor Test, Testcontainers PostgreSQL, shared Java/TypeScript fixtures |
| Local environment | Docker Compose, environment variables and local secret files |

## Development status

The repository contains foundation CRUD, supporting persistence APIs, Java collaboration implementation sources and the frontend demo. **Runtime validation and benchmark evidence are pending.** Source availability does not imply that integration or recovery tests have passed.

Frontend real-time editing and snapshot mutations are disabled by default until the corresponding gateway integration is validated. Editing remains read-only before an authorized baseline arrives.

Redis synchronization, Kafka processing, sandbox execution, AI/RAG, embeddings and semantic conflict analysis remain planned. Existing conversation, alert and execution-history persistence does not implement those engines. No production-readiness or measured capacity claim is made.

## Repository layout

```text
backend/                  Spring MVC REST application
collaboration-gateway/    Java WebFlux collaboration application
frontend/                 Lightweight React demo
shared-fixtures/          Shared CRDT compatibility fixtures
db/                       Separate local seed and administrative gateway setup
docs/                     Setup, API reference, integration notes and specifications
docker-compose.yml        Local API/database and optional gateway profile
```

## Getting started

Use Java 21, Node.js 22.12+ and Docker Compose for the local demo. Maven wrappers and the frontend npm lockfile are included.

1. Follow [Local development](docs/local-development.md) for environment, database, JWT key and application setup.
2. Use [Database setup](db/README.md) for incremental SQL and the optional local CRUD seed.
3. Follow the [frontend quick start](frontend/README.md) to open the demo.

Schema versions live in `backend/src/main/resources/db/migration/` and run through the REST backend; local seed data stays separate in `db/seed/`.

The REST API uses `/api/v1`; Swagger UI is available at `/swagger-ui/index.html` when the backend is running. The collaboration endpoint is `/ws/collaboration`.

## Documentation

- [Documentation index](docs/README.md)
- [Flyway migrations and legacy database adoption](docs/flyway.md)
- [REST API and authorization](docs/backend-api.md)
- [Frontend and gateway integration](docs/frontend-integration.md)
- [Developer / AI continuation handoff](docs/ai-handoff.md)
- [Current specifications](docs/specs/README.md)

## Roadmap

Validate the current CRUD and single-gateway collaboration foundation first. Subsequent stages cover Redis-based cross-gateway delivery, Kafka and sandbox execution, reliability/scaling experiments, then AI retrieval and semantic conflict analysis. Performance targets in the specifications are experiments to attempt and report, not demonstrated results.
