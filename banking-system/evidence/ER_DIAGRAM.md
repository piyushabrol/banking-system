# Entity-Relationship Diagram (ERD) & Normalized 5-Table Data Model

> **GitHub Tip:** GitHub renders the Mermaid `erDiagram` block below as an interactive visual diagram in **Preview** mode, and clicking **Code** displays the raw Mermaid diagram source. Pure Mermaid source is also saved at [`er_diagram.mmd`](./er_diagram.mmd), and executable MySQL 8 DDL is in [`../sql/01_schema.sql`](../sql/01_schema.sql).

```mermaid
erDiagram
    CUSTOMER ||--o{ ACCOUNT : "owns (1:N)"
    ACCOUNT ||--o{ TRANSACTIONS : "debited as source (0:N)"
    ACCOUNT ||--o{ TRANSACTIONS : "credited as destination (0:N)"
    TRANSACTIONS ||--o{ TRANSACTION_AUDIT : "logged via transaction_id"
    TRANSACTIONS |o--o{ FAILED_TRANSACTION : "investigated on rollback"

    CUSTOMER {
        BIGINT id PK "AUTO_INCREMENT"
        VARCHAR_100 name "NOT NULL, CHECK len(trim(name)) > 0"
        VARCHAR_255 email UK "NOT NULL, UNIQUE (uk_customer_email)"
        VARCHAR_100 password_hash "NULLABLE (BCrypt hash)"
        DATETIME_6 created_at "NOT NULL, DEFAULT CURRENT_TIMESTAMP(6)"
    }

    ACCOUNT {
        BIGINT id PK "AUTO_INCREMENT"
        VARCHAR_20 account_number UK "NOT NULL, UNIQUE (uk_account_number)"
        DECIMAL_15_2 balance "NOT NULL, CHECK (balance >= 0.00)"
        VARCHAR_20 status "NOT NULL, CHECK IN ('ACTIVE','INACTIVE')"
        BIGINT customer_id FK "NOT NULL -> customer(id)"
        DATETIME_6 created_at "NOT NULL, DEFAULT CURRENT_TIMESTAMP(6)"
    }

    TRANSACTIONS {
        BIGINT id PK "AUTO_INCREMENT"
        VARCHAR_50 transaction_id UK "NOT NULL, UNIQUE (uk_transactions_transaction_id)"
        BIGINT source_account_id FK "NULLABLE -> account(id)"
        BIGINT destination_account_id FK "NULLABLE -> account(id)"
        DECIMAL_15_2 amount "NOT NULL, CHECK (amount > 0.00)"
        VARCHAR_20 type "NOT NULL, CHECK IN ('DEPOSIT','WITHDRAWAL','TRANSFER')"
        VARCHAR_20 status "NOT NULL, CHECK IN ('PENDING','SUCCESS','FAILED','REJECTED')"
        VARCHAR_255 failure_reason "NULLABLE"
        DATETIME_6 created_at "NOT NULL"
    }

    TRANSACTION_AUDIT {
        BIGINT id PK "AUTO_INCREMENT"
        VARCHAR_100 transaction_id "NULLABLE (Preserved via REQUIRES_NEW)"
        VARCHAR_30 action "NOT NULL"
        VARCHAR_20 status "NOT NULL, CHECK IN ('SUCCESS','FAILED','REJECTED')"
        VARCHAR_500 reason "NOT NULL"
        DATETIME_6 timestamp "NOT NULL"
    }

    FAILED_TRANSACTION {
        BIGINT id PK "AUTO_INCREMENT"
        VARCHAR_100 transaction_id "NULLABLE (Preserved via REQUIRES_NEW)"
        VARCHAR_30 action "NOT NULL"
        VARCHAR_20 source_account_number "NULLABLE"
        VARCHAR_20 destination_account_number "NULLABLE"
        VARCHAR_50 error_category "NOT NULL"
        VARCHAR_500 reason "NOT NULL"
        DATETIME_6 created_at "NOT NULL"
    }
```

---

## Constraint & Workload-Justified Index Summary

| Table | Primary & Unique Keys | Foreign Keys & `CHECK` Constraints | Workload-Justified Indexes |
| :--- | :--- | :--- | :--- |
| **`customer`** | `PK(id)`, `UNIQUE(email)` | `CHECK (CHAR_LENGTH(TRIM(name)) > 0)` | `uk_customer_email` (Fast login & uniqueness) |
| **`account`** | `PK(id)`, `UNIQUE(account_number)` | `FK(customer_id -> customer.id) ON DELETE RESTRICT`, `CHECK (balance >= 0.00)`, `CHECK (status IN ('ACTIVE','INACTIVE'))` | `uk_account_number` (`SELECT ... FOR UPDATE` point lock), `idx_account_customer_id` (Customer → Accounts join) |
| **`transactions`** | `PK(id)`, `UNIQUE(transaction_id)` | `FK(source_account_id -> account.id)`, `FK(destination_account_id -> account.id)`, `CHECK (amount > 0.00)`, `CHECK (type IN (...))`, `CHECK (source IS NOT NULL OR dest IS NOT NULL)` | `uk_transactions_transaction_id` (Idempotency check), `idx_tx_source_created`, `idx_tx_dest_created` (Reports #1, #4, #5), `idx_tx_status_type_created` (Report #3 daily volume), `idx_tx_created_at` |
| **`transaction_audit`** | `PK(id)` | `CHECK (status IN ('SUCCESS','FAILED','REJECTED'))` *(Decoupled logical `transaction_id` so rolled-back failed transactions retain audit rows via `REQUIRES_NEW`)* | `idx_audit_transaction_id`, `idx_audit_action_status_ts` |
| **`failed_transaction`** | `PK(id)` | Categorized failure investigation table (`INSUFFICIENT_BALANCE`, `ACCOUNT_INACTIVE`, `ACCOUNT_NOT_FOUND`, `VALIDATION_ERROR`, etc.) | `idx_failed_tx_error_category` (Report #2 group-by), `idx_failed_tx_transaction_id`, `idx_failed_tx_source_acc`, `idx_failed_tx_dest_acc`, `idx_failed_tx_created_at` |
