# ADR-001: Monetary Representation with BigDecimal

* **Status:** Accepted
* **Context:** Expense amounts and ledger balances require exact decimal precision. Floating-point types (`double`/`float`) introduce binary rounding errors unacceptable in financial software.
* **Decision:** Use Java `BigDecimal` backed by PostgreSQL `NUMERIC(19, 4)` across all entities, ledger calculations, and database constraints, serializing amounts as decimal strings in JSON APIs.
* **Trade-offs:** Slightly higher object allocation and verbosity compared to integer minor units (`long`), but avoids currency-exponent mapping bugs (e.g., 2-decimal `INR`/`USD` vs. 0-decimal `JPY` vs. 3-decimal `KWD`) and keeps SQL aggregations directly human-readable.
