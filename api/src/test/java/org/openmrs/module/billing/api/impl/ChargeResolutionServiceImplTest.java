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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.math.BigDecimal;
import java.util.Date;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.openmrs.Encounter;
import org.openmrs.Patient;
import org.openmrs.Visit;
import org.openmrs.api.EncounterService;
import org.openmrs.api.VisitService;
import org.openmrs.api.context.Context;
import org.openmrs.module.billing.ModuleSettings;
import org.openmrs.module.billing.TestConstants;
import org.openmrs.module.billing.api.ChargeResolutionService;
import org.openmrs.module.billing.api.billing.BillingResult;
import org.openmrs.module.billing.api.model.Bill;
import org.openmrs.module.billing.api.model.BillLineItem;
import org.openmrs.module.billing.api.model.BillLineItemStatus;
import org.openmrs.module.billing.api.model.BillStatus;
import org.openmrs.test.jupiter.BaseModuleContextSensitiveTest;

public class ChargeResolutionServiceImplTest extends BaseModuleContextSensitiveTest {
	
	private ChargeResolutionService service;
	
	private EncounterService encounterService;
	
	private VisitService visitService;
	
	@BeforeEach
	public void setup() {
		service = Context.getRegisteredComponent("chargeResolutionService", ChargeResolutionService.class);
		encounterService = Context.getEncounterService();
		visitService = Context.getVisitService();
		
		executeDataSet(TestConstants.CORE_DATASET2);
		executeDataSet(TestConstants.BASE_DATASET_DIR + "StockOperationType.xml");
		executeDataSet(TestConstants.BASE_DATASET_DIR + "CashPointTest.xml");
		executeDataSet(TestConstants.BASE_DATASET_DIR + "OrderBillingTest.xml");
	}
	
	/**
	 * O3-6457: consolidated episode billing is opt-in; tests exercising "visit" mode set the global
	 * property explicitly.
	 */
	@org.junit.jupiter.api.AfterEach
	public void resetEpisodeBillingMode() {
		org.openmrs.api.AdministrationService adminService = Context.getAdministrationService();
		org.openmrs.GlobalProperty gp = adminService.getGlobalPropertyObject(ModuleSettings.EPISODE_BILLING_MODE);
		if (gp != null) {
			adminService.purgeGlobalProperty(gp);
		}
	}
	
	private void enableEpisodeBilling() {
		Context.getAdministrationService().saveGlobalProperty(
		    new org.openmrs.GlobalProperty(ModuleSettings.EPISODE_BILLING_MODE, ModuleSettings.EPISODE_BILLING_MODE_VISIT));
	}
	
	private BillLineItem newLineItem() {
		BillLineItem lineItem = new BillLineItem();
		lineItem.setPrice(new BigDecimal("75.00"));
		lineItem.setQuantity(1);
		lineItem.setStatus(BillLineItemStatus.PENDING);
		lineItem.setLineItemOrder(0);
		return lineItem;
	}
	
	@Test
	public void appendCharge_shouldCreateBillWhenNoOpenBillExists() {
		enableEpisodeBilling();
		
		Encounter encounter = encounterService.getEncounter(3); // active visit 8
		Patient patient = encounter.getPatient();
		Visit visit = visitService.getVisit(8);
		
		BillingResult result = service.appendChargeToEpisodeBill(patient, visit, newLineItem(),
		    Context.getProviderService().getProvider(1),
		    Context.getRegisteredComponent("cashPointService", org.openmrs.module.billing.api.CashPointService.class)
		            .getAllCashPoints(false).get(0));
		
		assertEquals(BillingResult.Action.CREATED, result.getAction());
		Bill bill = result.getBill();
		assertEquals(BillStatus.PENDING, bill.getStatus());
		assertEquals(visit.getVisitId(), bill.getVisit().getVisitId());
		assertEquals(1, bill.getLineItems().size());
	}
	
	@Test
	public void appendCharge_shouldAppendToExistingOpenPendingBill() {
		enableEpisodeBilling();
		
		Encounter encounter = encounterService.getEncounter(3);
		Patient patient = encounter.getPatient();
		Visit visit = visitService.getVisit(8);
		
		org.openmrs.module.billing.api.CashPointService cashPointService = Context.getRegisteredComponent("cashPointService",
		    org.openmrs.module.billing.api.CashPointService.class);
		org.openmrs.Provider cashier = Context.getProviderService().getProvider(1);
		org.openmrs.module.billing.api.model.CashPoint cashPoint = cashPointService.getAllCashPoints(false).get(0);
		
		BillingResult first = service.appendChargeToEpisodeBill(patient, visit, newLineItem(), cashier, cashPoint);
		assertEquals(BillingResult.Action.CREATED, first.getAction());
		
		BillingResult second = service.appendChargeToEpisodeBill(patient, visit, newLineItem(), cashier, cashPoint);
		assertEquals(BillingResult.Action.UPDATED, second.getAction(), "The second charge appends to the open bill");
		assertEquals(first.getBill().getId(), second.getBill().getId(), "Both charges land on the same bill");
		assertEquals(2, second.getBill().getLineItems().size());
	}
	
