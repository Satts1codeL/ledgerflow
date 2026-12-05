# LedgerFlow

[![LedgerFlow CI](https://github.com/Satts1codeL/ledgerflow/actions/workflows/ci.yml/badge.svg)](https://github.com/Satts1codeL/ledgerflow/actions/workflows/ci.yml)

A multi-tenant expense management and immutable financial ledger backend built with **Java 21**, **Spring Boot 4.2**, and **PostgreSQL 14**.

LedgerFlow models the core backend of enterprise spend-management platforms—combining strict tenant isolation, role-based access control (RBAC), auditable approval state machines, and an append-only ledger enforced at the database layer.

---

## Architecture & Engineering Invariants

* **Database-Enforced Ledger Immutability:** `ledger_entries` is append-only, protected by a PostgreSQL `BEFORE UPDATE OR DELETE` trigger—corrections require compensating reversal entries.
* **Exact Monetary Precision:** All financial amounts and policy thresholds use `BigDecimal` mapped to `NUMERIC(19,4)` (serialized as fixed 2-decimal strings) and inherit currency strictly from the parent workspace (`CHAR(3)`).
* **Multi-Workspace Tenancy & RBAC:** Users can hold different roles (`ADMIN`, `SUBMITTER`, `MANAGER`, `FINANCE`) across workspaces, gated by a centralized `WorkspaceAccessGuard`.
* **Concurrency Safety:** Pessimistic row locking (`SELECT ... FOR UPDATE`) with post-lock role verification guards membership mutations and the last-admin invariant; JPA `@Version` provides optimistic locking on expenses.
* **RFC 7807 Errors & Request Correlation:** All error responses return `application/problem+json` enriched with `timestamp` and `requestId` (validated `X-Request-Id` header propagated via SLF4J MDC).
* **Schema & Environment Parity:** Flyway manages all migrations under `spring.jpa.hibernate.ddl-auto=validate`, with GitHub Actions CI pinned to PostgreSQL 14 to match the remote OCI host.

### Design Documentation
* **Product Requirements:** [`docs/01-PRD.md`](docs/01-PRD.md)
* **System Architecture (RFC-001):** [`docs/02-ARCHITECTURE.md`](docs/02-ARCHITECTURE.md)
* **Architecture Decision Records:** [`docs/adr/`](docs/adr/)

---

## Tech Stack

| Layer | Technology |
| :--- | :--- |
| Language & Runtime | Java 21+ |
| Framework | Spring Boot 4.2.0 (Web, Data JPA, Validation, Actuator) |
| Security | Spring Security OAuth2 Resource Server (Stateless HS256 JWT via Nimbus, BCrypt) |
| Database & Migrations | PostgreSQL 14, Flyway |
| Build & CI | Maven Wrapper (`./mvnw`), GitHub Actions (integration tests against real PostgreSQL 14) |

---

## Roadmap & Current Progress

### Sprint 1 — Foundation, Auth & Multi-Tenancy (Complete)
- [x] **LF-101:** Project bootstrap, Flyway schema (`V1__init_schema.sql`), immutability trigger, and Postgres 14 CI pipeline
- [x] **LF-102:** RFC 7807 `GlobalExceptionHandler` and `RequestCorrelationFilter` (log-injection guard + MDC cleanup)
- [x] **LF-103:** User registration, BCrypt hashing, anti-enumeration login, and stateless HS256 JWT auth
- [x] **LF-104:** Multi-workspace tenancy, policy thresholds, RBAC membership management, and pessimistic last-admin locking

### Sprint 2 — Core Expense Engine & Immutable Ledger (In Progress)
- [x] **LF-201:** Workspace-scoped Expense CRUD, optimistic locking (`@Version`), private `DRAFT` visibility, and allowlisted pagination/sorting
- [ ] **LF-202:** Receipt uploads with magic-byte validation behind a pluggable `ReceiptStoragePort` (local disk MVP, S3-ready)
- [ ] **LF-203:** Approval state machine (`DRAFT` → `PENDING_MANAGER` → `PENDING_FINANCE` → `APPROVED` / `REJECTED` + `CHANGES_REQUESTED` loop) with anti-self-approval
- [ ] **LF-204:** `Idempotency-Key` deduplication for workflow transitions and reversals
- [ ] **LF-205:** Atomic append-only ledger booking, compensating reversals, and spend summary reporting

---

## Expense Approval Lifecycle

```mermaid
stateDiagram-v2
    [*] --> DRAFT
    DRAFT --> PENDING_MANAGER : Submit
    PENDING_MANAGER --> CHANGES_REQUESTED : Request Changes
    PENDING_MANAGER --> REJECTED : Reject
    PENDING_MANAGER --> PENDING_FINANCE : Manager Approve
    CHANGES_REQUESTED --> PENDING_MANAGER : Resubmit
    PENDING_FINANCE --> CHANGES_REQUESTED : Request Changes
    PENDING_FINANCE --> REJECTED : Reject
    PENDING_FINANCE --> APPROVED : Finance Approve & Book Ledger
    APPROVED --> [*]
    REJECTED --> [*]
```

## Project Structure

```text
ledgerflow/
├── docs/
│   ├── 01-PRD.md              # Product requirements & domain rules
│   ├── 02-ARCHITECTURE.md     # RFC-001 system design & schema contracts
│   └── adr/                   # Architecture Decision Records (001–003)
└── src/main/java/com/ledgerflow/
    ├── auth/                  # Registration, BCrypt, HS256 JWT & SecurityConfig
    ├── common/                # RFC 7807 GlobalExceptionHandler, MDC filter, pagination
    ├── workspace/             # Multi-tenant workspaces, RBAC & WorkspaceAccessGuard
    └── expense/               # Expense CRUD, optimistic locking & visibility rules
```

## Implemented API Surface

### Auth (`/api/v1/auth`)
| Method | Endpoint | Access | Description |
| :--- | :--- | :--- | :--- |
| `POST` | `/api/v1/auth/register` | Public | Register a new user and issue Bearer JWT |
| `POST` | `/api/v1/auth/login` | Public | Authenticate credentials and issue Bearer JWT |
| `GET` | `/api/v1/auth/me` | Authenticated | Fetch current user profile |

### Workspaces & RBAC (`/api/v1/workspaces`)
| Method | Endpoint | Role | Description |
| :--- | :--- | :--- | :--- |
| `POST` | `/api/v1/workspaces` | Authenticated | Create workspace (caller becomes `ADMIN`) |
| `GET` | `/api/v1/workspaces` | Authenticated | List caller's workspaces and assigned roles |
| `GET` | `/api/v1/workspaces/{workspaceId}` | Any Member | Get workspace details and receipt threshold |
| `PATCH` | `/api/v1/workspaces/{workspaceId}/policy` | `ADMIN` | Update workspace name or receipt threshold |
| `GET` | `/api/v1/workspaces/{workspaceId}/members` | Any Member | List workspace members |
| `POST` | `/api/v1/workspaces/{workspaceId}/members` | `ADMIN` | Add registered user with role |
| `PATCH` | `/api/v1/workspaces/{workspaceId}/members/{userId}` | `ADMIN` | Change member role (protects last `ADMIN`) |
| `DELETE` | `/api/v1/workspaces/{workspaceId}/members/{userId}` | `ADMIN` | Remove member (protects last `ADMIN`) |

### Expenses (`/api/v1/workspaces/{workspaceId}/expenses`)
| Method | Endpoint | Access | Description |
| :--- | :--- | :--- | :--- |
| `POST` | `/api/v1/workspaces/{workspaceId}/expenses` | Any Member | Create a `DRAFT` expense inheriting workspace currency |
| `GET` | `/api/v1/workspaces/{workspaceId}/expenses` | Role-Scoped | Paginated list (`status`, `category`, `submitterId`, allowlisted `sort`) |
| `GET` | `/api/v1/workspaces/{workspaceId}/expenses/{expenseId}` | Role-Scoped | Inspect expense (`DRAFT` restricted to owner) |
| `PUT` | `/api/v1/workspaces/{workspaceId}/expenses/{expenseId}` | Owner | Edit expense in `DRAFT` or `CHANGES_REQUESTED` |
| `DELETE` | `/api/v1/workspaces/{workspaceId}/expenses/{expenseId}` | Owner | Delete expense in `DRAFT` status |

---

## Local Development

### Prerequisites
* Java 21+ (JDK)
* PostgreSQL 14 (local instance or SSH-tunneled remote database)

### Setup & Run
1. Copy the environment template and configure local credentials (never commit `application-local.yml`):
   ```bash
   cp .env.example .env
