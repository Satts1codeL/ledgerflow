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
