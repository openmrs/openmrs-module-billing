/*
 * This Source Code Form is subject to the terms of the Mozilla Public License,
 * v. 2.0. If a copy of the MPL was not distributed with this file, You can
 * obtain one at http://mozilla.org/MPL/2.0/. OpenMRS is also distributed under
 * the terms of the Healthcare Disclaimer located at http://openmrs.org/license.
 *
 * Copyright (C) OpenMRS Inc. OpenMRS is a registered trademark and the OpenMRS
 * graphic logo is a trademark of OpenMRS Inc.
 */
package org.openmrs.module.billing.web.rest.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Locale;
import java.util.Map;

import javax.servlet.http.HttpServletRequest;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.openmrs.api.AdministrationService;
import org.openmrs.api.ConceptService;
import org.openmrs.api.ValidationException;
import org.openmrs.api.context.Context;
import org.openmrs.messagesource.MessageSourceService;
import org.openmrs.module.billing.api.BillableServiceService;
import org.openmrs.module.billing.api.PaymentModeService;
import org.openmrs.module.billing.api.model.BillableService;
import org.openmrs.module.billing.web.rest.controller.base.CashierResourceController;
import org.openmrs.module.billing.web.rest.restmapper.BillableServiceMapper;
import org.openmrs.module.webservices.rest.SimpleObject;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.validation.Errors;

/**
 * Unit tests for {@link CashierRestController} and validation error handling in
 * {@link CashierResourceController}.
 */
public class CashierRestControllerTest {
	
	private CashierRestController controller;
	
	private BillableServiceService billableServiceService;
	
	private ConceptService conceptService;
	
	private PaymentModeService paymentModeService;
	
	private AdministrationService administrationService;
	
	private MessageSourceService messageSourceService;
	
	private MockedStatic<Context> contextMock;
	
	@BeforeEach
	public void setUp() {
		controller = new CashierRestController();
		billableServiceService = mock(BillableServiceService.class);
		conceptService = mock(ConceptService.class);
		paymentModeService = mock(PaymentModeService.class);
		administrationService = mock(AdministrationService.class);
		messageSourceService = mock(MessageSourceService.class);
		
		contextMock = mockStatic(Context.class);
		contextMock.when(() -> Context.getService(BillableServiceService.class)).thenReturn(billableServiceService);
		contextMock.when(() -> Context.getService(PaymentModeService.class)).thenReturn(paymentModeService);
		contextMock.when(Context::getConceptService).thenReturn(conceptService);
		contextMock.when(Context::getAdministrationService).thenReturn(administrationService);
		contextMock.when(Context::getMessageSourceService).thenReturn(messageSourceService);
		contextMock.when(Context::getLocale).thenReturn(Locale.ENGLISH);
		contextMock.when(Context::isAuthenticated).thenReturn(true);
		
		when(messageSourceService.getMessage("webservices.rest.error.invalid.submission")).thenReturn("Invalid submission");
		when(messageSourceService.getMessage("billing.error.billableService.nameDuplicate"))
		        .thenReturn("A billable service with this name already exists.");
	}
	
	@AfterEach
	public void tearDown() {
		if (contextMock != null) {
			contextMock.close();
		}
	}
	
	@Test
	public void createBillableService_shouldThrowAndHandleAs400WhenValidatorRejectsDuplicate() throws Exception {
		doAnswer(invocation -> {
			Errors errors = invocation.getArgument(1);
			errors.rejectValue("name", "billing.error.billableService.nameDuplicate",
			    "A billable service with this name already exists.");
			return null;
		}).when(administrationService).validate(any(BillableService.class), any(Errors.class));
		
		BillableServiceMapper mapper = new BillableServiceMapper();
		mapper.setName("General Consultation");
		mapper.setShortName("Gen Consult");
		
		org.openmrs.module.webservices.validation.ValidationException thrown = assertThrows(
		    org.openmrs.module.webservices.validation.ValidationException.class, () -> controller.get(mapper));
		verify(billableServiceService, never()).saveBillableService(any());
		
		MockHttpServletResponse response = new MockHttpServletResponse();
		SimpleObject result = controller.validationExceptionHandler(thrown, mock(HttpServletRequest.class), response);
		
		assertEquals(400, response.getStatus());
		assertFieldErrorCode(result, "name", "billing.error.billableService.nameDuplicate");
	}
	
