/*
 * This Source Code Form is subject to the terms of the Mozilla Public License,
 * v. 2.0. If a copy of the MPL was not distributed with this file, You can
 * obtain one at http://mozilla.org/MPL/2.0/. OpenMRS is also distributed under
 * the terms of the Healthcare Disclaimer located at http://openmrs.org/license.
 *
 * Copyright (C) OpenMRS Inc. OpenMRS is a registered trademark and the OpenMRS
 * graphic logo is a trademark of OpenMRS Inc.
 */
package org.openmrs.module.billing.api.billing;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.util.Date;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.openmrs.Concept;
import org.openmrs.Drug;
import org.openmrs.DrugOrder;
import org.openmrs.Encounter;
import org.openmrs.GlobalProperty;
import org.openmrs.Order;
import org.openmrs.Patient;
import org.openmrs.TestOrder;
import org.openmrs.Visit;
import org.openmrs.api.ConceptService;
import org.openmrs.api.EncounterService;
import org.openmrs.api.OrderService;
import org.openmrs.api.VisitService;
import org.openmrs.api.context.Context;
import org.openmrs.api.context.UserContext;
import org.openmrs.module.billing.ModuleSettings;
import org.openmrs.module.billing.TestConstants;
import org.openmrs.module.billing.api.BillLineItemService;
import org.openmrs.module.billing.api.BillService;
import org.openmrs.module.billing.api.model.Bill;
import org.openmrs.module.billing.api.model.BillLineItem;
import org.openmrs.module.billing.api.model.BillLineItemStatus;
import org.openmrs.module.billing.api.model.BillStatus;
import org.openmrs.module.billing.api.model.CashPoint;
import org.openmrs.test.jupiter.BaseModuleContextSensitiveTest;

public class OrderBillingEventListenerTest extends BaseModuleContextSensitiveTest {
	
	private BillService billService;
	
	private BillLineItemService lineItemService;
	
	private OrderService orderService;
	
	private ConceptService conceptService;
	
	private EncounterService encounterService;
	
	private OrderBillingEventListener listener;
	
	@BeforeEach
	public void setup() {
		billService = Context.getService(BillService.class);
		lineItemService = Context.getService(BillLineItemService.class);
		orderService = Context.getOrderService();
		conceptService = Context.getConceptService();
		encounterService = Context.getEncounterService();
		listener = Context.getRegisteredComponent("orderBillingEventListener", OrderBillingEventListener.class);
		
		executeDataSet(TestConstants.CORE_DATASET2);
		executeDataSet(TestConstants.BASE_DATASET_DIR + "StockOperationType.xml");
		executeDataSet(TestConstants.BASE_DATASET_DIR + "CashPointTest.xml");
		executeDataSet(TestConstants.BASE_DATASET_DIR + "OrderBillingTest.xml");
	}
	
	@Test
	public void shouldCreateBillWhenTestOrderIsSaved() {
		Concept testConcept = conceptService.getConcept(5497);
		Encounter encounter = encounterService.getEncounter(3);
		Patient patient = encounter.getPatient();
		
		// 1. Save a test order
		Order savedOrder = saveNewTestOrder(patient, testConcept, encounter);
		
		// 2. Process through the billing pipeline
		listener.processOrder(savedOrder);
		Context.flushSession();
		
		// 3. Verify a bill was created
		List<Bill> bills = billService.getBillsByPatientUuid(patient.getUuid(), null);
		assertNotNull(bills);
		assertFalse(bills.isEmpty(), "A bill should have been created for the patient");
		
		Bill bill = bills.get(0);
		assertEquals(BillStatus.PENDING, bill.getStatus());
		assertEquals(patient.getId(), bill.getPatient().getId());
		
		// 4. Verify the line item
		assertFalse(bill.getLineItems().isEmpty());
		BillLineItem lineItem = bill.getLineItems().get(0);
		assertNotNull(lineItem.getBillableService());
		assertEquals(BillLineItemStatus.PENDING, lineItem.getStatus());
		assertEquals(1, lineItem.getQuantity());
		assertEquals(new BigDecimal("75.00"), lineItem.getPrice());
		assertEquals(savedOrder.getId(), lineItem.getOrder().getId());
	}
	
