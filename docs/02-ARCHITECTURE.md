# System Design Document: LedgerFlow

| Field | Value |
| :--- | :--- |
| **Document ID** | `RFC-001` |
| **Status** | `LOCKED` |
| **Linked PRD** | `PRD-001` (v1.0) |
| **Runtime** | Java 21, Spring Boot 4.2, Spring Security (JWT), Spring Data JPA, Flyway |
| **Database** | PostgreSQL 14 hosted on OCI Ubuntu VM (accessed via SSH tunnel locally) |
| **Object Storage** | `ReceiptStoragePort` (`LocalDiskReceiptStorage` locally; OCI S3-compatible adapter for prod) |

## 1. Architecture Style & Package Structure

Modular Monolith organized by domain package:

| Package | Responsibility | Key Components |
| :--- | :--- | :--- |
| `auth` | Identity, registration, login, stateless JWT | `AuthController`, `JwtService`, `SecurityConfig` |
| `workspace` | Multi-tenant workspaces, roles, policies | `WorkspaceService`, `WorkspaceAccessGuard` |
| `expense` | Expense CRUD, receipt validation, state machine | `ExpenseService`, `ExpenseStateMachine`, `ReceiptService` |
| `ledger` | Append-only financial booking, reversals, reports | `LedgerService`, `LedgerRepository`, `SpendReportService` |
| `idempotency` | Mutation deduplication | `IdempotencyService`, `IdempotencyKeyRepository` |
| `storage` | Pluggable file persistence port/adapter | `ReceiptStoragePort`, `LocalDiskReceiptStorage` |
| `common` | RFC 7807 exception handling, MDC tracing | `GlobalExceptionHandler`, `RequestCorrelationFilter` |

## 2. Expense State Machine

Any expense edited during `CHANGES_REQUESTED` must re-enter at `PENDING_MANAGER`, even if `FINANCE` requested the change, to prevent post-manager tampering.

| From State | Action | Required Role | Guard Conditions | To State | Side Effect |
| :--- | :--- | :--- | :--- | :--- | :--- |
| `NONE` | Create | `SUBMITTER`+ | Active member; `amount > 0` | `DRAFT` | Creates expense (`revision = 1`) |
| `DRAFT` | Submit | Owner | Receipt attached if `amount >= threshold` | `PENDING_MANAGER` | Locks fields & receipts; audit event |
| `PENDING_MANAGER` | Approve | `MANAGER` | Actor != submitter | `PENDING_FINANCE` | Writes audit event |
| `PENDING_MANAGER` | Request Changes | `MANAGER` | Actor != submitter; mandatory comment | `CHANGES_REQUESTED` | Unlocks fields; increments `revision` |
| `PENDING_MANAGER` | Reject | `MANAGER` | Actor != submitter; mandatory reason | `REJECTED` | Terminal state; audit event |
| `PENDING_FINANCE` | Approve | `FINANCE` | Actor != submitter | `APPROVED` | Atomically inserts `EXPENSE_APPROVAL` ledger row |
| `PENDING_FINANCE` | Request Changes | `FINANCE` | Actor != submitter; mandatory comment | `CHANGES_REQUESTED` | Unlocks fields; increments `revision` |
| `PENDING_FINANCE` | Reject | `FINANCE` | Actor != submitter; mandatory reason | `REJECTED` | Terminal state; audit event |
| `CHANGES_REQUESTED` | Resubmit | Owner | Policy & receipt checks pass | `PENDING_MANAGER` | Re-locks fields; audit event |

Only `DRAFT` expenses may be hard-deleted.

## 3. Core Engineering Invariants
1. **Tenant Isolation:** Every workspace URL is prefixed with `/api/v1/workspaces/{workspaceId}/...` and guarded by `WorkspaceAccessGuard`. All repository queries filter by `workspace_id`.
2. **Concurrency Control:** JPA `@Version` optimistic locking on `expenses` prevents concurrent double-approvals (`409 Conflict`).
3. **Monetary Precision:** `BigDecimal` backed by `NUMERIC(19,4)`, validated with `@DecimalMin("0.01")` and `@Digits(integer = 15, fraction = 2)`, serialized as decimal strings in JSON.
4. **Receipt Validation:** Max 5 MB, magic-byte inspection (PDF/JPEG/PNG), SHA-256 checksum, opaque UUID storage keys.
5. **Immutable Ledger:** Zero update/delete repository methods plus PostgreSQL `BEFORE UPDATE OR DELETE` trigger (`trg_ledger_immutable`).
6. **Idempotency:** Stored per `(workspace_id, idempotency_key)` with SHA-256 `request_hash` inside the same database transaction.

