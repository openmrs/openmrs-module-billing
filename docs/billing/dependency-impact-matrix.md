# Dependency Impact Matrix — O3-6457

**Branch:** `O3-6457` · **Baseline:** `2671af8`
Method: exhaustive grep sweep of every mandated symbol across `api/src/main/java` and
`omod/src/main/java` at the baseline commit, plus manual reading of each hit site.
Impact classes: **A** = must change · **B** = must be understood/preserved ·
**C** = verified unaffected.

| Symbol | Files referencing (main) | Impact | Notes |
|---|---|---|---|
| `BillStatus.PENDING` | AbstractDefaultOrderBillingStrategy, ImmutableBillInterceptor, DefaultPatientPaymentStatusResolver, Bill, BillDiscountValidator, BillResource | **B/A** | PENDING is the append-eligibility gate in Phase 1 (`editable()`); strategy creates bills as PENDING; interceptor forbids non-PENDING→PENDING. Phase 2 maps it to lifecycle OPEN. |
| `BillStatus.POSTED` | DefaultPatientPaymentStatusResolver, Bill, BillDiscountValidator, BillResource | **A** | Set by payment sync and by explicit finalize (`BillResource.setBillStatus`). Phase 2 separates "issued/settled" from "closed". |
| `BillStatus.PAID` | BillRefundServiceImpl, Bill, BillRefundValidator | **A** | Auto-set when payments ≥ amount-after-discount; also PAID-flips all line items. Refund eligibility references PAID. Becomes derived settlement status (Phase 2/4). |
| `BillLineItemStatus.PAID` | BillRefundServiceImpl, Bill | **B** | Bulk-set in `synchronizeBillStatus`. Phase 4 derives item settlement from allocations instead; keep enum value for legacy rows. |
| `editable()` | ImmutableBillInterceptor, ImmutableBillLineItemInterceptor, BillServiceImpl, BillValidator | **A** | The single editability choke point. Phase 2 replaces with operation-specific checks (`canAddLineItem`, `canReceivePayment`, …); interceptors/validator refactored to distinguish append vs modify. |
| `synchronizeBillStatus()` | Bill, BillResource (`initializeBillStatus`) | **A** | Payment-driven status welding. Refactored after allocation model lands (Phase 4). |
| `addPayment()` | Bill, BillResource, PaymentResource | **A/B** | Triggers auto-sync today. Payment REST flows through Bill aggregate — allocation model (Phase 4) changes this path. |
| `removePayment()` | Bill, PaymentResource | **A** | No re-sync (potential defect ⚠3). Part of Phase 4 reversal semantics. |
| `getTotal()` | BillRefundServiceImpl, Bill, BillDiscount, RoundingUtil, ReceiptGenerator, BillDiscountValidator, BillRefundValidator | **B** | Computed from non-voided line items. Unchanged in Phase 1; Phase 4 layers obligation-vs-settlement accounting above it. |
| `getTotalPayments()` | Bill, ReceiptGenerator | **A** | Sums `amountTendered` ⚠1. Becomes "collections" not "settlement" under allocation model; receipts (Phase 6) take over reporting duty. |
| `getAmountAfterDiscount()` | BillRefundServiceImpl, Bill, ReceiptGenerator, BillRefundValidator | **B** | Discount-aware net. Retained; rounding (`RoundingUtil`) and validators keep using it. |
| `addLineItem()` | AbstractDefaultOrderBillingStrategy, Bill, RoundingUtil, ReceiptGenerator | **A** | Phase 1's append operation. Must be wrapped by the common charge-resolution service with eligibility checks. |
| `receiptNumber` | BillService, BillDAO, HibernateBillDAO, ImmutableBillInterceptor, BillReceiptNumberHandler, BillServiceImpl, Bill, CashierWebConstants, BillResource | **B/🔒** | Unique index exists (`liquibase.xml:370`). Immutable post-PENDING via interceptor's mutable list. Phase 6 moves new receipts to PaymentCollection; Bill.receiptNumber stays for legacy rows. |
| `receiptPrinted` | ImmutableBillInterceptor, Bill | **B** | Interceptor keeps it mutable post-PENDING (reprints allowed). Phase 6 supersedes with per-receipt print history. |
| `getBillLineItemByOrder` | BillLineItemService, AbstractDefaultOrderBillingStrategy, BillLineItemDAO, HibernateBillLineItemDAO, BillLineItemServiceImpl | **B** | The per-order dedupe — retained as source-idempotency primitive; Phase 3 generalizes to source-type+source-ref (+ billing period). |
| `assignActiveVisit` | BillResource | **A** | Phase 1 consolidation replaces this with context resolution in the shared charge service (exactly-one-active ambiguity handled explicitly; retrospective uses encounter's visit). |

## Secondary dependencies discovered (not in the mandated list but load-bearing)

| Area | Files | Impact | Notes |
|---|---|---|---|
| JMS event pipeline | OrderBillingEventListener, BillingEventListener, openmrs event config | **B** | Retries can redeliver Order CREATED events — dedupe must survive them. |
| Strategy chain | OrderBillingStrategy, TestOrderBillingStrategy, DrugOrderBillingStrategy, ExemptionRuleEngine (JS), PatientPaymentStatusResolverFactory | **B** | Pricing/exemption logic preserved untouched in Phase 1 (principle: don't fix what isn't broken). |
| Adjustment chain | Bill.billAdjusted/adjustedBy, `TASK_ADJUST_CASHIER_BILL`, adjustment GPs | **B/🔒** | `setBillAdjusted` force-sets original to ADJUSTED — Phase 7 must keep audit chain intact. |
| Rounding | RoundingUtil + `billing.rounding*` GPs | **B** | Rounding line items are auto-added on finalize — consolidation must run before rounding to keep rounding correct. |
| Jasper receipts/reports | ReceiptGenerator, ReceiptController, `billing.defaultReceiptReportId`, `billing.reports.*` GPs, AutoCloseTimesheetsTask | **B/🔒** | Legacy bills must stay printable; shift reconciliation reports read payments off bills. |
| Validators | BillValidator, BillDiscountValidator, BillRefundValidator | **A (Phase 2)** | Add operation-specific validation; keep existing rules. |
| Privileges | PrivilegeConstants (28 module + 9 App/Task), epcare provisioning CSVs | **A (additive)** | New operations (issue invoice, close bill, allocate payment) need new privileges — additive. |
| Liquibase | 78 changeSets, `cashier_*` tables, `cashier_bill_receipt_number_idx` unique | **A (additive)** | All Phase 2–6 schema appends new changeSets. |
| FHIR | none | **C** | Greenfield — design Invoice to be FHIR-mappable. |
| Tests | 51 classes, `BaseModuleContextSensitiveTest` | **B** | Baseline recorded; existing tests must pass unmodified throughout. |

## Persistence inventory

- `Bill.hbm.xml` / `Cashier.hbm.xml` / `SequentialReceiptNumberGenerator.hbm.xml` — Hibernate XML mapping (no JPA annotations on Bill).
- Tables: `cashier_bill`, `cashier_bill_line_item`, `cashier_payment`, `cashier_bill_discount`, `cashier_bill_refund`, `cashier_bill_exemption`, `cashier_seq_receipt_number_generator`, cashier metadata/pricing tables.
- Key constraints: uuid unique everywhere; `receipt_number` unique (nullable); `sequence_group` unique; **no constraint** enforcing one-open-bill-per-grouping (Phase 1 gap) and none on (`bill_id`,`order_id`) for line items (dedupe is application-level only — race window confirmed).
