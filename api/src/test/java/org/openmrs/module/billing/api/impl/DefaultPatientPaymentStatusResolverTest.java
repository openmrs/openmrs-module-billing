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
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.Collections;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;
import org.openmrs.Patient;
import org.openmrs.api.context.Context;
import org.openmrs.messagesource.MessageSourceService;
import org.openmrs.module.billing.api.BillService;
import org.openmrs.module.billing.api.model.Bill;
import org.openmrs.module.billing.api.model.BillDiscount;
import org.openmrs.module.billing.api.model.BillLineItem;
import org.openmrs.module.billing.api.model.BillStatus;
import org.openmrs.module.billing.api.model.DiscountStatus;
import org.openmrs.module.billing.api.model.DiscountType;
import org.openmrs.module.billing.api.model.Payment;
import org.openmrs.module.billing.api.model.PatientPaymentStatus;
import org.openmrs.module.billing.api.model.PatientPaymentStatusResult;

@ExtendWith(MockitoExtension.class)
public class DefaultPatientPaymentStatusResolverTest {
	
	private static final String PATIENT_UUID = "patient-uuid-123";
	
	@Mock
	private BillService billService;
	
	private DefaultPatientPaymentStatusResolver resolver;
	
	private Patient patient;
	
	private MockedStatic<Context> contextMock;
	
	@BeforeEach
	public void setUp() {
		MessageSourceService messageSourceService = mock(MessageSourceService.class);
		lenient().when(messageSourceService.getMessage(DefaultPatientPaymentStatusResolver.MSG_OUTSTANDING))
		        .thenReturn("Outstanding bill(s) present");
		lenient().when(messageSourceService.getMessage(DefaultPatientPaymentStatusResolver.MSG_NO_OUTSTANDING))
		        .thenReturn("No outstanding bills");
		lenient().when(messageSourceService.getMessage(DefaultPatientPaymentStatusResolver.MSG_NO_BILLS))
		        .thenReturn("No bills on record");
		contextMock = mockStatic(Context.class);
		contextMock.when(Context::getMessageSourceService).thenReturn(messageSourceService);
		
		resolver = new DefaultPatientPaymentStatusResolver(billService);
		patient = new Patient();
		patient.setUuid(PATIENT_UUID);
	}
	
	@AfterEach
	public void tearDown() {
		if (contextMock != null) {
			contextMock.close();
		}
	}
	
	@Test
	public void resolve_shouldReturnUnknownWhenPatientHasNoBills() {
		when(billService.getBillsByPatientUuid(PATIENT_UUID, null)).thenReturn(Collections.emptyList());
		
		PatientPaymentStatusResult result = resolver.resolve(patient);
		
		assertEquals(PatientPaymentStatus.UNKNOWN, result.getStatus());
		assertEquals("No bills on record", result.getReason());
	}
	
	@Test
	public void resolve_shouldReturnUnpaidWhenAnyBillIsPending() {
		when(billService.getBillsByPatientUuid(PATIENT_UUID, null))
		        .thenReturn(Collections.singletonList(bill(BillStatus.PENDING, false)));
		
		PatientPaymentStatusResult result = resolver.resolve(patient);
		
		assertEquals(PatientPaymentStatus.UNPAID, result.getStatus());
		assertEquals("Outstanding bill(s) present", result.getReason());
	}
	
	@Test
	public void resolve_shouldReturnUnpaidWhenPostedBillHasOutstandingBalance() {
		when(billService.getBillsByPatientUuid(PATIENT_UUID, null))
		        .thenReturn(Collections.singletonList(bill(BillStatus.POSTED, false)));
		
		assertEquals(PatientPaymentStatus.UNPAID, resolver.resolve(patient).getStatus());
	}
	
	@Test
	public void resolve_shouldReturnPaidWhenPostedBillIsFullyDiscounted() {
		Bill bill = bill(BillStatus.POSTED, false);
		addPercentageDiscount(bill, 100, DiscountStatus.APPROVED);
		when(billService.getBillsByPatientUuid(PATIENT_UUID, null)).thenReturn(Collections.singletonList(bill));

		PatientPaymentStatusResult result = resolver.resolve(patient);

		assertEquals(PatientPaymentStatus.PAID, result.getStatus());
		assertEquals("No outstanding bills", result.getReason());
	}

	@Test
	public void resolve_shouldReturnUnpaidWhenDiscountIsPendingOrPartial() {
		Bill pendingDiscount = bill(BillStatus.POSTED, false);
		addPercentageDiscount(pendingDiscount, 100, DiscountStatus.PENDING);
		Bill partialDiscount = bill(BillStatus.POSTED, false);
		addPercentageDiscount(partialDiscount, 50, DiscountStatus.APPROVED);
		when(billService.getBillsByPatientUuid(PATIENT_UUID, null))
		        .thenReturn(Collections.singletonList(pendingDiscount))
		        .thenReturn(Collections.singletonList(partialDiscount));

		assertEquals(PatientPaymentStatus.UNPAID, resolver.resolve(patient).getStatus());
		assertEquals(PatientPaymentStatus.UNPAID, resolver.resolve(patient).getStatus());
	}

