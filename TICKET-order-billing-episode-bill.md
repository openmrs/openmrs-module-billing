# Order auto-billing creates one bill per order; gate episode (unified) billing behind a global property

**Repo:** `slubwama/openmrs-module-billing`
**Area:** `api/.../api/billing/impl/AbstractDefaultOrderBillingStrategy.java`, `api/.../ModuleSettings.java`, `omod/src/main/resources/config.xml`
**Type:** Bug / consistency fix + configurable behavior
**Priority:** High — corrupts the unified-bill (episode) model on every multi-order encounter

---

## Summary

The unified billing model treats a visit (or a patient's episode of care) as **one open
invoice**: new items append as line items to the single PENDING bill, and finalizing the
bill closes the episode. The **manual cashiering path** (billing form workspace) already
implements this via `usePendingVisitBill`. The **order auto-billing path does not**: every
order creates its own new bill, even when the same visit already has a PENDING bill.

Clinicians placing several orders in one encounter (e.g. 3 lab tests + 2 drug orders)
therefore get **N separate one-line-item bills created in the same second**, fragmenting
the episode into N invoices to find, finalize, and pay.

Because different deployments may legitimately want per-order bills, the new append
behavior is **gated behind a global property**, defaulting to the unified (episode)
model.

## Evidence (stambrose, 2026-12-08)

- 8 visits hold 2–5 PENDING bills each.
- Autopsy of visits 56314 and 56322: bills created **within the same second**, each with
  exactly **1 line item**, and **11 of 12 line items are order-linked** (`order_id` set) —
  i.e. produced by the order auto-billing pipeline, not by cashiers.
- Example — visit 56314, all PENDING, all order-linked except one cashier bill:
  - `11218-5` created 08:02:10 (cashier, manual)
  - `11220-1`, `11219-3`, `11221-9` created 08:21:01 (orders)
- 1,809 PENDING bills patient-wide; 1,766 predate visit linkage (legacy backlog —
  handled separately by the batch-finalize endpoint, see Related).

## Root cause

Every order walks this chain:

```
Order CREATED in core → OrderBillingEventListener (JMS)
  → strategy chain → handleNewOrder()
    → createBillIfAbsent(order)            ← dedupe scope = order (loses it here)
      → createBill(patient, lineItem, order)
        → new Bill() + exactly 1 line item (AbstractDefaultOrderBillingStrategy.java:141-166)
```

The only dedupe is `createBillIfAbsent(...)` → `getBillLineItemByOrder(order)`, which
prevents duplicate billing **per order** but never consults an existing PENDING bill for
the visit. `createBill(...)` then unconditionally does `new Bill()` and adds exactly one
line item. The visit is recorded on the bill (`bill.setVisit(...)`) but never used to
*find* an already-open bill. There is no server-side equivalent of the frontend's
"episode bill" append.

## Proposed fix

### 1. New global property

Follow the module's existing GP conventions (`ModuleSettings.java` constant +
`<globalProperty>` block in `omod/src/main/resources/config.xml`):

```java
// ModuleSettings.java
public static final String EPISODE_BILLING_MODE = "billing.episodeBillingMode";

public static final String EPISODE_BILLING_MODE_VISIT = "visit"; // unified: one open bill per visit (opt-in)
public static final String EPISODE_BILLING_MODE_ORDER = "order"; // legacy: one bill per order (default)
```

```xml
<!-- config.xml -->
<globalProperty>
    <property>${project.parent.artifactId}.episodeBillingMode</property>
    <default>order</default>
    <description>Controls how order auto-billing creates bills. "order" (default): every
    order creates its own bill — the legacy behavior, kept as the default so upgrading
    deployments see no change (backward compatibility: existing tests and consumers pass
    unmodified). Set to "visit" to opt in: new orders append line items to the patient's
    open PENDING bill for the same active visit, creating one only if none exists
    (unified episode invoice). Blank or unrecognized values fall back to "order".</description>
</globalProperty>
```

- Name aligns with the frontend's existing `billingEpisodeMode: 'visit'` concept, so one
  mental model spans both sides.
- Read via the established pattern:
  `Context.getAdministrationService().getGlobalProperty(ModuleSettings.EPISODE_BILLING_MODE)`
  (same as `DISCOUNT_ENABLED` in `BillDiscountValidator.java:65`).
- **Default `order` (legacy)** — upgrades are zero-behavior-change by the backward
  compatibility rule (existing tests and consumers pass unmodified); consolidated
  episode billing is an explicit opt-in. Blank values fall back to `order`; unrecognized
  values log a warning and fall back to `order` (never silently diverge).
- **Effective scope:** the gate applies to the *order auto-billing pipeline only*. The
  manual cashiering path already appends to the visit's PENDING bill and is not
  behavior-gated (its cache/visit selection keeps working under both modes).

### 2. Append rule in the default creation pipeline

In `AbstractDefaultOrderBillingStrategy` (before falling back to a new bill), when mode
is `visit`:

1. **Active-visit gate.** Append only when the order's encounter belongs to an **active
   visit** (a visit with no `stopDatetime`). A closed visit means the episode is over —
   its invoice may already be finalized/posted — so retrospective orders must never
   append to it; they open a fresh bill (still linked to that visit, so the paper trail
   keeps the visit context).
