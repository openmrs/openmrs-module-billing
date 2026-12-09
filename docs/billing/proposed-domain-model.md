# Proposed Domain Model — O3-6457

**Branch:** `O3-6457` · **Depends on:** `current-architecture-assessment.md`, `dependency-impact-matrix.md`
**Status:** Proposal for approval — no code changed yet.

---

## 1. Design invariants (restated as testable rules)

1. A clinical order is not a bill; it may generate a billing item (line item).
2. Bill = the running financial record of an episode (OPD visit or IPD admission).
3. One patient + one episode ⇒ one **default** bill by default, multiple line items,
   multiple invoices, multiple payments, multiple receipts.
4. Paying a bill does not close it; an open bill keeps accumulating charges.
5. Visit closure ≠ bill closure ≠ invoice issuance ≠ settlement — four independent events.
6. Issued/served financial documents (invoices, receipts) are immutable; the running
   bill is additive-only.
7. Every financial operation is authorized, auditable, transactional, and BigDecimal-only.

## 2. Entity relationship model

```
Visit / Admission (core, existing)
   │ 1
   ▼ *
Bill  ────────────────────────────────────────────────────────
   │              (running financial record; central entity — RETAINED)
   ├─*─ BillLineItem        (RETAINED; + source type/ref, encounter,
   │                         service datetime, billing period — Phase 3)
   ├─*─ BillDiscount        (RETAINED as-is)
   ├─*─ BillRefund          (RETAINED; optionally + payment reference — Phase 7)
   ├─*─ BillExemption       (RETAINED as-is)
   │
   ├─*─ Payment             (RETAINED; becomes pure money-in event)
   │      │ 1
   │      ▼ *
   │    PaymentAllocation   (NEW — Phase 4: payment ↔ line-item settlement)
   │
   ├─*─ Invoice             (NEW — Phase 5: formal document over selected items)
   │      │ 1
   │      ▼ *
   │    InvoiceLineItem     (NEW: snapshot of billLineItem + amounts)
   │
   └─*─ PaymentCollection   (NEW — Phase 6: one receipt/collection event;
          │ 1                  groups 1..n Payments of different modes)
          ▼ *
        ReceiptLine?        (only if assessment shows per-mode lines are needed;
                             otherwise PaymentCollection ↔ Payment 1:n suffices)
```

**Deliberately NOT created:**
- `BillingEpisode` — the existing `Bill` is the episode record (per instructions; any
  deviation requires approval and is not sought here).
- A parallel billing engine or second aggregation layer. The Bill *is* the grouping
  construct; grouping policy (VISIT/EPISODE/STANDALONE) selects which bill a charge
  resolves to, it does not create new entities.

## 3. Bill — evolution (Phase 2, additive columns only)

| New attribute | Type | Purpose |
|---|---|---|
| `billNumber` | varchar, unique nullable | Stable business identifier independent of receipt numbering |
| `startDatetime` | datetime | Episode start (defaults to first line item / creation) |
| `endDatetime` | datetime nullable | End of charge accumulation (distinct from financial closure) |
| `lifecycleStatus` | enum `OPEN, UNDER_REVIEW, CLOSED, CANCELLED` | Operational lifecycle (new column; legacy rows derived as OPEN when BillStatus ∈ {PENDING, POSTED, PAID, EXEMPTED, refund-family}) |
| `closedBy` / `dateClosed` / `closureReason` | user / datetime / text | Explicit authorized closure |

**Settlement status** is **derived, never stored as an independent editable field**:
`UNPAID / PARTIALLY_PAID / PAID / OVERPAID` computed from
`Σ(active allocations)` vs `Σ(net obligations)` (Phase 4). A `SETTLED_NO_CHARGE`
state is handled by derivation too (zero net obligation ⇒ settled trivially) — no
separate stored state unless tests prove otherwise.

**Legacy `BillStatus` is retained and synchronized** during the transition: PAID
continues to be written (derived) so every existing REST/frontend consumer keeps
working. Consumers migrate at their own pace; removal is out of scope for this ticket.

**Editability** replaces the single `editable()` boolean with explicit operations on
Bill: `canAddLineItem()`, `canModifyLineItem(item)`, `canCancelLineItem(item)`,
`canReceivePayment()`, `canGenerateInvoice()`, `canClose()`, `canAddSupplementaryCharge()`.
Rules: appending requires `OPEN` (or legacy PENDING); already-invoiced, paid,
refunded or adjusted items remain protected exactly as today (`ImmutableBill*Interceptor`
logic is preserved and re-pointed at the new checks). Closing prevents new charges but
never payments, refunds or authorized corrections.

## 4. Payment & PaymentAllocation (Phase 4)

- `Payment` keeps `amount` (net applied) and `amountTendered` (cash handed over);
  change-returned semantics confirmed by tests (⚠1) before the allocation model lands.
