# ADR-003: OCI Cloud PostgreSQL Over SSH Tunnel & Storage Port

* **Status:** Accepted
* **Context:** The local Windows workstation does not run Docker or local PostgreSQL, while an Always Free Oracle Cloud Ubuntu VM (1 GB AMD Micro with 2 GB swap) and 20 GB of S3-compatible OCI Object Storage are available.
* **Decision:** Host PostgreSQL 14 (`ledgerflow_dev` and `ledgerflow_test`) on the OCI Ubuntu VM bound strictly to `127.0.0.1`, accessed during local Windows development via an SSH local port forward (`ssh -N oci-db`). Abstract receipt persistence behind `ReceiptStoragePort` using `LocalDiskReceiptStorage` during MVP development and an S3-compatible OCI Object Storage adapter for production.
* **Trade-offs:** Introduces minor network latency for local dev queries compared to localhost Postgres, but mirrors remote dev-DB workflows and exercises real PostgreSQL triggers and partial unique indexes from Day 1.