## 4. Database Schema (`V1__init_schema.sql`)

```sql
CREATE TABLE users (
    id            UUID PRIMARY KEY,
    email         VARCHAR(255) NOT NULL UNIQUE,
    password_hash VARCHAR(255) NOT NULL,
    full_name     VARCHAR(150) NOT NULL,
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);

CREATE TABLE workspaces (
    id                         UUID PRIMARY KEY,
    name                       VARCHAR(150)   NOT NULL,
    currency_code              CHAR(3)        NOT NULL DEFAULT 'INR',
    receipt_required_threshold NUMERIC(19, 4) NOT NULL DEFAULT 500.0000 CHECK (receipt_required_threshold >= 0),
    created_at                 TIMESTAMPTZ    NOT NULL DEFAULT NOW()
);

CREATE TABLE workspace_members (
    workspace_id UUID        NOT NULL REFERENCES workspaces(id),
    user_id      UUID        NOT NULL REFERENCES users(id),
    role         VARCHAR(20) NOT NULL CHECK (role IN ('ADMIN', 'SUBMITTER', 'MANAGER', 'FINANCE')),
    joined_at    TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    PRIMARY KEY (workspace_id, user_id)
);

CREATE TABLE expenses (
    id            UUID PRIMARY KEY,
    workspace_id  UUID           NOT NULL REFERENCES workspaces(id),
    submitter_id  UUID           NOT NULL REFERENCES users(id),
    title         VARCHAR(200)   NOT NULL,
    merchant      VARCHAR(150)   NOT NULL,
    category      VARCHAR(50)    NOT NULL,
    amount        NUMERIC(19, 4) NOT NULL CHECK (amount > 0),
    currency_code CHAR(3)        NOT NULL,
    expense_date  DATE           NOT NULL,
    description   TEXT,
    status        VARCHAR(30)    NOT NULL CHECK (status IN (
                      'DRAFT', 'PENDING_MANAGER', 'PENDING_FINANCE',
                      'CHANGES_REQUESTED', 'APPROVED', 'REJECTED'
                  )),
    revision      INT            NOT NULL DEFAULT 1,
    version       BIGINT         NOT NULL DEFAULT 0,
    created_at    TIMESTAMPTZ    NOT NULL DEFAULT NOW(),
    updated_at    TIMESTAMPTZ    NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_expenses_workspace_status ON expenses (workspace_id, status);
CREATE INDEX idx_expenses_workspace_submitter ON expenses (workspace_id, submitter_id);

CREATE TABLE expense_receipts (
    id              UUID PRIMARY KEY,
    workspace_id    UUID         NOT NULL REFERENCES workspaces(id),
    expense_id      UUID         NOT NULL REFERENCES expenses(id) ON DELETE CASCADE,
    original_name   VARCHAR(255) NOT NULL,
    content_type    VARCHAR(100) NOT NULL,
    size_bytes      BIGINT       NOT NULL CHECK (size_bytes > 0 AND size_bytes <= 5242880),
    storage_key     VARCHAR(500) NOT NULL UNIQUE,
    sha256_checksum CHAR(64)     NOT NULL,
    uploaded_by     UUID         NOT NULL REFERENCES users(id),
    uploaded_at     TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_receipts_expense ON expense_receipts (workspace_id, expense_id);

CREATE TABLE expense_audit_events (
    id           UUID PRIMARY KEY,
    workspace_id UUID        NOT NULL REFERENCES workspaces(id),
    expense_id   UUID        NOT NULL REFERENCES expenses(id),
    actor_id     UUID        NOT NULL REFERENCES users(id),
    actor_role   VARCHAR(20) NOT NULL,
    action       VARCHAR(30) NOT NULL,
    from_status  VARCHAR(30),
    to_status    VARCHAR(30) NOT NULL,
    comment      TEXT,
    revision     INT         NOT NULL,
    created_at   TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_audit_expense ON expense_audit_events (workspace_id, expense_id, created_at);

CREATE TABLE ledger_entries (
    id                UUID PRIMARY KEY,
    workspace_id      UUID           NOT NULL REFERENCES workspaces(id),
    expense_id        UUID           NOT NULL REFERENCES expenses(id),
    entry_type        VARCHAR(25)    NOT NULL CHECK (entry_type IN ('EXPENSE_APPROVAL', 'REVERSAL')),
    amount            NUMERIC(19, 4) NOT NULL CHECK (amount <> 0),
    currency_code     CHAR(3)        NOT NULL,
    actor_id          UUID           NOT NULL REFERENCES users(id),
    reversed_entry_id UUID           REFERENCES ledger_entries(id),
    reason            TEXT,
    created_at        TIMESTAMPTZ    NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_reversal_link CHECK (
        (entry_type = 'EXPENSE_APPROVAL' AND amount > 0 AND reversed_entry_id IS NULL) OR
        (entry_type = 'REVERSAL' AND amount < 0 AND reversed_entry_id IS NOT NULL AND reason IS NOT NULL)
    )
);

CREATE UNIQUE INDEX uq_ledger_primary_approval
    ON ledger_entries (expense_id) WHERE entry_type = 'EXPENSE_APPROVAL';

CREATE UNIQUE INDEX uq_ledger_single_reversal
    ON ledger_entries (reversed_entry_id) WHERE entry_type = 'REVERSAL';

CREATE INDEX idx_ledger_workspace_created ON ledger_entries (workspace_id, created_at);

CREATE OR REPLACE FUNCTION prevent_ledger_mutation()
RETURNS TRIGGER AS $$
BEGIN
    RAISE EXCEPTION 'ledger_entries is append-only: % operations are forbidden', TG_OP;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_ledger_immutable
    BEFORE UPDATE OR DELETE ON ledger_entries
    FOR EACH ROW EXECUTE FUNCTION prevent_ledger_mutation();

CREATE TABLE idempotency_keys (
    workspace_id    UUID         NOT NULL REFERENCES workspaces(id),
    idempotency_key VARCHAR(128) NOT NULL,
    request_hash    CHAR(64)     NOT NULL,
    response_status INT          NOT NULL,
    response_body   JSONB        NOT NULL,
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    expires_at      TIMESTAMPTZ  NOT NULL,
    PRIMARY KEY (workspace_id, idempotency_key)
);
```

