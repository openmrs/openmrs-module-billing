/*
 * This Source Code Form is subject to the terms of the Mozilla Public License,
 * v. 2.0. If a copy of the MPL was not distributed with this file, You can
 * obtain one at http://mozilla.org/MPL/2.0/. OpenMRS is also distributed under
 * the terms of the Healthcare Disclaimer located at http://openmrs.org/license.
 *
 * Copyright (C) OpenMRS Inc. OpenMRS is a registered trademark and the OpenMRS
 * graphic logo is a trademark of OpenMRS Inc.
 */
package org.openmrs.module.billing.api;

import org.openmrs.Patient;
import org.openmrs.Provider;
import org.openmrs.Visit;
import org.openmrs.module.billing.api.billing.BillingResult;
import org.openmrs.module.billing.api.model.Bill;
import org.openmrs.module.billing.api.model.BillLineItem;
import org.openmrs.module.billing.api.model.CashPoint;

/**
 * Resolves (or creates) the bill a new charge belongs to, so that manual and automatic charge
 * generation share one consolidation path.
 * <p>
 * Behavior is governed by the {@code billing.episodeBillingMode} global property (see
 * {@link org.openmrs.module.billing.ModuleSettings}). In the default "visit" mode, charges whose
 * clinical context belongs to an <strong>active</strong> visit are appended to that visit's open
 * PENDING bill — one consolidated invoice per visit. Charges on closed visits (retrospective
 * billing), charges without a visit, and the legacy "order" mode all create a new bill. A closed
 * episode's bill is never appended to: a posted or paid bill may already be issued, so appending to
 * it is forbidden regardless of mode.
 */
public interface ChargeResolutionService {
	
	/**
	 * Finds the patient's most recent open PENDING bill for the given visit. If several are open
	 * (historical fragmentation), the most recently created one is returned and a warning is logged —
	 * legacy duplicates are collapsed over time by episode finalization, not merged.
	 *
	 * @param patient the bill's patient, never null
	 * @param visit the visit to scope the lookup to, never null
	 * @return the most recent open PENDING bill for the visit, or null when none exists
	 */
	Bill findOpenPendingBill(Patient patient, Visit visit);
	
	/**
	 * Whether consolidated episode billing applies to a charge with this visit context: the
	 * {@code billing.episodeBillingMode} global property must be "visit" and the visit must be active.
	 * When false, callers keep their legacy behavior (a new bill per charge).
	 *
	 * @param chargeVisit the visit associated with the charge's clinical context, may be null
	 * @return true when a charge with this context should be appended to an open episode bill
	 */
	boolean isEpisodeConsolidationEligible(Visit chargeVisit);
	
	/**
	 * Appends the billing item to the episode-appropriate bill: the visit's open PENDING bill when the
	 * billing mode is "visit" and the charge's visit is active, otherwise a newly created bill linked
	 * to the given visit (which may be closed — retrospective billing). The whole
	 * find-or-create-and-append operation is atomic per patient: concurrent charges for the same
	 * patient are serialized so they cannot create duplicate open bills.
	 *
	 * @param patient the charge's patient, never null
	 * @param chargeVisit the visit associated with the charge's clinical context, may be null
	 * @param lineItem the billing item to add, never null and not yet attached to a bill
	 * @param cashier the provider to record on a newly created bill, never null
	 * @param cashPoint the cash point to record on a newly created bill, never null
	 * @return {@code BillingResult.created} with the new bill when one was created,
	 *         {@code BillingResult.updated} with the existing bill when the item was appended to it
	 */
	BillingResult appendChargeToEpisodeBill(Patient patient, Visit chargeVisit, BillLineItem lineItem, Provider cashier,
	        CashPoint cashPoint);
}