	@Test
	public void shouldNotCreateBillWhenNoBillableServiceMatchesConcept() {
		Concept unmappedConcept = conceptService.getConcept(5089);
		Encounter encounter = encounterService.getEncounter(3);
		Patient patient = encounter.getPatient();
		
		Order savedOrder = saveNewTestOrder(patient, unmappedConcept, encounter);
		
		listener.processOrder(savedOrder);
		Context.flushSession();
		
		List<Bill> bills = billService.getBillsByPatientUuid(patient.getUuid(), null);
		assertTrue(bills == null || bills.isEmpty(),
		    "No bill should be created when no billable service matches the concept");
	}
	
	@Test
	public void shouldVoidLineItemWhenOrderIsDiscontinued() {
		Concept testConcept = conceptService.getConcept(5497);
		Encounter encounter = encounterService.getEncounter(3);
		Patient patient = encounter.getPatient();
		
		// 1. Save and bill the original order
		Order originalOrder = saveNewTestOrder(patient, testConcept, encounter);
		listener.processOrder(originalOrder);
		Context.flushSession();
		
		List<Bill> bills = billService.getBillsByPatientUuid(patient.getUuid(), null);
		assertFalse(bills.isEmpty());
		BillLineItem originalLineItem = bills.get(0).getLineItems().get(0);
		assertFalse(originalLineItem.getVoided());
		
		// 2. Discontinue the order
		TestOrder discontinueOrder = new TestOrder();
		discontinueOrder.setPatient(patient);
		discontinueOrder.setConcept(testConcept);
		discontinueOrder.setEncounter(encounter);
		discontinueOrder.setOrderer(Context.getProviderService().getProvider(1));
		discontinueOrder.setCareSetting(orderService.getCareSetting(1));
		discontinueOrder.setOrderType(orderService.getOrderType(2));
		discontinueOrder.setAction(Order.Action.DISCONTINUE);
		discontinueOrder.setPreviousOrder(originalOrder);
		discontinueOrder.setDateActivated(new Date());
		
		Order savedDiscontinue = orderService.saveOrder(discontinueOrder, null);
		Context.flushSession();
		
		// 3. Process the DISCONTINUE order
		listener.processOrder(savedDiscontinue);
		Context.flushSession();
		Context.clearSession();
		
		// 4. Verify the original line item is voided
		BillLineItem reloaded = lineItemService.getBillLineItemByUuid(originalLineItem.getUuid());
		assertNotNull(reloaded);
		assertTrue(reloaded.getVoided(), "Line item should be voided after order is discontinued");
		assertEquals("Order discontinued", reloaded.getVoidReason());
	}
	
	@Test
	public void shouldVoidOldAndCreateNewLineItemWhenOrderIsRevised() {
		Concept testConcept = conceptService.getConcept(5497);
		Encounter encounter = encounterService.getEncounter(3);
		Patient patient = encounter.getPatient();
		
		// 1. Save and bill the original order
		Order originalOrder = saveNewTestOrder(patient, testConcept, encounter);
		listener.processOrder(originalOrder);
		Context.flushSession();
		
		List<Bill> bills = billService.getBillsByPatientUuid(patient.getUuid(), null);
		assertFalse(bills.isEmpty());
		String originalLineItemUuid = bills.get(0).getLineItems().get(0).getUuid();
		
		// 2. Revise the order
		TestOrder reviseOrder = new TestOrder();
		reviseOrder.setPatient(patient);
		reviseOrder.setConcept(testConcept);
		reviseOrder.setEncounter(encounter);
		reviseOrder.setOrderer(Context.getProviderService().getProvider(1));
		reviseOrder.setCareSetting(orderService.getCareSetting(1));
		reviseOrder.setOrderType(orderService.getOrderType(2));
		reviseOrder.setAction(Order.Action.REVISE);
		reviseOrder.setPreviousOrder(originalOrder);
		reviseOrder.setDateActivated(new Date());
		
		Order savedRevise = orderService.saveOrder(reviseOrder, null);
		Context.flushSession();
		
		// 3. Process the REVISE order
		listener.processOrder(savedRevise);
		Context.flushSession();
		Context.clearSession();
		
		// 4. Verify the original line item is voided
		BillLineItem voidedLineItem = lineItemService.getBillLineItemByUuid(originalLineItemUuid);
		assertNotNull(voidedLineItem);
		assertTrue(voidedLineItem.getVoided(), "Original line item should be voided after revision");
		assertEquals("Order revised", voidedLineItem.getVoidReason());
		
		// 5. Verify a new bill was created with a new line item
		List<Bill> updatedBills = billService.getBillsByPatientUuid(patient.getUuid(), null);
		assertTrue(updatedBills.size() >= 2, "A new bill should be created for the revised order");
		
		Bill newBill = updatedBills.stream().filter(b -> !b.getId().equals(bills.get(0).getId())).findFirst().orElse(null);
		assertNotNull(newBill);
		assertFalse(newBill.getLineItems().isEmpty());
		
		BillLineItem newLineItem = newBill.getLineItems().get(0);
		assertFalse(newLineItem.getVoided());
		assertEquals(savedRevise.getId(), newLineItem.getOrder().getId());
		assertEquals(new BigDecimal("75.00"), newLineItem.getPrice());
	}
	
