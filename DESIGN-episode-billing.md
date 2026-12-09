# Design Proposal: Episode (Consolidated) Billing

**Status:** Draft for stakeholder review — **no code has been changed yet**
**Audience:** Hospital administration, finance/cashiers, clinical leads, HIE/insurer
integration teams, implementers
**Companion technical ticket:** `TICKET-order-billing-episode-bill.md`
**Date:** 2026-12-08

---

## 1. The problem, in plain terms

When a clinician orders services for a patient — lab tests, drugs, imaging — the system
currently creates a **separate invoice for each individual order**, even if all the
orders belong to the same hospital visit.

A patient who comes in once and receives 5 services walks away with **5 pending
invoices** instead of **1 invoice with 5 lines**. The cashiering screen (billing form)
does not behave this way — items added by a cashier accumulate onto one invoice — but
the automatic billing of clinician orders does. The result is two different invoice
behaviors in one system, and the automatic one is the wrong one for most hospitals.

### What we actually observed (stambrose, Dec 2026)

- 8 visits held 2–5 **pending** invoices each, created within the **same second**.
- 11 of 12 duplicated invoice line items were created by the automatic order-billing
  pipeline — not by cashiers.
- Patient-wide: 1,809 pending invoices, of which 1,766 predate visit linkage entirely.

Every multi-service visit fragments like this. The fragmentation compounds: more
pending invoices to find on the invoice screen, more invoices to finalize, more
receipts, harder reconciliation, and an "outstanding bills" warning that fires on every
visit even when the patient paid everything relevant.

## 2. Why hospitals differ — and why one rigid behavior can't fit all

Hospitals genuinely differ in how they bill. Before we change anything, we should agree
on which of these the system must support:

| Model | Who uses it | What it looks like |
|---|---|---|
| **A. Pay-as-you-go** (one invoice per service) | Small facilities, some cash desks | Patient pays for each service at the point of care; each order/receipt stands alone |
| **B. Visit consolidation** (one invoice per visit, "episode billing") | Most hospitals with a cashier desk | All charges from one visit accumulate on one invoice; patient pays once at the end of the visit |
| **C. Payer/insurer billing** | Facilities with insurance workflows | Charges accumulate and are invoiced to an insurer in batches, often across visits |
| **D. Retrospective billing** | All of the above, at times | Services ordered during a visit are billed after the visit has ended |

Today's backend hard-codes Model A for automatic order billing while the manual path
does Model B. **Neither is configurable.** The proposal is not "Model B for everyone" —
it is *make the model a deployment choice, with Model B as the default*.

## 3. Proposed target behavior

### 3.1 One open invoice per visit (opt-in)

With the configuration value `billing.episodeBillingMode = visit` (the shipped default
remains the legacy `order` mode — backward compatibility decides defaults, so
deployments opt in to consolidation explicitly):

- Every billing item — whether it originates from a **clinician order** or a **cashier
  entry** — is appended as a **line item** to the visit's single open (PENDING) invoice.
- A new invoice is created only when the visit has no open invoice yet.
- The invoice is "finalized" once (posted), closing the episode; the patient pays
  against that one document.
- Appending happens **only while the visit is active** (patient still checked in). Once
  the visit is closed, the episode is sealed.

### 3.2 Retrospective billing keeps working

Closing a visit does **not** block billing. If an order or charge arrives after the
visit has ended (lab result followed up later, audit-driven corrections, late charges):

- A **new invoice** is created, still linked to that closed visit for the paper trail.
- The closed episode's already-issued invoice is never modified — it may already be
  posted and paid.
- Cashiers can likewise still create a fresh invoice with billing items for a patient
  with no active visit, exactly as they do today.

### 3.3 Legacy per-order behavior stays available

Setting `billing.episodeBillingMode = order` keeps exactly today's behavior — one
invoice per order. Facilities that prefer Model A simply set the property and nothing
changes for them. No data migration is required in either direction.

### 3.4 Safety rails (already present or proposed)

| Rule | Status |
|---|---|
| An invoice can't be line-edited after it leaves PENDING (posted/paid) | Already enforced by the backend |
| Order events can't double-bill the same order | Already enforced (per-order dedupe) |
| Appending is limited to the visit's **open** invoice, and only while the visit is **active** | Proposed |
| Closing a visit never mutates an issued invoice | Proposed (guaranteed by the active-visit rule) |
| Two simultaneous submissions can't create duplicate open invoices | Proposed (backend serialization + frontend submit guard) |