	@Test
	public void createBillableService_shouldHandleApiValidationExceptionAs400WhenServiceThrows() {
		BillableService service = new BillableService();
		BeanPropertyBindingResult errors = new BeanPropertyBindingResult(service, "billableService");
		errors.rejectValue("name", "billing.error.billableService.nameDuplicate",
		    "A billable service with this name already exists.");
		when(billableServiceService.saveBillableService(any(BillableService.class)))
		        .thenThrow(new ValidationException("Duplicate name", errors));
		
		BillableServiceMapper mapper = new BillableServiceMapper();
		mapper.setName("General Consultation");
		mapper.setShortName("Gen Consult");
		
		ValidationException thrown = assertThrows(ValidationException.class, () -> controller.get(mapper));
		
		MockHttpServletResponse response = new MockHttpServletResponse();
		SimpleObject result = controller.apiValidationExceptionHandler(thrown, response);
		
		assertEquals(400, response.getStatus());
		assertFieldErrorCode(result, "name", "billing.error.billableService.nameDuplicate");
	}
	
	@Test
	public void createBillableService_shouldSaveAndReturnTrueWhenValid() {
		when(billableServiceService.saveBillableService(any(BillableService.class))).thenReturn(new BillableService());
		
		BillableServiceMapper mapper = new BillableServiceMapper();
		mapper.setName("Nutrition Counseling");
		mapper.setShortName("NUC");
		
		Object result = controller.get(mapper);
		
		assertEquals(Boolean.TRUE, result);
		verify(billableServiceService).saveBillableService(any(BillableService.class));
	}
	
	@Test
	public void cashierResourceController_shouldReturn400ForApiValidationException() {
		CashierResourceController resourceController = new CashierResourceController();
		BillableService service = new BillableService();
		BeanPropertyBindingResult errors = new BeanPropertyBindingResult(service, "billableService");
		errors.rejectValue("name", "billing.error.billableService.nameDuplicate",
		    "A billable service with this name already exists.");
		
		MockHttpServletResponse response = new MockHttpServletResponse();
		SimpleObject result = resourceController.apiValidationExceptionHandler(new ValidationException("Duplicate", errors),
		    response);
		
		assertEquals(400, response.getStatus());
		assertFieldErrorCode(result, "name", "billing.error.billableService.nameDuplicate");
	}
	
	@Test
	public void cashierResourceController_shouldReturn400ForApiValidationExceptionWithoutErrorsObject() {
		CashierResourceController resourceController = new CashierResourceController();
		MockHttpServletResponse response = new MockHttpServletResponse();
		
		SimpleObject result = resourceController.apiValidationExceptionHandler(new ValidationException("Duplicate"),
		    response);
		
		assertEquals(400, response.getStatus());
		assertNotNull(result.get("error"));
	}
	
	private void assertFieldErrorCode(SimpleObject result, String field, String expectedCode) {
		Object errorObj = result.get("error");
		assertNotNull(errorObj);
		Map<?, ?> errorMap = assertInstanceOf(Map.class, errorObj);
		Object fieldErrorsObj = errorMap.get("fieldErrors");
		assertNotNull(fieldErrorsObj);
		Map<?, ?> fieldErrors = assertInstanceOf(Map.class, fieldErrorsObj);
		assertTrue(fieldErrors.containsKey(field));
		List<?> fieldErrorList = assertInstanceOf(List.class, fieldErrors.get(field));
		assertFalse(fieldErrorList.isEmpty());
		Map<?, ?> firstError = assertInstanceOf(Map.class, fieldErrorList.get(0));
		assertEquals(expectedCode, firstError.get("code"));
	}
}