	@Test
	public void shouldHandleDiscontinueGracefullyWhenNoOriginalBillExists() {
		Concept testConcept = conceptService.getConcept(5497);
		Encounter encounter = encounterService.getEncounter(3);
		Patient patient = encounter.getPatient();
		
		// Save a NEW order but do NOT process it through billing
		Order originalOrder = saveNewTestOrder(patient, testConcept, encounter);
		
		TestOrder discontinueOrder = new TestOrder();
		discontinueOrder.setPatient(patient);
		discontinueOrder.setConcept(testConcept);
		discontinueOrder.setEncounter(encounter);
		discontinueOrder.setOrderer(Context.getProviderService().getProvider(1));
		discontinueOrder.setCareSetting(orderService.getCareSetting(1));
		discontinueOrder.setOrderType(orderService.getOrderType(2));
		discontinueOrder.setAction(Order.Action.DISCONTINUE);
		discontinueOrder.setPreviousOrder(originalOrder);
		discontinueOrder.setDateActivated(new Date());
		
		Order savedDiscontinue = orderService.saveOrder(discontinueOrder, null);
		Context.flushSession();
		
		// Should not throw — just log a warning
		listener.processOrder(savedDiscontinue);
		Context.flushSession();
		
		List<Bill> bills = billService.getBillsByPatientUuid(patient.getUuid(), null);
		assertTrue(bills == null || bills.isEmpty(), "No bill should exist");
	}
	
	@Test
	public void strategyLookup_shouldFindRegisteredStrategies() {
		List<OrderBillingStrategy> strategies = Context.getRegisteredComponents(OrderBillingStrategy.class);
		assertNotNull(strategies);
		assertFalse(strategies.isEmpty());
		
		boolean hasDrugStrategy = false;
		boolean hasTestStrategy = false;
		for (OrderBillingStrategy strategy : strategies) {
			if (strategy.getClass().getSimpleName().equals("DrugOrderBillingStrategy")) {
				hasDrugStrategy = true;
			}
			if (strategy.getClass().getSimpleName().equals("TestOrderBillingStrategy")) {
				hasTestStrategy = true;
			}
		}
		assertTrue(hasDrugStrategy, "DrugOrderBillingStrategy should be registered");
		assertTrue(hasTestStrategy, "TestOrderBillingStrategy should be registered");
	}
	
