# Current Architecture Assessment — openmrs-module-billing

**Ticket:** O3-6457 · **Branch:** `O3-6457` · **Baseline commit:** `2671af808b6ec0eca68dc2a923ab19eead986ae1`
**Scope:** `api/` (278 Java files) + `omod/` · **Domain models:** 27 · **Test classes:** 51
**Purpose:** Phase 0 assessment for O3-6457 (consolidated episode-based billing, independent invoicing).
Classification legend: ✅ verified behavior · ⚠ potential defect (requires tests) · ❌ architectural limitation · 🔒 backward-compatibility concern.

---

## 1. Domain model as it exists

### Bill (`api/model/Bill.java`)
Aggregate root: `receiptNumber`, `cashier` (Provider), `patient`, `cashPoint`, `visit`,
`billAdjusted`/`adjustedBy` (adjustment chain), `status`, `lineItems` (List),
`payments` (Set), `receiptPrinted`, `adjustmentReason`, `discounts` (Set), `refunds` (Set).

Financial calculations (all BigDecimal ✅):
- `getTotal()` — sum of non-voided line item totals, computed (not stored).
- `getAmountAfterDiscount()` — total minus **APPROVED, non-voided** discounts, floored at 0.
- `getTotalPayments()` — sum of `amountTendered` for non-voided payments ⚠ (see §3.1).
- `hasDiscountDrift()` — true when approved discounts exceed the (shrinking) total ✅ drift already surfaced.

### BillStatus (`PENDING, POSTED, PAID, CANCELLED, ADJUSTED, EXEMPTED, REFUND_REQUESTED, REFUNDED, PARTIALLY_REFUNDED`)
One enum conflates **lifecycle, settlement, adjustment and refund state** ❌ — the core
structural finding behind O3-6457 BR02.

### BillLineItem (`item` StockItem | `billableService`, `price`, `priceName`, `itemPrice`, `quantity`, `lineItemOrder`, `status`, `order`)
`BillLineItemStatus`: `PENDING, PAID, CANCELLED, ADJUSTED, EXEMPTED, REFUND_REQUESTED, REFUNDED, PARTIALLY_REFUNDED`
— likewise conflates settlement with refund/adjustment state ❌ (O3-6457 §Phase 3).
No encounter, service-date, source-type or billing-period attributes ❌ (blocks daily
bed charges, source traceability — BR03).

### Payment (`amount`, `amountTendered`, `cashier`, `paymentMode`, attributes)
- `amount` = obligation applied; `amountTendered` = cash handed over (change semantics).
- **No allocation entity** — a payment attaches to the bill as a whole ❌ (BR04).

### BillDiscount (bill- or line-item-scoped, `PENDING/APPROVED`(+REJECTED), initiator/approver) ✅ workflow intact.
### BillRefund (`REQUESTED/APPROVED/REJECTED/COMPLETED`, initiator/approver/completer)
Does **not** reference an original payment ⚠ (BR07 asks whether it must).
### BillExemption (concept + `SERVICE|COMMODITY` + rules; JS rule engine evaluator) ✅.

---

## 2. Verified lifecycle behavior

### 2.1 Bill status transitions (✅ verified in `Bill.java`)
- `addPayment()` **always** calls `synchronizeBillStatus()` (`Bill.java:239-252`).
- `synchronizeBillStatus()` (`Bill.java:254-286`):
  - Refund-family statuses are never auto-changed.
  - Any non-voided payment ⇒ PENDING → **POSTED** (partial) or **PAID** (payments ≥ amount-after-discount).
  - PAID additionally flips every non-voided, non-refund line item to `BillLineItemStatus.PAID`.
  - Discount drift ⇒ stays POSTED with a warning (human reconciliation).
- Therefore: **collecting a payment is what issues/settles the bill** — there is no
  separate "issue/close" operation. Payment and lifecycle are welded together ❌ (BR02).
- Consequence: once any payment arrives, `editable()` (`Bill.java:319-323`) is false →
  **no further line items can be appended** (§2.3). A patient who pays deposit-style
  mid-visit cannot receive further charges on that bill ❌.