## 4. What changes for each stakeholder

### Cashiers
- One invoice per visit to find, finalize, and print — instead of hunting through
  several. The "outstanding bills" banner stops crying wolf on fully-served visits.
- No change to how items are entered; the invoice they see simply already contains the
  clinician-ordered items.

### Clinicians
- No change to ordering. Orders continue to trigger billing automatically; the bill
  just lands on the visit's open invoice.

### Finance / reconciliation
- Fewer, larger invoices: shift and department reports aggregate by invoice as today,
  but with far fewer orphaned single-line pending invoices.
- **Decision needed (§6, Q3):** whether per-order receipts (one receipt per lab order)
  are required by any current workflow, or whether one receipt per visit is acceptable
  where it is today.

### HIE / insurer integration
- A consolidated invoice maps cleanly onto the FHIR Invoice standard (draft → issued →
  balanced), positioning the facility for payer and HIE interoperability later. No
  integration exists today; nothing breaks.

## 5. Existing data

Fragmented invoices already in the database are **not** retroactively merged — receipts
and audit history stay intact. They are closed out with a new "finalize episode"
capability: a cashier (or administrator) can finalize **all** of a patient's pending
invoices in one action. Existing pending invoices stay visible and payable individually
until then.

## 6. Open questions for stakeholder agreement

Please review and answer these before implementation begins:

1. **Default mode.** RESOLVED: the shipped default is the legacy `order` mode
   (backward-compatibility rule: upgrading deployments and existing tests must see no
   change). Facilities opt in to visit-consolidated invoices by setting
   `billing.episodeBillingMode = visit`. This deployment (epcare/stambrose) opts in at
   rollout.
2. **Per-service receipts.** Does any current workflow require a separate receipt per
   ordered service (e.g. lab chits attached to specimens)? If yes, should the system
   still print a per-service slip while the *invoice* remains consolidated?
3. **Multi-invoice visits today.** Are there legitimate current workflows that
   deliberately create several invoices for one visit (e.g. splitting cash vs insurer
   charges into two invoices)? If yes, the proposal must allow a cashier to "start a
   new invoice" explicitly, even under `visit` mode.
4. **Finalize authority.** Who should be allowed to finalize an episode invoice — any
   cashier, or a supervisor/approver role?
5. **Retroactive merge.** Confirm the proposed handling of the existing backlog
   (close-out via batch finalize, no retroactive merging) is acceptable for audit.
6. **Reporting.** Do any current financial reports assume one invoice per order (line
   counts, receipt numbering gaps)? If so, which?

## 7. Summary of the ask

We are asking stakeholders to agree that:

1. The current automatic behavior — one invoice per ordered service — is a defect, not
   a feature, for hospital workflows.
2. The unified model (one growing invoice per active visit, retrospective invoices
   allowed, finalize closes the episode) is the target for this deployment, with the
   legacy behavior kept available behind configuration.
3. The answers to §6 are recorded, and the ticket
   (`TICKET-order-billing-episode-bill.md`) is updated with any conditions they add,
   before implementation starts.

---

## Appendix A: Technical summary (for implementers)

- Root cause: `AbstractDefaultOrderBillingStrategy.createBill()` always executes
  `new Bill()` with one line item; its dedupe (`getBillLineItemByOrder`) is scoped per
  order, never per visit. Path: JMS `OrderBillingEventListener` → strategy chain →
  `createBillIfAbsent` → `createBill`.
- Proposed: gate on new global property `billing.episodeBillingMode`
  (`order` default / `visit` opt-in), then append to the visit's PENDING bill when the
  encounter's visit is **active** (`stopDatetime == null`); otherwise create a new
  bill linked to that visit. Per-order dedupe retained in both modes.
- Current visit guardrails are thin: `BillResource.assignActiveVisit()` auto-links only
  when exactly one active visit exists; `BillValidator` checks existence and patient
  match only, never activity; the order strategy applies no visit checks. Closed-bill
  immutability is already enforced (`ImmutableBillInterceptor` +
  `BillValidator.validateLineItemsNotModified`).
- Evidence: stambrose visits 56314 / 56322 — multiple PENDING bills created
  same-second, one line item each, order-linked; 1,766/1,809 pending bills unlinked.