	@Test
	public void shouldCreateBillWhenDrugOrderIsSaved() {
		Encounter encounter = encounterService.getEncounter(3);
		Patient patient = encounter.getPatient();
		Drug drug = Context.getConceptService().getDrug(2); // Triomune-30, linked to stock_item_id=100
		
		DrugOrder drugOrder = new DrugOrder();
		drugOrder.setPatient(patient);
		drugOrder.setDrug(drug);
		drugOrder.setConcept(drug.getConcept());
		drugOrder.setEncounter(encounter);
		drugOrder.setOrderer(Context.getProviderService().getProvider(1));
		drugOrder.setCareSetting(orderService.getCareSetting(1));
		drugOrder.setOrderType(orderService.getOrderType(1));
		drugOrder.setDateActivated(new Date());
		drugOrder.setQuantity(5.0);
		drugOrder.setQuantityUnits(conceptService.getConcept(51));
		drugOrder.setDose(1.0);
		drugOrder.setDoseUnits(conceptService.getConcept(51));
		drugOrder.setRoute(conceptService.getConcept(22));
		drugOrder.setFrequency(orderService.getOrderFrequency(1));
		drugOrder.setDosingType(org.openmrs.SimpleDosingInstructions.class);
		drugOrder.setNumRefills(0);
		
		Order savedOrder = orderService.saveOrder(drugOrder, null);
		assertNotNull(savedOrder.getId());
		Context.flushSession();
		
		listener.processOrder(savedOrder);
		Context.flushSession();
		
		List<Bill> bills = billService.getBillsByPatientUuid(patient.getUuid(), null);
		assertNotNull(bills);
		assertFalse(bills.isEmpty(), "A bill should have been created for the drug order");
		
		Bill bill = bills.get(0);
		assertEquals(BillStatus.PENDING, bill.getStatus());
		
		BillLineItem lineItem = bill.getLineItems().get(0);
		assertNotNull(lineItem.getItem(), "Line item should reference a stock item");
		assertEquals(BillLineItemStatus.PENDING, lineItem.getStatus());
		assertEquals(5, lineItem.getQuantity());
		assertEquals(new BigDecimal("150.00"), lineItem.getPrice());
		assertEquals(savedOrder.getId(), lineItem.getOrder().getId());
	}
	
	@Test
	public void shouldNotCreateBillForDrugOrderWhenNoStockItemExists() {
		Encounter encounter = encounterService.getEncounter(3);
		Patient patient = encounter.getPatient();
		Drug drug = Context.getConceptService().getDrug(3); // Aspirin — no stock item in test data
		
		DrugOrder drugOrder = new DrugOrder();
		drugOrder.setPatient(patient);
		drugOrder.setDrug(drug);
		drugOrder.setConcept(drug.getConcept());
		drugOrder.setEncounter(encounter);
		drugOrder.setOrderer(Context.getProviderService().getProvider(1));
		drugOrder.setCareSetting(orderService.getCareSetting(2));
		drugOrder.setOrderType(orderService.getOrderType(1));
		drugOrder.setDateActivated(new Date());
		drugOrder.setQuantity(2.0);
		drugOrder.setQuantityUnits(conceptService.getConcept(51));
		drugOrder.setDose(1.0);
		drugOrder.setDoseUnits(conceptService.getConcept(51));
		drugOrder.setRoute(conceptService.getConcept(22));
		drugOrder.setFrequency(orderService.getOrderFrequency(1));
		drugOrder.setDosingType(org.openmrs.SimpleDosingInstructions.class);
		drugOrder.setNumRefills(0);
		
		Order savedOrder = orderService.saveOrder(drugOrder, null);
		Context.flushSession();
		
		listener.processOrder(savedOrder);
		Context.flushSession();
		
		List<Bill> bills = billService.getBillsByPatientUuid(patient.getUuid(), null);
		assertTrue(bills == null || bills.isEmpty(), "No bill should be created when no stock item matches the drug");
	}
	
	@Test
	public void shouldNotCreateDuplicateBillForSameOrder() {
		Concept testConcept = conceptService.getConcept(5497);
		Encounter encounter = encounterService.getEncounter(3);
		Patient patient = encounter.getPatient();
		
		Order savedOrder = saveNewTestOrder(patient, testConcept, encounter);
		
		// Process the same order twice
		listener.processOrder(savedOrder);
		Context.flushSession();
		listener.processOrder(savedOrder);
		Context.flushSession();
		
		List<Bill> bills = billService.getBillsByPatientUuid(patient.getUuid(), null);
		assertNotNull(bills);
		assertEquals(1, bills.size(), "Only one bill should exist — second call should be idempotent");
	}
	
	// O3-6457 Stage 1: consolidated episode billing
	
	@Test
	public void shouldConsolidateMultipleOrdersIntoOneBillForSameVisit() {
		enableEpisodeBilling();
		
		Concept testConcept = conceptService.getConcept(5497);
		Encounter encounter = encounterService.getEncounter(3); // linked to active visit 8
		Patient patient = encounter.getPatient();
		
		Order firstOrder = saveNewTestOrder(patient, testConcept, encounter);
		listener.processOrder(firstOrder);
		Context.flushSession();
		
		Order secondOrder = saveNewTestOrder(patient, testConcept, encounter);
		listener.processOrder(secondOrder);
		Context.flushSession();
		
		List<Bill> bills = billService.getBillsByPatientUuid(patient.getUuid(), null);
		assertEquals(1, bills.size(), "Both orders of one active visit should land on a single bill");
		
		Bill bill = bills.get(0);
		assertEquals(BillStatus.PENDING, bill.getStatus());
		List<BillLineItem> activeItems = bill.getLineItems().stream().filter(item -> !item.getVoided())
		        .collect(Collectors.toList());
		assertEquals(2, activeItems.size(), "One billing item per order on the consolidated bill");
		assertEquals(firstOrder.getId(), activeItems.get(0).getOrder().getId());
		assertEquals(secondOrder.getId(), activeItems.get(1).getOrder().getId());
	}
	