### 2.2 Bill creation — two divergent paths (✅ verified; the fragmentation root cause)
- **Order auto-billing:** JMS `OrderBillingEventListener` (`api/billing/OrderBillingEventListener.java`)
  → first supporting `OrderBillingStrategy` → `AbstractDefaultOrderBillingStrategy.handleNewOrder()`
  → `createBillIfAbsent(order)` → per-order dedupe `getBillLineItemByOrder(order)`
  → `createBill()` **always instantiates `new Bill()` with exactly one line item**
  (`AbstractDefaultOrderBillingStrategy.java:126-166`). N orders in one visit = N
  one-line PENDING bills created within the same second (confirmed against stambrose
  data: visits 56314/56322; 1,766/1,809 pending bills unlinked to any visit).
- **Manual cashiering:** `BillResource.save()` (`omod/.../resource/BillResource.java:195-213`)
  auto-assigns cashier, cash point, and (only when the patient has **exactly one**)
  active visit; frontend appends to the visit's open PENDING bill.
- **No shared charge-resolution service** ❌ (O3-6457 principle 15). The two paths
  implement grouping semantics independently and inconsistently.

### 2.3 Immutability enforcement (✅ verified — strong)
- `ImmutableBillInterceptor` (`api/db/hibernate/`): once `editable()` is false, only
  audit/void/status/`receiptPrinted`/`billAdjusted` properties may change; a status
  **may never return to PENDING**; line-item collections frozen (Hibernate inverse
  mapping) — `BillValidator.validateLineItemsNotModified` catches collection mutations
  the interceptor cannot see.
- `ImmutableBillLineItemInterceptor`: same rule per line item, keyed off parent bill
  editability.
- Evaluation: immutability protection is real and must be **preserved** (O3-6457
  principle 11). Phase 1 consolidation must therefore append only to **PENDING** bills
  (transitional restriction, §5 of the implementation plan).

### 2.4 Visit handling (✅ verified — thin)
- `BillValidator.validateVisitExistsAndBelongsToPatient` (`validator/BillValidator.java:115-133`):
  visit, if present, must exist and belong to the bill's patient. **No active-visit
  check anywhere.** Visit optional (nullable, no `not-null` in `Bill.hbm.xml:119`).
- `BillResource.assignActiveVisit`: auto-links only when exactly one active visit;
  zero or 2+ ⇒ left unset (silent).
- Order strategy copies `order.getEncounter().getVisit()` with no checks. Retrospective
  orders inherit the historical visit ✅ (correct instinct), but nothing distinguishes
  "historical visit" from "wrong visit".
- `BillLineItem` has **no visit/encounter** — visit context is bill-level only ❌.

### 2.5 Receipt numbers (✅ verified)
- `BillReceiptNumberHandler` (OpenMRS save handler) generates via
  `ReceiptNumberGeneratorFactory`; sequential generator persists blocks in
  `cashier_seq_receipt_number_generator` (`sequence_group` unique).
- `receipt_number` has a **unique index** (`liquibase.xml:370`) ✅; nullable ✅ (bills can
  exist pre-receipt).
- Receipt number lives on the **Bill** and one is generated per bill — with a running
  bill over days, receipts-as-payment-collections (BR06) cannot be represented ❌.

---

## 3. Potential defects (⚠ — must be proven by tests before being treated as defects)

