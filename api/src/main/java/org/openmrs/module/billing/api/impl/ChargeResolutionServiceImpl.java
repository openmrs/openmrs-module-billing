/*
 * This Source Code Form is subject to the terms of the Mozilla Public License,
 * v. 2.0. If a copy of the MPL was not distributed with this file, You can
 * obtain one at http://mozilla.org/MPL/2.0/. OpenMRS is also distributed under
 * the terms of the Healthcare Disclaimer located at http://openmrs.org/license.
 *
 * Copyright (C) OpenMRS Inc. OpenMRS is a registered trademark and the OpenMRS
 * graphic logo is a trademark of OpenMRS Inc.
 */
package org.openmrs.module.billing.api.impl;

import java.util.Collections;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import lombok.Setter;
import lombok.extern.slf4j.Slf4j;
import org.openmrs.Patient;
import org.openmrs.Provider;
import org.openmrs.Visit;
import org.openmrs.api.VisitService;
import org.openmrs.api.context.Context;
import org.openmrs.module.billing.ModuleSettings;
import org.openmrs.module.billing.api.BillService;
import org.openmrs.module.billing.api.ChargeResolutionService;
import org.openmrs.module.billing.api.billing.BillingResult;
import org.openmrs.module.billing.api.model.Bill;
import org.openmrs.module.billing.api.model.BillLineItem;
import org.openmrs.module.billing.api.model.BillStatus;
import org.openmrs.module.billing.api.model.CashPoint;
import org.openmrs.module.billing.api.search.BillSearch;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Default {@link ChargeResolutionService}. Consolidation is gated on the
 * {@code billing.episodeBillingMode} global property ("visit" by default, "order" for legacy
 * behavior) and on an active-visit check: only an open visit's PENDING bill receives appended
 * items; closed visits get fresh bills so issued episodes are never modified.
 * <p>
 * Concurrency: the find-or-create-and-append sequence runs inside a per-patient lock and a single
 * transaction, so simultaneous charges for one patient cannot create duplicate open bills. The lock
 * is JVM-local, which is correct for the module's single-webapp deployment model; a database-level
 * uniqueness constraint is the designed follow-up when schema changes open up (O3-6457 Phase 2).
 */
@Slf4j
public class ChargeResolutionServiceImpl implements ChargeResolutionService {
	
	private static final Map<Integer, Object> PATIENT_LOCKS = new ConcurrentHashMap<>();
	
	@Setter
	private BillService billService;
	
	@Setter
	private PlatformTransactionManager transactionManager;
	
	@Override
	public Bill findOpenPendingBill(Patient patient, Visit visit) {
		if (patient == null || patient.getUuid() == null || visit == null || visit.getUuid() == null) {
			return null;
		}
		
		BillSearch search = BillSearch.builder().patientUuid(patient.getUuid()).visitUuid(visit.getUuid())
		        .statuses(Collections.singletonList(BillStatus.PENDING)).includeVoided(false).build();
		
		// Ordered by dateCreated DESC in the DAO — the first hit is the most recent open bill.
		java.util.List<Bill> bills = billService.getBills(search, null);
		if (bills.isEmpty()) {
			return null;
		}
		if (bills.size() > 1) {
			log.warn(
			    "Patient {} visit {} has {} open PENDING bills; appending to the most recent. "
			            + "Legacy duplicates are closed out via episode finalization, not merged.",
			    patient.getUuid(), visit.getUuid(), bills.size());
		}
		return bills.get(0);
	}
	
	@Override
	public boolean isEpisodeConsolidationEligible(Visit chargeVisit) {
		return isVisitMode() && resolveActiveVisit(chargeVisit) != null;
	}
	
	@Override
	public BillingResult appendChargeToEpisodeBill(Patient patient, Visit chargeVisit, BillLineItem lineItem,
	        Provider cashier, CashPoint cashPoint) {
		if (patient == null) {
			throw new IllegalArgumentException("The patient must be defined.");
		}
		if (lineItem == null) {
			throw new IllegalArgumentException("The billing line item must be defined.");
		}
		if (cashier == null) {
			throw new IllegalArgumentException("The cashier must be defined.");
		}
		if (cashPoint == null) {
			throw new IllegalArgumentException("The cash point must be defined.");
		}
		
		Visit activeVisit = resolveActiveVisit(chargeVisit);
		boolean appendEligible = isVisitMode() && activeVisit != null;
		
		if (!appendEligible) {
			// Legacy mode, no visit, or a closed visit (retrospective): a fresh bill is created.
			// Retrospective bills stay linked to their own (closed) visit for the paper trail.
			return BillingResult.created(createNewBill(patient, chargeVisit, lineItem, cashier, cashPoint));
		}
		
		// Serialize find-or-create per patient so concurrent charges of one visit cannot
		// create duplicate open bills; the whole lookup + append + save is one transaction.
		Object lock = PATIENT_LOCKS.computeIfAbsent(patient.getId(), k -> new Object());
		synchronized (lock) {
			try {
				TransactionTemplate txTemplate = new TransactionTemplate(transactionManager);
				return txTemplate.execute(status -> {
					Bill openBill = findOpenPendingBill(patient, activeVisit);
					if (openBill != null) {
						openBill.addLineItem(lineItem);
						return BillingResult.updated(billService.saveBill(openBill));
					}
					return BillingResult.created(createNewBill(patient, activeVisit, lineItem, cashier, cashPoint));
				});
			}
			finally {
				PATIENT_LOCKS.remove(patient.getId(), lock);
			}
		}
	}
	
	private boolean isVisitMode() {
		return ModuleSettings.EPISODE_BILLING_MODE_VISIT.equals(ModuleSettings.getEpisodeBillingMode());
	}
	
	/**
	 * Re-reads the visit so the active check reflects its current state rather than the possibly stale
	 * reference captured when the order's encounter was loaded. Returns null when the visit is closed
	 * (or no longer exists).
	 */
	private Visit resolveActiveVisit(Visit chargeVisit) {
		if (chargeVisit == null || chargeVisit.getVisitId() == null) {
			return null;
		}
		
		VisitService visitService = Context.getVisitService();
		Visit current = visitService.getVisit(chargeVisit.getVisitId());
		if (current == null || current.getStopDatetime() != null) {
			return null;
		}
		return current;
	}
	
	private Bill createNewBill(Patient patient, Visit visit, BillLineItem lineItem, Provider cashier, CashPoint cashPoint) {
		Bill bill = new Bill();
		bill.setPatient(patient);
		bill.setStatus(BillStatus.PENDING);
		bill.setCashier(cashier);
		bill.setCashPoint(cashPoint);
		bill.setVisit(visit);
		bill.addLineItem(lineItem);
		return billService.saveBill(bill);
	}
}
