/*
 * This Source Code Form is subject to the terms of the Mozilla Public License,
 * v. 2.0. If a copy of the MPL was not distributed with this file, You can
 * obtain one at http://mozilla.org/MPL/2.0/. OpenMRS is also distributed under
 * the terms of the Healthcare Disclaimer located at http://openmrs.org/license.
 *
 * Copyright (C) OpenMRS Inc. OpenMRS is a registered trademark and the OpenMRS
 * graphic logo is a trademark of OpenMRS Inc.
 */
package org.openmrs.module.billing.web.rest.resource;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.openmrs.api.ValidationException;
import org.openmrs.api.context.Context;
import org.openmrs.module.billing.api.BillableServiceService;
import org.openmrs.module.billing.api.model.BillableService;

/**
 * Unit tests for {@link BillableServiceResource}.
 */
public class BillableServiceResourceTest {
	
	private BillableServiceResource resource;
	
	private BillableServiceService billableServiceService;
	
	private MockedStatic<Context> contextMock;
	
	@BeforeEach
	public void setUp() {
		resource = new BillableServiceResource();
		billableServiceService = mock(BillableServiceService.class);
		
		contextMock = mockStatic(Context.class);
		contextMock.when(() -> Context.getService(BillableServiceService.class)).thenReturn(billableServiceService);
	}
	
	@AfterEach
	public void tearDown() {
		if (contextMock != null) {
			contextMock.close();
		}
	}
	
	@Test
	public void save_shouldDelegateToBillableServiceService() {
		BillableService service = new BillableService();
		service.setName("Consultation");
		when(billableServiceService.saveBillableService(service)).thenReturn(service);
		
		BillableService saved = resource.save(service);
		
		assertSame(service, saved);
		verify(billableServiceService).saveBillableService(service);
	}
	
	@Test
	public void save_shouldPropagateValidationExceptionFromService() {
		BillableService service = new BillableService();
		service.setName("General Consultation");
		when(billableServiceService.saveBillableService(service)).thenThrow(new ValidationException("Duplicate"));
		
		assertThrows(ValidationException.class, () -> resource.save(service));
	}
}