2. If the visit is active, look up the patient's PENDING bill for that visit
   (`BillService.getBills(...)` with `patientUuid`, `visitUuid`,
   `statuses=[PENDING]`); if multiple are somehow open, pick the most recent (mirrors
   the frontend's `usePendingVisitBill` selection) and log a warning — the backlog
   repair endpoint will collapse duplicates.
3. If found: add the new line item to that bill (respecting existing line-item order),
   save, return `BillingResult.updated(savedBill)`.
4. If none (or mode is `order`, or the encounter has no visit, or the visit is closed —
   retrospective): create a new bill exactly as today.

Keep the per-order dedupe (`createBillIfAbsent`) in all modes — it remains the correct
guard against event redelivery.

### 3. Concurrency guard

The lookup-then-append must not race two simultaneous order events of the same encounter
into two bills. Run the find-or-create inside the save transaction and synchronize the
find-or-create block per patient (a simple `ConcurrentHashMap<patientId, Object>` lock
monitor is sufficient at this event volume; document the choice). Worst case under a
true cross-node race is two bills for two orders — same as today — so the fix is
strictly monotonic.

## Behavior matrix

| Scenario | `billing.episodeBillingMode` | Result |
|---|---|---|
| 3 orders, one encounter (active visit), no open bill | `visit` | 1 new PENDING bill, 3 line items (as events arrive) |
| 3rd order arrives, **active** visit already has open PENDING bill | `visit` | line item appended to that bill |
| Active visit has a PENDING cashier-created bill | `visit` | order line items append to it |
| Order on a **closed** visit (retrospective) | `visit` | new bill linked to that visit — never appends; the closed episode's invoice stays untouched |
| Any multi-order encounter | `order` | one bill per order (today's behavior) |
| Encounter without a visit | either | new bill, no visit linkage (unchanged) |
| Order event redelivered | either | skipped by per-order dedupe (unchanged) |

## Acceptance criteria

- [ ] GP `billing.episodeBillingMode` declared in `config.xml` with default `order` and
      constant in `ModuleSettings`; blank/unknown values behave as `order` (legacy) with a
      warning logged.
- [ ] Placing 3 orders in one encounter under `visit` mode results in **one** PENDING
      bill with 3 line items (one per order), not 3 bills.
- [ ] Under `visit` mode, order line items append to an existing PENDING cashier-created
      bill for the same **active** visit.
- [ ] An order on a **closed** visit (retrospective) creates a new PENDING bill linked to
      that visit — appending to the closed episode's invoice is never attempted, and
      retrospective billing itself keeps working (a cashier can also still create a bill
      with billing items for a closed visit via the manual path).
- [ ] Switching the GP to `order` restores today's one-bill-per-order behavior exactly
      (regression-proofed by test).
- [ ] A visit with no PENDING bill still gets a new bill (no regression).
- [ ] Re-delivered order events still do not double-bill (per-order dedupe intact in
      both modes).
- [ ] Encounters without a visit still produce a bill (no visit linkage, as before).
- [ ] Concurrent order events for the same encounter/visit do not produce duplicate
      open bills (guard test).

## Test plan

- Strategy integration test, `visit` mode: "three orders in one encounter → one bill,
  three line items".
- Strategy integration test, `visit` mode: "order on a closed visit → new bill linked to
  that visit; existing PENDING bill of that visit untouched".
- Strategy integration test, `order` mode: "three orders in one encounter → three bills,
  one line item each" (legacy parity).
- Test: "order in encounter without visit → new bill" (both modes).
- Test: "order event redelivery → skipped" (both modes).
- Test: concurrent events for same visit → exactly one open bill (guard).
- Manual on stambrose: place multiple orders in one visit; verify single bill in
  `/spa/home/billing`, on the invoice page, and that the outstanding-bills banner stays
  empty for that visit; flip GP to `order`, repeat, verify legacy behavior.

## Rollout notes

- The default preserves today's behavior (`order`): upgrades and new installs see no
  change until the deployment explicitly opts in by setting the GP to `visit` — the
  backward-compatibility rule (existing tests/consumers pass unmodified) decides the
  default. No data migration is required either way.
- Existing fragmented bills are **not** retro-merged; they are closed out via the
  patient-scoped batch finalize endpoint (Related).

## Related

- Frontend hardening ticket (manual path): submit-click race guard + episode-bill cache
  invalidation in `billing-form.workspace.tsx`.
- Data cleanup / episode finalize: patient-scoped (visit optional) batch finalize
  endpoint for the existing backlog — `POST /ws/rest/v1/billing/api/bill/finalize-episode`.
- FHIR alignment (future): the unified model maps cleanly onto FHIR R5 Invoice
  (`draft→issued` ≈ `PENDING→POSTED`; lineItems ≈ BillLineItem; totalGross/totalNet ≈
  totalAmount/netAmount). No FHIR Invoice implementation exists in the stack today;
  adopting the status vocabulary in naming/documentation keeps a later FHIR facade
  mechanical.
