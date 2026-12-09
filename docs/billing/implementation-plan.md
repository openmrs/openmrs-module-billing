# Implementation Plan — O3-6457

**Branch:** `O3-6457` · **Baseline:** `2671af8` · **Baseline tests:** api module suite
**PASS (exit 0)** — recorded before any modification; rerun after every stage.
**Gate:** per instructions §18, implementation of any schema/API change starts only
after this plan + the three assessment docs are approved.

---

## Stage 0 — Housekeeping (done)

- [x] Branch `O3-6457` off main; baseline SHA recorded.
- [x] Phase 0 assessment docs written (`docs/billing/`).
- [x] Baseline test run recorded.

## Stage 1 — Consolidated charge generation (Phase 1; no schema)

Goal: orders in one visit/episode append to one PENDING bill; both billing paths share
one service; concurrency-safe; retrospective orders use the encounter's own visit and
never mutate closed financial documents.

1. New `ChargeResolutionService` (+Impl, DAO query support) with the §5 nine-step
   resolution pipeline (proposed-domain-model §7).
2. `AbstractDefaultOrderBillingStrategy.createBill()` delegates to it — the per-order
   `new Bill()` path becomes the fallback, not the default.
3. `BillResource.save()` / `assignActiveVisit` delegate to the same resolution for
   visit linkage (exactly-one-active ambiguity resolved explicitly, logged).
4. Grouping gate via transitional GP `billing.episodeBillingMode` (`order` legacy
   default — backward compatibility, existing tests pass unmodified; `visit` is the
   opt-in consolidation mode) — read through `ModuleSettings` per existing conventions.
5. Active-visit gate: append only when the encounter's visit is open
   (`stopDatetime == null`); closed visit ⇒ new bill linked to that visit.
6. **Transitional restriction honored:** appends only to PENDING bills; POSTED/PAID are
   never appended to (immutability preserved until Phase 2's lifecycle split).
7. Refactor `TICKET-order-billing-episode-bill.md` + `DESIGN-episode-billing.md`
   post-approval so the docs and this plan don't drift.

Tests (from instructions §16 — consolidated billing block): multiple orders/one visit;
multiple encounters/one visit; multiple departments; standalone cashier transactions;
multiple active visits; historical-visit orders; duplicate order events; simultaneous
charge creation (concurrency test). Legacy-parity tests with GP `= order`.

## Stage 2 — Independent bill lifecycle (Phase 2; M1 migration)

1. M1 changesets + `Bill` additive attributes (`billNumber`, `start/endDatetime`,
   `lifecycleStatus` + closure trio) with derived backfill.
2. Derived settlement calculation; keep legacy `BillStatus` synchronized writes.
3. Replace `editable()` call sites with operation-specific checks
   (`canAddLineItem`, `canReceivePayment`, `canClose`, …); interceptors and
   `BillValidator` refactored to append-vs-modify distinction. Immutability of
   invoiced/paid items retained.
4. Explicit authorized `closeBill` operation (privilege `Close Cashier Bills` — new,
   additive), closure with outstanding obligations per policy.
5. Fix ⚠3 (payment removal re-sync) with characterization test first.

Tests: lifecycle block (open unpaid/partial/full-paid; charge-after-full-payment;
closed-with-debt; payment-after-closure; unauthorized reopening; authorized
retroactive charge).

## Stage 3 — Line-item source traceability (Phase 3; M2)

1. M2 columns + backfill of order-linked rows.
2. Generalize dedupe to `(source_type, source_reference, billing_period)`.
3. Populate encounter/service-datetime at append time from order context.

Tests: repeated daily charges distinguished by period; source-based idempotency;
historical rows untouched.

## Stage 4 — Payment allocation (Phase 4; M3)

1. M3 `cashier_payment_allocation` (no backfill).
2. Allocation service + validator enforcing the §4 invariants (Σ allocation ≤ payment;
   ≤ item obligation; no cross-bill; reversal = audited void).
3. Refactor `synchronizeBillStatus` to derive from allocations; item settlement
   derived; `getTotalPayments` reclassified as collections ⚠1 fixed with tests.
4. ⚠2 (`PaymentResource` double intermediaries) fixed with precision test.

Tests: allocation block (multi-item settlement, multi-payment per item, partial,
split modes, deposit/credit, over-allocation rejection, reversal, cross-patient
rejection).

## Stage 5 — Payment collections / receipts (Phase 6; M5)

1. M5 tables; collection number = receipt number via existing generator factory.
2. Receipt printing/reprint per collection; legacy bills stay on Bill.receiptNumber.

Tests: multi-mode single receipt; reprint; reversal; legacy receipt retrieval
(backward-compatibility block).

## Stage 6 — Invoicing (Phase 5; M4)

1. M4 tables; draft→issue lifecycle; issuance from selected line items; interim/final/
   supplementary/credit-adjustment types; payer-type field (no claims processing).
2. Issued-invoice immutability; Σ-invoiced ≤ obligation (partial invoicing allowed);
   issuance never closes the bill; allocation→invoice cross-reference prevents
   double-count.

Tests: invoicing block (selected items, multiple invoices, partial, duplicate
rejection, immutable issued, charge-after-issuance, credit adjustment).

## Stage 7 — Adjustments & integration compatibility (Phase 7)

1. Discount/exemption/refund regression verification against the new model (approval
   flows unchanged; issued-invoice values never silently change; refund→payment
   reference assessed).
2. REST compatibility pass: existing 14 resources + custom verbs unchanged; new
   operations as new endpoints with documented representations/privileges/errors.

Tests: adjustments block + compatibility block (REST consumers, historical receipts,
historical calculations, shift/cash-point reconciliation).

## Stage 8 — Migration verification & regression (final)

1. Full fresh-install + historical-DB migration runs for M1–M5 with verification SQL.
2. Whole-suite regression; performance sanity on bill lookup paths (indexes).

## REST operations to be introduced (new endpoints only — names follow conventions at build time)

| Operation | Phase | New privilege (additive) |
|---|---|---|
| Resolve/open default bill | 1 | — (uses View/Manage Cashier Bills) |
| Add billing item (shared service; REST optional) | 1 | Manage Cashier Bills |
| Retrieve consolidated bill / balance | 2 | View Cashier Bills |
| Request financial review | 2 | Request Bill Review |
| Close bill | 2 | Close Cashier Bills |
| Allocate / reverse payment | 4 | Allocate Cashier Payments / Reverse Cashier Payments |
| Generate / issue invoice | 5 | Manage Cashier Invoices / Issue Cashier Invoices |
| Retrieve receipt (collection) | 6 | Reprint Receipt (existing) |
| Supplementary billing | 2/3 | Supplementary Cashier Billing |

## Discipline (every stage)

- Inspect before change; characterization test for every ⚠ before fixing it.
- Small reviewable commits; existing package structure; OpenMRS conventions.
- Transactional financial ops; BigDecimal only; tests land with code.
- Baseline suite rerun after every stage; no existing test weakened.
- Frontend work is out of scope here; REST contracts documented for the SPA team.

## Approval gate (current position)

Stage 1 is implementable with **no schema change**. Everything from Stage 2 onward
modifies schema or public API and therefore waits for sign-off on:
`current-architecture-assessment.md` · `dependency-impact-matrix.md` ·
`proposed-domain-model.md` · `database-migration-plan.md` · this plan.