- `PaymentAllocation`: `payment`, `billLineItem`, `amount`, `dateCreated`, `creator`,
  `voided`/`voidReason` (+ optional `invoiceLineItem` reference to prevent double-count).
  Invariants enforced in service + validator:
  - Σ(active allocations of a payment) ≤ payment.amount
  - Σ(active allocations of a line item) ≤ item net obligation (after discounts/exemptions)
  - allocations never cross bills (patient check)
  - reversal = void-with-reason + compensating audit record; never silent deletion
- Unallocated payment remainder = patient credit (reported, not force-allocated).

## 5. Invoice / InvoiceLineItem (Phase 5)

- `Invoice`: `bill`, `invoiceNumber` (unique), `invoiceDate`, `dueDate`,
  `status` (`DRAFT, ISSUED, CANCELLED`), `issuedBy`, `dateIssued`,
  `payerType` (`PATIENT, INSURER, CORPORATE` — extensible, no claims processing),
  `type` (`INTERIM, FINAL, SUPPLEMENTARY, CREDIT_ADJUSTMENT`).
- `InvoiceLineItem`: `invoice`, `billLineItem`, description snapshot, quantity,
  unit price, allocated discount amount, invoiced amount.
- Invariants: issued invoices immutable; Σ(invoiced active amounts per billLineItem)
  ≤ net obligation (partial invoicing allowed; duplicate invoicing rejected);
  issuance never closes the bill; invoice payment status independent of issuance.
- Designed FHIR-R4-Invoice-mappable (`draft→issued≈PENDING→ISSUED`;
  `lineItem.chargeItemCodeableConcept + priceComponent`; `totalGross/totalNet`) so a
  future FHIR facade is mechanical. No FHIR endpoint in this ticket.

## 6. PaymentCollection / Receipt (Phase 6)

- `PaymentCollection`: `bill`, `collectionNumber` (receipt number, unique), `cashier`,
  `cashPoint`, `datetimeCollected`, `voided`/`voidReason`; holds 1..n Payments
  (split payment modes under one receipt). Print history: `receiptPrinted` flag +
  reprint privilege per collection.
- Legacy `Bill.receiptNumber` untouched; legacy bills remain printable via existing
  `ReceiptGenerator`.

## 7. Charge resolution service (Phase 1 — the consolidation core)

`ChargeResolutionService` (name TBD per conventions), used by **both** order auto-billing
and manual REST paths:

```
resolveOrCreateDefaultBill(patient, visitContext, policy) → Bill   [transactional]
appendCharge(bill, BillLineItem, sourceRef)              → BillLineItem [transactional]
```

Steps per instructions §5: resolve patient/context → resolve visit or admission
(**encounter's own visit for retrospective — never the currently-active visit**; active
visit only when the encounter's visit is open) → resolve billing policy → find eligible
default bill (OPEN/legacy-PENDING, matching grouping) → create only when none → validate
source + pricing → per-source dedupe (order ⇒ existing `getBillLineItemByOrder`;
generalized source-type+ref+period in Phase 3) → append → persist atomically.

**Concurrency:** no unprotected find-or-create. Mechanism (chosen to fit existing
Hibernate/OpenMRS patterns, no new infrastructure): a `grouping_key` unique constraint
on `cashier_bill` (patient + grouping context + lifecycleStatus=OPEN) enforced via
application-managed "open bill" marker column, plus serialization of find-or-create on
a per-patient lock inside the transaction. Verified by concurrent-creation test.

## 8. Billing policies (Phase 8 / config)

A single coherent profile concept (not scattered GPs): `billingPolicy` resolved per
context with fields — grouping (`VISIT` default | `EPISODE` | `STANDALONE` legacy),
charge-generation timing, invoice issuance policy, closure policy, partial-payment and
deposit/credit permissions, financial clearance. Persisted as module-level
configuration; simple outpatient facilities use one default profile; OPD/IPD may differ.
Global properties remain the storage mechanism (OpenMRS convention) but are read
through one typed policy object, not ad-hoc GP lookups scattered in services.

## 9. Cross-cutting decisions

| Decision | Choice | Rationale |
|---|---|---|
| Replace Bill entity? | No — evolve it | Instructions mandate; assessment found it sound (BigDecimal, audit, immutability all usable) |
| BillingEpisode entity? | No | Bill + lifecycleStatus + policy covers grouping; fewer entities, no data migration of history |
| Stored settlement field? | No — derive | Avoids drift (instructions §6; discount-drift precedent already shows why stored state rots) |
| New privileges | Additive, per operation (issue invoice, close bill, allocate/reverse payment, supplementary billing) | §15; existing 28 module + 9 App/Task privileges untouched |
| Enum changes | Additive only; legacy values never removed | 🔒 REST `display`, DB strings, frontend |
