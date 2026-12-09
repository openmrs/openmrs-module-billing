# Database Migration Plan — O3-6457

**Branch:** `O3-6457` · **Baseline:** `2671af8`
Conventions observed at baseline: single `omod/src/main/resources/liquibase.xml`
(78 changeSets, authors recorded per set), `cashier_*` table prefix, uuid `char(38)`
unique on every table, changesets are **additive** (create/alter only — no destructive
history anywhere in the file). All new work appends changeSets in the same file,
following the existing id convention (`cashier.<phase>-<seq>-O3-6457`, author set to
the implementer).

**Non-negotiables (per instructions §14):** no deletion of bills, no historical merges,
no rewriting receipt numbers, no invented allocations, no auto-finalizing legacy
pending bills, no reopening historical paid bills. Anything that cannot be derived is
left as-is and flagged legacy via derived classification — never mutated.

---

## M0 — Phase 1: consolidated charge generation (no schema change)

No table changes. Concurrency is enforced by:
- per-patient serialization of find-or-create inside the saving transaction, and
- **optional** additive index (assessment backup): none required if locking test proves
  sufficient; a partial-unique approach (`(patient_id, visit_id)` filtered to open
  bills) is not expressible in stock Liquibase/MySQL without a generated column, so the
  locking mechanism is primary and tested under concurrency.

Verification: concurrent-creation integration test (two simultaneous order events,
same visit ⇒ exactly one open bill).

## M1 — Phase 2: independent bill lifecycle (additive columns)

```sql
ALTER TABLE cashier_bill ADD COLUMN bill_number      VARCHAR(255) NULL;
ALTER TABLE cashier_bill ADD COLUMN start_datetime   DATETIME     NULL;
ALTER TABLE cashier_bill ADD COLUMN end_datetime     DATETIME     NULL;
ALTER TABLE cashier_bill ADD COLUMN lifecycle_status VARCHAR(20)  NOT NULL DEFAULT 'OPEN';
ALTER TABLE cashier_bill ADD COLUMN closed_by        INT          NULL;
ALTER TABLE cashier_bill ADD COLUMN date_closed      DATETIME     NULL;
ALTER TABLE cashier_bill ADD COLUMN closure_reason   VARCHAR(255) NULL;
CREATE UNIQUE INDEX cashier_bill_bill_number_idx ON cashier_bill (bill_number);
FK closed_by → users.user_id
```

- `status` column **kept and synchronized** (legacy consumers) — migration backfills
  `lifecycle_status = 'OPEN'` for all rows (`status` ∈ PENDING/POSTED/PAID/EXEMPTED/
  refund-family; `CANCELLED`→CANCELLED; `ADJUSTED`→CLOSED, rationale documented).
- No data rewrite beyond the derived backfill; original `status` untouched.

## M2 — Phase 3: line-item source traceability (additive columns)

```sql
ALTER TABLE cashier_bill_line_item
  ADD COLUMN source_type        VARCHAR(30)  NULL,  -- CLINICAL_ORDER, ENCOUNTER, DISPENSING, ...
  ADD COLUMN source_reference   VARCHAR(255) NULL,  -- e.g. order uuid (mirrors existing order_id)
  ADD COLUMN encounter_id       INT          NULL,
  ADD COLUMN service_datetime   DATETIME     NULL,
  ADD COLUMN bill_period_start  DATETIME     NULL,  -- distinguishes daily charges
  ADD COLUMN bill_period_end    DATETIME     NULL;
CREATE INDEX cashier_bl_source_idx ON cashier_bill_line_item (source_type, source_reference);
FK encounter_id → encounter.encounter_id
```

Backfill: existing order-linked rows get `source_type='CLINICAL_ORDER'`,
`source_reference = order.uuid` (derived, non-destructive). NULL source = legacy/manual.
Idempotency application-side keyed on `(source_type, source_reference, period)`.

## M3 — Phase 4: payment allocation (new table)

```sql
CREATE TABLE cashier_payment_allocation (
  payment_allocation_id INT AUTO_INCREMENT PRIMARY KEY,
  uuid CHAR(38) NOT NULL UNIQUE,
  payment_id INT NOT NULL,           -- FK cashier_payment
  bill_line_item_id INT NOT NULL,    -- FK cashier_bill_line_item
  amount DECIMAL(19,2) NOT NULL,
  invoice_line_item_id INT NULL,     -- FK (added in M4) to prevent double-count
  creator INT NOT NULL, date_created DATETIME NOT NULL,
  changed_by INT NULL, date_changed DATETIME NULL,
  voided TINYINT(1) NOT NULL DEFAULT 0, voided_by INT NULL,
  date_voided DATETIME NULL, void_reason VARCHAR(255) NULL
);
CREATE INDEX cashier_pa_payment_idx ON cashier_payment_allocation (payment_id);
CREATE INDEX cashier_pa_line_item_idx ON cashier_bill_line_item-side (bill_line_item_id);
```