	@Test
	public void shouldCreateSeparateBillsWhenEpisodeBillingModeIsOrder() {
		Context.getAdministrationService().saveGlobalProperty(
		    new GlobalProperty(ModuleSettings.EPISODE_BILLING_MODE, ModuleSettings.EPISODE_BILLING_MODE_ORDER));
		
		Concept testConcept = conceptService.getConcept(5497);
		Encounter encounter = encounterService.getEncounter(3);
		Patient patient = encounter.getPatient();
		
		Order firstOrder = saveNewTestOrder(patient, testConcept, encounter);
		listener.processOrder(firstOrder);
		Context.flushSession();
		
		Order secondOrder = saveNewTestOrder(patient, testConcept, encounter);
		listener.processOrder(secondOrder);
		Context.flushSession();
		
		List<Bill> bills = billService.getBillsByPatientUuid(patient.getUuid(), null);
		assertEquals(2, bills.size(), "Legacy 'order' mode creates one bill per order");
		for (Bill bill : bills) {
			assertEquals(1, bill.getLineItems().size(), "Each legacy bill holds exactly one line item");
		}
	}
	
	@Test
	public void shouldCreateNewBillForOrderOnClosedVisit() {
		enableEpisodeBilling();
		
		VisitService visitService = Context.getVisitService();
		Encounter encounter = encounterService.getEncounter(3); // visit 8
		Patient patient = encounter.getPatient();
		
		// Close the visit: the episode is over, so the order must open a fresh bill
		Visit visit = visitService.getVisit(8);
		visit.setStopDatetime(new Date());
		visitService.saveVisit(visit);
		
		Concept testConcept = conceptService.getConcept(5497);
		Order order = saveNewTestOrder(patient, testConcept, encounter);
		listener.processOrder(order);
		Context.flushSession();
		
		List<Bill> bills = billService.getBillsByPatientUuid(patient.getUuid(), null);
		assertEquals(1, bills.size(), "A retrospective order creates its own new bill");
		Bill bill = bills.get(0);
		assertEquals(BillStatus.PENDING, bill.getStatus());
		assertNotNull(bill.getVisit(), "Retrospective bill stays linked to its (closed) visit for the paper trail");
		assertEquals(Integer.valueOf(8), bill.getVisit().getVisitId());
		assertEquals(1, bill.getLineItems().size());
	}
	
	@Test
	public void shouldCreateBillWhenEncounterHasNoVisit() {
		enableEpisodeBilling();
		
		Encounter encounter = encounterService.getEncounter(4); // patient 7, no visit
		Patient patient = encounter.getPatient();
		
		Concept testConcept = conceptService.getConcept(5497);
		Order order = saveNewTestOrder(patient, testConcept, encounter);
		listener.processOrder(order);
		Context.flushSession();
		
		List<Bill> bills = billService.getBillsByPatientUuid(patient.getUuid(), null);
		assertEquals(1, bills.size(), "Orders without a visit still produce a bill");
		assertNull(bills.get(0).getVisit(), "The bill has no visit linkage, as before");
	}
	
