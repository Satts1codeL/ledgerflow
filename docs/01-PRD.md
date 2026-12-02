# Product Requirements Document: LedgerFlow (MVP v1.0)

| Field | Value |
| :--- | :--- |
| **Document ID** | `PRD-001` |
| **Status** | `LOCKED` |
| **Product Manager** | PM (Simulated) |
| **Lead Engineer** | Sattik |
| **Target Stack** | Java 21 (Spring Boot 4.2) + PostgreSQL (OCI) + Pluggable Receipt Storage |
| **Target Release** | v1.0 (MVP) |

## 1. Problem Statement & Business Context

Growing teams often track employee reimbursements across spreadsheets, chat threads, and emails. Receipts go missing, out-of-policy claims slip through, finance has no single source of truth at month-end close, and there is no reliable audit trail showing who approved what and when.

**LedgerFlow** provides a multi-workspace expense management backend where organizations isolate their teams, enforce a deterministic multi-stage approval workflow with rework support, attach verifiable receipts, and record every finalized reimbursement commitment into an immutable ledger.

## 2. Multi-Workspace Model & Roles

A single user account can belong to multiple workspaces and hold a different role in each workspace. Every workspace endpoint enforces strict tenant scoping (`workspace_id`).

| Workspace Role | Core Responsibilities | Permissions |
| :--- | :--- | :--- |
| **`ADMIN`** | Workspace configuration & membership | Invite/remove members, assign roles, configure currency and receipt thresholds, view audit logs |
| **`SUBMITTER`** | Employees claiming expenses | Create/edit/delete own `DRAFT` expenses, edit `CHANGES_REQUESTED` expenses, upload receipts, submit/resubmit |
| **`MANAGER`** | Team/department approvers | All `SUBMITTER` permissions, review `PENDING_MANAGER` queue, approve, request changes, or reject |
| **`FINANCE`** | Accounting & payout gatekeepers | Review `PENDING_FINANCE` queue, execute final approval (posting to immutable ledger), request changes, reject, post compensating reversals, query reports |

## 3. Scope Cutline: MVP (v1.0) vs. V2+

### In Scope (MVP v1.0)
* Stateless JWT authentication and multi-workspace membership with per-workspace RBAC.
* Expense creation, editing, categorization, and receipt attachment validation (PDF, JPEG, PNG up to 5 MB).
* Strict server-side state machine across **Submitter -> Manager -> Finance** including a **`CHANGES_REQUESTED`** rework loop.
* Guardrails: no self-approval, mandatory receipts at or above workspace threshold, mandatory comments on rejections and change requests.
* Append-only **Immutable Financial Ledger** with compensating reversals (never destructive updates or deletes).
* `Idempotency-Key` support on all financial and state-transition mutations.
* Aggregated workspace spend reporting by category, status, and submitter.

### Out of Scope (Deferred to V2+)
* Real bank payout rails (ACH, UPI, Stripe Payouts, RazorpayX).
* Multi-currency FX conversion inside a single workspace.
* OCR receipt scanning or Slack/Email approval bots.
* Full SPA web UI.

## 4. Functional Requirements

### FR-1: Multi-Workspace Tenancy & Access Control
* Authenticated users can create workspaces (becoming the initial `ADMIN`) and manage members.
* Cross-workspace access attempts return `403 Forbidden`.
* Removing or demoting the last `ADMIN` in a workspace returns `409 Conflict`.

### FR-2: Expense State Machine
* `DRAFT` -> `PENDING_MANAGER` (Submitter)
* `PENDING_MANAGER` -> `PENDING_FINANCE` (Manager Approve) | `CHANGES_REQUESTED` (Manager Request Changes) | `REJECTED` (Manager Reject)
* `PENDING_FINANCE` -> `APPROVED` (Finance Approve + atomic ledger entry) | `CHANGES_REQUESTED` (Finance Request Changes) | `REJECTED` (Finance Reject)
* `CHANGES_REQUESTED` -> `PENDING_MANAGER` (Submitter Resubmit; always re-enters at Manager review)
* No actor may approve, reject, or request changes on their own expense (`403 Forbidden`).
* Illegal state transitions return `409 Conflict`.

### FR-3: Receipt Attachments
* Up to 3 receipts per expense while in `DRAFT` or `CHANGES_REQUESTED`.
* Allowed MIME types: `application/pdf`, `image/jpeg`, `image/png` (verified via magic bytes, max 5 MB).
* Expenses with `amount >= receipt_required_threshold` require at least one receipt before submission.

### FR-4: Immutable Financial Ledger & Audit Trail
* Final Finance approval atomically inserts one `EXPENSE_APPROVAL` row into `ledger_entries`.
* `ledger_entries` is strictly append-only (enforced in both Java and PostgreSQL triggers).
* Post-approval corrections use `POST /ledger/{entryId}/reverse`, inserting a single negative compensating `REVERSAL` row.
* Every state transition writes an immutable record to `expense_audit_events`.

### FR-5: Idempotency
* State-mutating and reversal endpoints require an `Idempotency-Key` header.
* Replaying the same key + payload within 24 hours returns the stored status and response without re-executing.
* Reusing the same key with a different payload returns `422 Unprocessable Entity`.

### FR-6: Spend Reporting
* `MANAGER` and `FINANCE` roles can query workspace spend aggregated by category, status, and submitter over a date range.

## 5. Non-Functional Requirements
* **Monetary Precision:** Exact `BigDecimal` mapped to PostgreSQL `NUMERIC(19,4)`; zero floating-point types.
* **Concurrency:** Optimistic locking (`@Version`) on `expenses` plus partial unique indexes on `ledger_entries`.
* **Observability:** Structured logs with `request_id` in MDC, `/actuator/health`, and RFC 7807 `ProblemDetail` error responses.