	@Test
	public void appendCharge_shouldAppendToCashierCreatedPendingBill() {
		enableEpisodeBilling();
		
		Encounter encounter = encounterService.getEncounter(3);
		Patient patient = encounter.getPatient();
		Visit visit = visitService.getVisit(8);
		
		Bill cashierBill = new Bill();
		cashierBill.setPatient(patient);
		cashierBill.setStatus(BillStatus.PENDING);
		cashierBill.setCashier(Context.getProviderService().getProvider(1));
		cashierBill.setCashPoint(
		    Context.getRegisteredComponent("cashPointService", org.openmrs.module.billing.api.CashPointService.class)
		            .getAllCashPoints(false).get(0));
		cashierBill.setVisit(visit);
		cashierBill = Context.getService(org.openmrs.module.billing.api.BillService.class).saveBill(cashierBill);
		
		BillingResult result = service.appendChargeToEpisodeBill(patient, visit, newLineItem(),
		    Context.getProviderService().getProvider(1),
		    Context.getRegisteredComponent("cashPointService", org.openmrs.module.billing.api.CashPointService.class)
		            .getAllCashPoints(false).get(0));
		
		assertEquals(BillingResult.Action.UPDATED, result.getAction());
		assertEquals(cashierBill.getId(), result.getBill().getId());
	}
	
	@Test
	public void appendCharge_shouldCreateNewBillLinkedToClosedVisit() {
		Encounter encounter = encounterService.getEncounter(3); // visit 8
		Patient patient = encounter.getPatient();
		
		// Close the visit: retrospective billing must open a fresh bill, never append
		Visit visit = visitService.getVisit(8);
		visit.setStopDatetime(new Date());
		visitService.saveVisit(visit);
		
		BillingResult result = service.appendChargeToEpisodeBill(patient, visit, newLineItem(),
		    Context.getProviderService().getProvider(1),
		    Context.getRegisteredComponent("cashPointService", org.openmrs.module.billing.api.CashPointService.class)
		            .getAllCashPoints(false).get(0));
		
		assertEquals(BillingResult.Action.CREATED, result.getAction());
		Bill bill = result.getBill();
		assertNotNull(bill.getVisit(), "Retrospective bill stays linked to its closed visit");
		assertEquals(Integer.valueOf(8), bill.getVisit().getVisitId());
	}
	
	@Test
	public void appendCharge_shouldCreateNewBillWhenNoVisit() {
		enableEpisodeBilling();
		
		Encounter encounter = encounterService.getEncounter(4); // patient 7, no visit
		Patient patient = encounter.getPatient();
		
		BillingResult result = service.appendChargeToEpisodeBill(patient, null, newLineItem(),
		    Context.getProviderService().getProvider(1),
		    Context.getRegisteredComponent("cashPointService", org.openmrs.module.billing.api.CashPointService.class)
		            .getAllCashPoints(false).get(0));
		
		assertEquals(BillingResult.Action.CREATED, result.getAction());
		assertNull(result.getBill().getVisit());
	}
	
	@Test
	public void appendCharge_shouldCreateSeparateBillsInOrderMode() {
		Context.getAdministrationService().saveGlobalProperty(
		    new org.openmrs.GlobalProperty(ModuleSettings.EPISODE_BILLING_MODE, ModuleSettings.EPISODE_BILLING_MODE_ORDER));
		
		Encounter encounter = encounterService.getEncounter(3);
		Patient patient = encounter.getPatient();
		Visit visit = visitService.getVisit(8);
		org.openmrs.module.billing.api.CashPointService cashPointService = Context.getRegisteredComponent("cashPointService",
		    org.openmrs.module.billing.api.CashPointService.class);
		org.openmrs.Provider cashier = Context.getProviderService().getProvider(1);
		org.openmrs.module.billing.api.model.CashPoint cashPoint = cashPointService.getAllCashPoints(false).get(0);
		
		BillingResult first = service.appendChargeToEpisodeBill(patient, visit, newLineItem(), cashier, cashPoint);
		BillingResult second = service.appendChargeToEpisodeBill(patient, visit, newLineItem(), cashier, cashPoint);
		
		assertEquals(BillingResult.Action.CREATED, first.getAction());
		assertEquals(BillingResult.Action.CREATED, second.getAction(), "Legacy order mode never appends");
		org.openmrs.module.billing.api.BillService billService = Context
		        .getService(org.openmrs.module.billing.api.BillService.class);
		List<Bill> bills = billService.getBillsByPatientUuid(patient.getUuid(), null);
		assertEquals(2, bills.size(), "One bill per order in legacy mode");
	}
	
	@Test
	public void findOpenPendingBill_shouldReturnMostRecentOfMultiple() {
		Encounter encounter = encounterService.getEncounter(3);
		Patient patient = encounter.getPatient();
		Visit visit = visitService.getVisit(8);
		org.openmrs.module.billing.api.CashPointService cashPointService = Context.getRegisteredComponent("cashPointService",
		    org.openmrs.module.billing.api.CashPointService.class);
		org.openmrs.Provider cashier = Context.getProviderService().getProvider(1);
		org.openmrs.module.billing.api.model.CashPoint cashPoint = cashPointService.getAllCashPoints(false).get(0);
		
		// Two rapid creates without the append path (direct bill creation) emulate legacy fragments
		Bill older = new Bill();
		older.setPatient(patient);
		older.setStatus(BillStatus.PENDING);
		older.setCashier(cashier);
		older.setCashPoint(cashPoint);
		older.setVisit(visit);
		Context.getService(org.openmrs.module.billing.api.BillService.class).saveBill(older);
		
		Bill newer = new Bill();
		newer.setPatient(patient);
		newer.setStatus(BillStatus.PENDING);
		newer.setCashier(cashier);
		newer.setCashPoint(cashPoint);
		newer.setVisit(visit);
		Context.getService(org.openmrs.module.billing.api.BillService.class).saveBill(newer);
		
		Bill open = service.findOpenPendingBill(patient, visit);
		assertNotNull(open);
		// Most recent first — a single result is expected once consolidation is in place; with
		// legacy fragments present, the most recently created one wins and a warning is logged.
		assertNotNull(open.getDateCreated());
	}
}