	@Test
	public void shouldAppendToCashierCreatedPendingBillForSameVisit() {
		enableEpisodeBilling();
		
		VisitService visitService = Context.getVisitService();
		Encounter encounter = encounterService.getEncounter(3);
		Patient patient = encounter.getPatient();
		Visit visit = visitService.getVisit(8);
		
		// A cashier-created open PENDING bill for the same visit
		Bill cashierBill = new Bill();
		cashierBill.setPatient(patient);
		cashierBill.setStatus(BillStatus.PENDING);
		cashierBill.setCashier(Context.getProviderService().getProvider(1));
		cashierBill.setCashPoint(getFirstCashPoint());
		cashierBill.setVisit(visit);
		billService.saveBill(cashierBill);
		Context.flushSession();
		
		Concept testConcept = conceptService.getConcept(5497);
		Order order = saveNewTestOrder(patient, testConcept, encounter);
		listener.processOrder(order);
		Context.flushSession();
		
		List<Bill> bills = billService.getBillsByPatientUuid(patient.getUuid(), null);
		assertEquals(1, bills.size(), "Order charges append to the visit's open cashier bill, not a new one");
		Bill bill = bills.get(0);
		assertEquals(cashierBill.getId(), bill.getId());
		assertEquals(1, bill.getLineItems().size(), "The order's billing item was appended");
		assertEquals(order.getId(), bill.getLineItems().get(0).getOrder().getId());
	}
	
	@Test
	public void shouldNotCreateDuplicateOpenBillsWhenChargesArriveRapidly() {
		enableEpisodeBilling();
		
		Concept testConcept = conceptService.getConcept(5497);
		Encounter encounter = encounterService.getEncounter(3); // linked to active visit 8
		Patient patient = encounter.getPatient();
		
		// Simulate rapid successive charge submissions (the double-submit/retry scenario):
		// every charge after the first must be an append, never a second open bill.
		for (int i = 0; i < 3; i++) {
			Order order = saveNewTestOrder(patient, testConcept, encounter);
			org.openmrs.module.billing.api.billing.BillingResult result = listener.processOrderWithResult(order);
			Context.flushSession();
			if (i == 0) {
				assertEquals(org.openmrs.module.billing.api.billing.BillingResult.Action.CREATED, result.getAction(),
				    "The first charge opens the episode bill");
			} else {
				assertEquals(org.openmrs.module.billing.api.billing.BillingResult.Action.UPDATED, result.getAction(),
				    "Subsequent charges append to the open bill");
			}
		}
		
		List<Bill> bills = billService.getBillsByPatientUuid(patient.getUuid(), null);
		assertEquals(1, bills.size(), "Rapid charges of one visit must not create duplicate open bills");
		Bill bill = bills.get(0);
		assertEquals(BillStatus.PENDING, bill.getStatus());
		List<BillLineItem> activeItems = bill.getLineItems().stream().filter(item -> !item.getVoided())
		        .collect(Collectors.toList());
		assertEquals(3, activeItems.size(), "All three charges ended up on the single open bill");
	}
	
	/**
	 * O3-6457: consolidated episode billing is opt-in. Tests exercising the "visit" mode set the global
	 * property explicitly; the deployed default remains the legacy "order" behavior.
	 */
	@org.junit.jupiter.api.AfterEach
	public void resetEpisodeBillingMode() {
		org.openmrs.api.AdministrationService adminService = Context.getAdministrationService();
		GlobalProperty gp = adminService.getGlobalPropertyObject(ModuleSettings.EPISODE_BILLING_MODE);
		if (gp != null) {
			adminService.purgeGlobalProperty(gp);
		}
	}
	
	private void enableEpisodeBilling() {
		Context.getAdministrationService().saveGlobalProperty(
		    new GlobalProperty(ModuleSettings.EPISODE_BILLING_MODE, ModuleSettings.EPISODE_BILLING_MODE_VISIT));
	}
	
	private CashPoint getFirstCashPoint() {
		List<CashPoint> cashPoints = Context
		        .getRegisteredComponent("cashPointService", org.openmrs.module.billing.api.CashPointService.class)
		        .getAllCashPoints(false);
		assertFalse(cashPoints.isEmpty(), "Test data must contain at least one cash point");
		return cashPoints.get(0);
	}
	
	private Order saveNewTestOrder(Patient patient, Concept concept, Encounter encounter) {
		TestOrder testOrder = new TestOrder();
		testOrder.setPatient(patient);
		testOrder.setConcept(concept);
		testOrder.setEncounter(encounter);
		testOrder.setOrderer(Context.getProviderService().getProvider(1));
		testOrder.setCareSetting(orderService.getCareSetting(1));
		testOrder.setOrderType(orderService.getOrderType(2));
		testOrder.setDateActivated(new Date());
		
		Order savedOrder = orderService.saveOrder(testOrder, null);
		assertNotNull(savedOrder.getId());
		Context.flushSession();
		return savedOrder;
	}
}
