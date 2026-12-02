# ADR-002: CHANGES_REQUESTED Rework Loop

* **Status:** Accepted
* **Context:** Making `REJECTED` the only non-approval path forces employees to recreate expenses and re-upload receipts for minor mistakes, generating duplicate clutter.
* **Decision:** Introduce a `CHANGES_REQUESTED` state reachable from both `PENDING_MANAGER` and `PENDING_FINANCE`, allowing the submitter to edit fields/receipts and increment `revision`. Resubmission always routes back to `PENDING_MANAGER` rather than skipping directly to `PENDING_FINANCE`.
* **Trade-offs:** Adds one extra state and revision tracking complexity, but prevents an approval-bypass exploit while keeping audit history linear on a single `expense_id`.