## 5. REST API Contract Summary

All workspace endpoints sit under `/api/v1/workspaces/{workspaceId}` and return RFC 7807 `ProblemDetail` JSON on errors.

| Group | Method & Path | Role | Idempotency Header | Purpose |
| :--- | :--- | :--- | :--- | :--- |
| **Auth** | `POST /api/v1/auth/register`, `/login` | Public | No | Register user & obtain JWT |
| **Workspaces** | `POST /api/v1/workspaces` | Authenticated | No | Create workspace (caller becomes `ADMIN`) |
| **Workspaces** | `POST .../members`, `PATCH .../members/{userId}` | `ADMIN` | No | Add member / update role |
| **Workspaces** | `PATCH .../policy` | `ADMIN` | No | Update `receipt_required_threshold` |
| **Expenses** | `POST .../expenses` | `SUBMITTER`+ | Optional | Create `DRAFT` expense |
| **Expenses** | `PUT .../expenses/{id}` | Owner | No | Edit `DRAFT` or `CHANGES_REQUESTED` expense |
| **Expenses** | `DELETE .../expenses/{id}` | Owner | No | Delete `DRAFT` expense |
| **Expenses** | `GET .../expenses` | Member | No | List/filter expenses (scoped by role) |
| **Receipts** | `POST .../expenses/{id}/receipts` | Owner | No | Upload receipt (max 3, validated magic bytes) |
| **Receipts** | `GET .../expenses/{id}/receipts/{receiptId}` | Member | No | Authenticated file download |
| **Workflow** | `POST .../expenses/{id}/submit` | Owner | **Required** | `DRAFT` or `CHANGES_REQUESTED` -> `PENDING_MANAGER` |
| **Workflow** | `POST .../expenses/{id}/approve` | `MANAGER` / `FINANCE` | **Required** | Advance to `PENDING_FINANCE` or `APPROVED` (+ ledger) |
| **Workflow** | `POST .../expenses/{id}/request-changes` | `MANAGER` / `FINANCE` | **Required** | Bounce back to `CHANGES_REQUESTED` with comment |
| **Workflow** | `POST .../expenses/{id}/reject` | `MANAGER` / `FINANCE` | **Required** | Terminal transition to `REJECTED` with reason |
| **Ledger** | `GET .../ledger` | `FINANCE` / `ADMIN` | No | Paginated immutable ledger entries |
| **Ledger** | `POST .../ledger/{entryId}/reverse` | `FINANCE` | **Required** | Post compensating negative reversal entry |
| **Reports** | `GET .../reports/spend` | `MANAGER` / `FINANCE` | No | Aggregated spend by category/status/submitter |