**No backfill of historical allocations** (explicitly forbidden — history has no
allocation data). Historical bills keep deriving settlement from the legacy
`status`/line-item statuses; allocation-based derivation applies to bills touched after
M3, with the derivation logic preferring allocations when present.

## M4 — Phase 5: invoicing (new tables)

```sql
CREATE TABLE cashier_invoice (
  invoice_id INT AUTO_INCREMENT PRIMARY KEY,
  uuid CHAR(38) NOT NULL UNIQUE,
  bill_id INT NOT NULL,                       -- FK cashier_bill
  invoice_number VARCHAR(255) NULL,           -- unique when present
  invoice_date DATETIME NOT NULL,
  due_date DATETIME NULL,
  status VARCHAR(20) NOT NULL,                -- DRAFT, ISSUED, CANCELLED
  type VARCHAR(20) NOT NULL,                  -- INTERIM, FINAL, SUPPLEMENTARY, CREDIT_ADJUSTMENT
  payer_type VARCHAR(20) NOT NULL DEFAULT 'PATIENT',
  issued_by INT NULL, date_issued DATETIME NULL,
  -- standard audit columns as above
);
CREATE TABLE cashier_invoice_line_item (
  invoice_line_item_id INT AUTO_INCREMENT PRIMARY KEY,
  uuid CHAR(38) NOT NULL UNIQUE,
  invoice_id INT NOT NULL,                    -- FK cashier_invoice
  bill_line_item_id INT NOT NULL,             -- FK cashier_bill_line_item
  description VARCHAR(255) NOT NULL,          -- snapshot at issuance
  quantity INT NOT NULL,
  unit_price DECIMAL(19,2) NOT NULL,          -- snapshot
  allocated_discount DECIMAL(19,2) NOT NULL DEFAULT 0,
  invoiced_amount DECIMAL(19,2) NOT NULL      -- snapshot; immutable once ISSUED
);
UNIQUE invoice_number; indexes on (bill_id), (invoice_id), (bill_line_item_id);
then: ALTER cashier_payment_allocation ADD invoice_line_item_id FK (completes M3 column).
```

No backfill — no historical invoices are synthesized from bills (forbidden: "invent
historical financial documents").

## M5 — Phase 6: payment collections / receipts (new table)

```sql
CREATE TABLE cashier_payment_collection (
  payment_collection_id INT AUTO_INCREMENT PRIMARY KEY,
  uuid CHAR(38) NOT NULL UNIQUE,
  bill_id INT NOT NULL,
  collection_number VARCHAR(255) NOT NULL,    -- receipt number; UNIQUE
  cashier_id INT NOT NULL, cash_point_id INT NULL,
  datetime_collected DATETIME NOT NULL,
  receipt_printed TINYINT(1) NOT NULL DEFAULT 0,
  -- void/audit columns as above
);
CREATE TABLE cashier_payment_collection_payment (
  collection_id INT NOT NULL, payment_id INT NOT NULL,   -- 1 collection : n payments
  PRIMARY KEY (collection_id, payment_id)
);
```

Legacy `cashier_bill.receipt_number` and its unique index remain exactly as they are
(receipts model moves forward; legacy references preserved and printable).

## M6 — Phase 8: billing policies

Configuration-as-metadata: one `cashier_billing_policy` table (name, grouping, flags)
or typed global properties — decided with the REST/config convention review before M6;
no code depends on it before Phase 1's transitional GP (`billing.episodeBillingMode`,
`visit|order`) which needs **no schema** (global_property row only).

---

## Migration testing matrix

Every milestone M1–M5 runs both scenarios via `BaseModuleContextSensitiveTest` +
liquibase test harness:

1. **Fresh install:** liquibase runs clean on an empty schema; module starts.
2. **Historical database:** dataset with pre-migration bills (PENDING, POSTED, PAID,
   refund-family, ADJUSTED, legacy unlinked rows) migrates; verification queries assert:
   - row counts unchanged for `cashier_bill`/`cashier_bill_line_item`/`cashier_payment`;
   - `lifecycle_status` backfill correct per status mapping;
   - no `receipt_number`, total, or status value modified;
   - new tables start empty (no synthesized invoices/allocations/collections).

## Rollback / recovery

- Each milestone is a self-contained changeset block; rollback = `dropColumn`/
  `dropTable` changesets documented but **not** auto-executed (financial data added in
  new tables is preserved on downgrade by default; dropping is a manual, logged
  operation).
- Deployment order enforced: migration runs before the new code activates
  (OpenMRS module convention: liquibase on module start, code same version — single
  module artifact keeps them atomic).
- Verification queries for each milestone are shipped in
  `docs/billing/migration-verification-<M>.sql` alongside this plan.