	@Test
	public void resolve_shouldReturnPaidWhenPaymentsCoverDiscountedPostedBill() {
		Bill bill = bill(BillStatus.POSTED, false);
		addPercentageDiscount(bill, 50, DiscountStatus.APPROVED);
		Payment payment = new Payment();
		payment.setAmountTendered(BigDecimal.valueOf(50));
		payment.setVoided(false);
		bill.addPayment(payment);
		bill.setStatus(BillStatus.POSTED);
		when(billService.getBillsByPatientUuid(PATIENT_UUID, null)).thenReturn(Collections.singletonList(bill));

		assertEquals(PatientPaymentStatus.PAID, resolver.resolve(patient).getStatus());
	}

	@Test
	public void resolve_shouldReturnUnpaidWhenPostedBillHasDiscountDrift() {
		Bill bill = bill(BillStatus.POSTED, false);
		addDiscount(bill, 110, DiscountType.FIXED_AMOUNT, DiscountStatus.APPROVED);
		when(billService.getBillsByPatientUuid(PATIENT_UUID, null)).thenReturn(Collections.singletonList(bill));

		assertEquals(PatientPaymentStatus.UNPAID, resolver.resolve(patient).getStatus());
	}

	@Test
	public void resolve_shouldReturnUnpaidWhenAnotherBillHasOutstandingBalance() {
		Bill discountedBill = bill(BillStatus.POSTED, false);
		addPercentageDiscount(discountedBill, 100, DiscountStatus.APPROVED);
		when(billService.getBillsByPatientUuid(PATIENT_UUID, null))
		        .thenReturn(Arrays.asList(discountedBill, bill(BillStatus.POSTED, false)));

		assertEquals(PatientPaymentStatus.UNPAID, resolver.resolve(patient).getStatus());
	}

	@Test
	public void resolve_shouldReturnPaidWhenAllBillsArePaid() {
		when(billService.getBillsByPatientUuid(PATIENT_UUID, null))
		        .thenReturn(Arrays.asList(bill(BillStatus.PAID, false), bill(BillStatus.PAID, false)));
		
		assertEquals(PatientPaymentStatus.PAID, resolver.resolve(patient).getStatus());
	}
	
	@Test
	public void resolve_shouldReturnPaidForExemptedAndRefundedBills() {
		when(billService.getBillsByPatientUuid(PATIENT_UUID, null))
		        .thenReturn(Arrays.asList(bill(BillStatus.EXEMPTED, false), bill(BillStatus.REFUNDED, false),
		            bill(BillStatus.PARTIALLY_REFUNDED, false), bill(BillStatus.CANCELLED, false)));
		
		assertEquals(PatientPaymentStatus.PAID, resolver.resolve(patient).getStatus());
	}
	
	@Test
	public void resolve_shouldReturnUnknownWhenAllBillsAreVoided() {
		when(billService.getBillsByPatientUuid(PATIENT_UUID, null))
		        .thenReturn(Collections.singletonList(bill(BillStatus.PENDING, true)));
		
		PatientPaymentStatusResult result = resolver.resolve(patient);
		
		assertEquals(PatientPaymentStatus.UNKNOWN, result.getStatus());
		assertEquals("No bills on record", result.getReason());
	}
	
	@Test
	public void resolve_shouldReturnUnknownWhenMultipleBillsAreAllVoided() {
		when(billService.getBillsByPatientUuid(PATIENT_UUID, null)).thenReturn(
		    Arrays.asList(bill(BillStatus.PENDING, true), bill(BillStatus.PAID, true), bill(BillStatus.POSTED, true)));
		
		assertEquals(PatientPaymentStatus.UNKNOWN, resolver.resolve(patient).getStatus());
	}
	
	@Test
	public void resolve_shouldReturnUnpaidWhenMixHasPendingAlongsidePaid() {
		when(billService.getBillsByPatientUuid(PATIENT_UUID, null)).thenReturn(
		    Arrays.asList(bill(BillStatus.PAID, false), bill(BillStatus.PENDING, false), bill(BillStatus.PAID, false)));
		
		assertEquals(PatientPaymentStatus.UNPAID, resolver.resolve(patient).getStatus());
	}
	
	@Test
	public void resolve_shouldPassPatientUuidToBillService() {
		when(billService.getBillsByPatientUuid(PATIENT_UUID, null)).thenReturn(Collections.emptyList());
		
		resolver.resolve(patient);
		
		verify(billService).getBillsByPatientUuid(eq(PATIENT_UUID), isNull());
	}
	
	private Bill bill(BillStatus status, boolean voided) {
		Bill bill = new Bill();
		bill.setStatus(status);
		bill.setVoided(voided);
		BillLineItem lineItem = new BillLineItem();
		lineItem.setPrice(BigDecimal.valueOf(100));
		lineItem.setQuantity(1);
		lineItem.setVoided(false);
		bill.setLineItems(Collections.singletonList(lineItem));
		return bill;
	}

	private void addPercentageDiscount(Bill bill, int amount, DiscountStatus status) {
		addDiscount(bill, amount, DiscountType.PERCENTAGE, status);
	}

	private void addDiscount(Bill bill, int amount, DiscountType type, DiscountStatus status) {
		BillDiscount discount = new BillDiscount();
		discount.setDiscountType(type);
		discount.setDiscountValue(BigDecimal.valueOf(amount));
		discount.setStatus(status);
		discount.setVoided(false);
		bill.addDiscount(discount);
	}
}