| # | Finding | Location | Required test |
|---|---|---|---|
| ⚠1 | `getTotalPayments()` sums **`amountTendered`**, not `amount`. When tendered cash exceeds the payable amount, settlement status (PAID flip in `synchronizeBillStatus`) and receipts overstate collections. | `Bill.java:153-166` | "excess cash tendered with change returned" — assert status and reported collections |
| ⚠2 | `PaymentResource` converts `amount`/`amountTendered` through `double` intermediaries before `BigDecimal.valueOf(...)`. | `omod/.../resource/PaymentResource.java:116-133` | JSON round-trip precision test (e.g. `10.10`) |
| ⚠3 | `removePayment()` does **not** re-synchronize status. A payment removed at REST may leave the bill PAID with totalPayments below the obligation until the next mutation. | `Bill.java:288-292`, `PaymentResource.java` | payment removal/reversal status-consistency test |
| ⚠4 | `assignActiveVisit` silently leaves visit unset when 0 or ≥2 active visits; combined with the order path's unguarded copy, visit linkage is best-effort. Contributing cause of the 1,766 unlinked legacy bills. | `BillResource.java:272-287` | patient-with-multiple-active-visits test |
| ⚠5 | Refund completion (`BillRefundServiceImpl`) interacts with both bill- and item-level statuses; without allocation records the refundable amount cannot be proven per-item. | `api/impl/BillRefundServiceImpl.java` | full/partial refund vs already-refunded item tests |

No defect above may be fixed blind — each gets a failing-characterization test first.

## 4. Architectural limitations (❌ — summarized)

1. Bill = invoice = receipt (one enum, one document, one number) — cannot express
   interim/final invoicing, receipts-per-payment, or bill-stays-open-after-payment.
2. Payment auto-posting welds settlement to lifecycle (2.1).
3. No consolidated charge-resolution service; order path fragments bills (2.2).
4. No payment allocation model (partial item settlement, deposits, credit — BR04).
5. No source traceability / billing period on line items (BR03; blocks e.g. daily bed
   charges being distinguishable).
6. Bill grouping policy is hard-coded per path (no VISIT/EPISODE/STANDALONE policy — BR08).
7. Single-concurrency guardrails: none for find-or-create of default bills (BR09);
   only the frontend prevents double-submit, and only accidentally.

## 5. Backward-compatibility inventory (🔒)

| Surface | Consumers | Concern |
|---|---|---|
| `BillStatus` enum values | DB column (string), REST `display`, frontend, validators | Preserve all 9 values; new lifecycle/settlement concepts must be **additive** |
| `receiptNumber` on Bill | unique index, `getBillByReceiptNumber`, receipt prints, frontend | Keep forever for existing rows; new receipts get their own table |
| REST resources (14 at `/ws/rest/v1/billing/*`) + `CashierRestController` custom verbs | epcare SPA, admin pages | No shape changes to existing representations; new operations get new endpoints |
| `Bill.editable()` / `ImmutableBill*Interceptor` | Hibernate flush path | Phase 2 must narrow, not remove, these |
| 78 Liquibase changeSets (`cashier_*` tables) | All installed bases | New work appends changeSets only; no destructive edits |
| Jasper reports (`ReceiptGenerator`, shift/department report GPs) | Finance | Receipt model change must keep legacy bills printable |
| Privileges (`PrivilegeConstants`, 28 module + 9 App/Task) | epcare CSV provisioning | Additive privileges only |

## 6. Test infrastructure (✅)

`BaseModuleContextSensitiveTest` pattern with in-memory H2 + module datasets; 51 test
classes incl. `OrderBillingEventListenerTest`, `BillServiceImplTest`, `BillTest`,
validator/DAO/service suites. Baseline run recorded (see implementation plan §0).
New tests must follow this convention; existing tests must keep passing unmodified.

## 7. FHIR

No FHIR Invoice translator/provider exists anywhere in the module (only a string match
in `config.xml`). O3-6457 BR10's "assess FHIR Invoice mappings" therefore lands on
greenfield: the future Invoice entity should be designed FHIR-R4-Invoice-mappable
(draft/issued/balanced status vocabulary) without committing to a FHIR endpoint now.

## 8. Conclusion

The module's financial primitives (BigDecimal, discount drift detection, refund and
discount workflows, immutability interceptors, receipt numbering) are sound and are
retained. The structural gap is exactly what O3-6457 states: **bill, invoice, payment
collection and lifecycle are fused into one entity/enum**, and the automatic order path
never participates in consolidation. Phase 1 (consolidated charge generation on
PENDING bills) is a backward-compatible transitional improvement; Phases 2–6 require
the additive schema changes described in `database-migration-plan.md`.
