/*
 * This Source Code Form is subject to the terms of the Mozilla Public License,
 * v. 2.0. If a copy of the MPL was not distributed with this file, You can
 * obtain one at http://mozilla.org/MPL/2.0/. OpenMRS is also distributed under
 * the terms of the Healthcare Disclaimer located at http://openmrs.org/license.
 *
 * Copyright (C) OpenMRS Inc. OpenMRS is a registered trademark and the OpenMRS
 * graphic logo is a trademark of OpenMRS Inc.
 */
package org.openmrs.module.billing.impl;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.openmrs.Concept;
import org.openmrs.api.ConceptService;
import org.openmrs.api.APIAuthenticationException;
import org.openmrs.api.ValidationException;
import org.openmrs.api.context.Context;
import org.openmrs.module.billing.TestConstants;
import org.openmrs.module.billing.api.BillableServiceService;
import org.openmrs.module.billing.api.base.PagingInfo;
import org.openmrs.module.billing.api.db.BillableServiceDAO;
import org.openmrs.module.billing.api.impl.BillableServiceServiceImpl;
import org.openmrs.module.billing.api.model.BillableService;
import org.openmrs.module.billing.api.model.BillableServiceStatus;
import org.openmrs.module.billing.api.search.BillableServiceSearch;
import org.openmrs.module.billing.api.util.PrivilegeConstants;
import org.openmrs.test.jupiter.BaseModuleContextSensitiveTest;

public class BillableServiceServiceImplTest extends BaseModuleContextSensitiveTest {
	
	private BillableServiceService billableServiceService;
	
	private ConceptService conceptService;
	
	@BeforeEach
	public void setup() {
		billableServiceService = Context.getService(BillableServiceService.class);
		conceptService = Context.getConceptService();
		
		executeDataSet(TestConstants.CORE_DATASET2);
		executeDataSet(TestConstants.BASE_DATASET_DIR + "BillableServiceTest.xml");
	}
	
	/**
	 * @see BillableServiceServiceImpl#saveBillableService(BillableService)
	 */
	@Test
	public void saveBillableService_shouldThrowNullPointerExceptionIfBillableServiceIsNull() {
		assertThrows(NullPointerException.class, () -> billableServiceService.saveBillableService(null));
	}
	
	/**
	 * @see BillableServiceServiceImpl#getBillableService(Integer)
	 */
	@Test
	public void getBillableService_shouldReturnBillableServiceWithSpecifiedId() {
		BillableService service = billableServiceService.getBillableService(0);
		assertNotNull(service);
		assertEquals(0, service.getId());
		assertEquals("General Consultation", service.getName());
	}
	
	/**
	 * @see BillableServiceServiceImpl#getBillableService(Integer)
	 */
	@Test
	public void getBillableService_shouldReturnNullIfIdNotFound() {
		BillableService service = billableServiceService.getBillableService(999);
		assertNull(service);
	}
	
	/**
	 * @see BillableServiceServiceImpl#getBillableService(Integer)
	 */
	@Test
	public void getBillableService_shouldReturnNullIfIdIsNull() {
		BillableService service = billableServiceService.getBillableService(null);
		assertNull(service);
	}
	
	/**
	 * @see BillableServiceServiceImpl#getBillableServiceByUuid(String)
	 */
	@Test
	public void getBillableServiceByUuid_shouldReturnBillableServiceWithSpecifiedUuid() {
		BillableService service = billableServiceService.getBillableService(0);
		assertNotNull(service);
		String uuid = service.getUuid();
		
		BillableService foundService = billableServiceService.getBillableServiceByUuid(uuid);
		assertNotNull(foundService);
		assertEquals(uuid, foundService.getUuid());
		assertEquals(0, foundService.getId());
	}
	
	/**
	 * @see BillableServiceServiceImpl#getBillableServiceByUuid(String)
	 */
	@Test
	public void getBillableServiceByUuid_shouldReturnNullIfUuidNotFound() {
		BillableService service = billableServiceService.getBillableServiceByUuid("nonexistent-uuid");
		assertNull(service);
	}
	
	/**
	 * @see BillableServiceServiceImpl#getBillableServiceByUuid(String)
	 */
	@Test
	public void getBillableServiceByUuid_shouldReturnNullIfUuidIsEmpty() {
		BillableService service = billableServiceService.getBillableServiceByUuid("");
		assertNull(service);
	}
	
	/**
	 * @see BillableServiceServiceImpl#saveBillableService(BillableService)
	 */
	@Test
	public void saveBillableService_shouldCreateNewBillableService() {
		Concept concept = conceptService.getConcept(1002);
		Concept serviceType = conceptService.getConcept(1000);
		Concept serviceCategory = conceptService.getConcept(1001);
		
		assertNotNull(concept);
		assertNotNull(serviceType);
		assertNotNull(serviceCategory);
		
		BillableService newService = new BillableService();
		newService.setName("New Test Service");
		newService.setShortName("New Test");
		newService.setConcept(concept);
		newService.setServiceType(serviceType);
		newService.setServiceCategory(serviceCategory);
		newService.setServiceStatus(BillableServiceStatus.ENABLED);
		newService.setUuid(UUID.randomUUID().toString());
		
		BillableService savedService = billableServiceService.saveBillableService(newService);
		
		assertNotNull(savedService);
		assertNotNull(savedService.getId());
		assertEquals("New Test Service", savedService.getName());
		assertEquals(BillableServiceStatus.ENABLED, savedService.getServiceStatus());
		
		BillableService retrievedService = billableServiceService.getBillableService(savedService.getId());
		assertNotNull(retrievedService);
		assertEquals("New Test Service", retrievedService.getName());
	}
	
	/**
	 * @see BillableServiceServiceImpl#saveBillableService(BillableService)
	 */
	@Test
	public void saveBillableService_shouldUpdateExistingBillableService() {
		BillableService existingService = billableServiceService.getBillableService(1);
		assertNotNull(existingService);
		
		String newName = "Updated Specialist Consultation";
		existingService.setName(newName);
		
		billableServiceService.saveBillableService(existingService);
		
		BillableService updatedService = billableServiceService.getBillableService(1);
		assertEquals(newName, updatedService.getName());
	}
	
	/**
	 * @see BillableServiceServiceImpl#getBillableServices(BillableServiceSearch, PagingInfo)
	 */
	@Test
	public void getBillableServices_shouldReturnAllBillableServicesWhenSearchIsEmpty() {
		BillableServiceSearch search = new BillableServiceSearch();
		List<BillableService> services = billableServiceService.getBillableServices(search, null);
		
		assertNotNull(services);
		assertFalse(services.isEmpty());
	}
	
	/**
	 * @see BillableServiceServiceImpl#getBillableServices(BillableServiceSearch, PagingInfo)
	 */
	@Test
	public void getBillableServices_shouldReturnEmptyListWhenSearchIsNull() {
		List<BillableService> services = billableServiceService.getBillableServices(null, null);
		assertNotNull(services);
		assertTrue(services.isEmpty());
	}
	
	/**
	 * @see BillableServiceServiceImpl#getBillableServices(BillableServiceSearch, PagingInfo)
	 */
	@Test
	public void getBillableServices_shouldFilterByServiceStatus() {
		BillableServiceSearch search = new BillableServiceSearch();
		search.setServiceStatus(BillableServiceStatus.DISABLED);
		
		List<BillableService> services = billableServiceService.getBillableServices(search, null);
		assertNotNull(services);
		assertFalse(services.isEmpty());
		
		for (BillableService service : services) {
			assertEquals(BillableServiceStatus.DISABLED, service.getServiceStatus());
		}
	}
	
	/**
	 * @see BillableServiceServiceImpl#getBillableServices(BillableServiceSearch, PagingInfo)
	 */
	@Test
	public void getBillableServices_shouldFilterByServiceTypeUuid() {
		Concept serviceType = conceptService.getConcept(1000);
		assertNotNull(serviceType);
		
		BillableServiceSearch search = new BillableServiceSearch();
		search.setServiceTypeUuid(serviceType.getUuid());
		
		List<BillableService> services = billableServiceService.getBillableServices(search, null);
		assertNotNull(services);
		assertFalse(services.isEmpty());
		
		for (BillableService service : services) {
			assertEquals(serviceType.getUuid(), service.getServiceType().getUuid());
		}
	}
	
	/**
	 * @see BillableServiceServiceImpl#getBillableServices(BillableServiceSearch, PagingInfo)
	 */
	@Test
	public void getBillableServices_shouldFilterByName() {
		BillableServiceSearch search = new BillableServiceSearch();
		search.setName("consultation");
		
		List<BillableService> services = billableServiceService.getBillableServices(search, null);
		assertNotNull(services);
		assertFalse(services.isEmpty());
		
		for (BillableService service : services) {
			assertTrue(service.getName().toLowerCase().contains("consultation"));
		}
	}
	
	/**
	 * @see BillableServiceServiceImpl#getBillableServices(BillableServiceSearch, PagingInfo)
	 */
	@Test
	public void getBillableServices_shouldExcludeRetiredServicesByDefault() {
		BillableServiceSearch search = new BillableServiceSearch();
		search.setIncludeRetired(false);
		
		List<BillableService> services = billableServiceService.getBillableServices(search, null);
		assertNotNull(services);
		
		for (BillableService service : services) {
			assertFalse(service.getRetired());
		}
	}
	
	/**
	 * @see BillableServiceServiceImpl#getBillableServices(BillableServiceSearch, PagingInfo)
	 */
	@Test
	public void getBillableServices_shouldReturnEmptyListWhenSearchReturnsNoResults() {
		BillableServiceSearch search = new BillableServiceSearch();
		search.setName("NonexistentService");
		
		List<BillableService> services = billableServiceService.getBillableServices(search, null);
		assertNotNull(services);
		assertTrue(services.isEmpty());
	}
	
	/**
	 * @see BillableServiceServiceImpl#getBillableServices(BillableServiceSearch, PagingInfo)
	 */
	@Test
	public void getBillableServices_shouldApplyPagingCorrectly() {
		BillableServiceSearch search = new BillableServiceSearch();
		PagingInfo pagingInfo = new PagingInfo(1, 2);
		
		List<BillableService> services = billableServiceService.getBillableServices(search, pagingInfo);
		assertNotNull(services);
		assertTrue(services.size() <= 2);
		assertNotNull(pagingInfo.getTotalRecordCount());
	}
	
	/**
	 * @see BillableServiceServiceImpl#purgeBillableService(BillableService)
	 */
	@Test
	public void purgeBillableService_shouldThrowNullPointerExceptionIfBillableServiceIsNull() {
		assertThrows(NullPointerException.class, () -> billableServiceService.purgeBillableService(null));
	}
	
	/**
	 * @see BillableServiceServiceImpl#purgeBillableService(BillableService)
	 */
	@Test
	public void purgeBillableService_shouldDeleteBillableService() {
		Concept concept = conceptService.getConcept(1002);
		Concept serviceType = conceptService.getConcept(1000);
		Concept serviceCategory = conceptService.getConcept(1001);
		
		BillableService newService = new BillableService();
		newService.setName("Service To Delete");
		newService.setShortName("ToDelete");
		newService.setConcept(concept);
		newService.setServiceType(serviceType);
		newService.setServiceCategory(serviceCategory);
		newService.setServiceStatus(BillableServiceStatus.ENABLED);
		newService.setUuid(UUID.randomUUID().toString());
		
		BillableService savedService = billableServiceService.saveBillableService(newService);
		
		Integer serviceId = savedService.getId();
		assertNotNull(serviceId);
		
		billableServiceService.purgeBillableService(savedService);
		
		BillableService deletedService = billableServiceService.getBillableService(serviceId);
		assertNull(deletedService);
	}
	
	/**
	 * @see BillableServiceServiceImpl#retireBillableService(BillableService, String)
	 */
	@Test
	public void retireBillableService_shouldRetireBillableService() {
		BillableService service = billableServiceService.getBillableService(0);
		assertNotNull(service);
		assertFalse(service.getRetired());
		
		String retireReason = "No longer in use";
		BillableService retiredService = billableServiceService.retireBillableService(service, retireReason);
		
		assertTrue(retiredService.getRetired());
		assertEquals(retireReason, retiredService.getRetireReason());
	}
	
	/**
	 * @see BillableServiceServiceImpl#retireBillableService(BillableService, String)
	 */
	@Test
	public void retireBillableService_shouldThrowExceptionIfReasonIsEmpty() {
		BillableService service = billableServiceService.getBillableService(0);
		
		assertThrows(IllegalArgumentException.class, () -> billableServiceService.retireBillableService(service, ""));
	}
	
	/**
	 * @see BillableServiceServiceImpl#unretireBillableService(BillableService)
	 */
	@Test
	public void unretireBillableService_shouldUnretireRetiredService() {
		BillableService service = billableServiceService.getBillableService(3);
		assertNotNull(service);
		assertTrue(service.getRetired());
		
		BillableService unretiredService = billableServiceService.unretireBillableService(service);
		
		assertFalse(unretiredService.getRetired());
		assertNull(unretiredService.getRetireReason());
	}
	
	@Test
	public void shouldRequireViewPrivilegeToRead() {
		String uuid = billableServiceService.getBillableService(0).getUuid();
		Context.logout();
		
		assertThrows(APIAuthenticationException.class, () -> billableServiceService.getBillableService(0));
		assertThrows(APIAuthenticationException.class, () -> billableServiceService.getBillableServiceByUuid(uuid));
		assertThrows(APIAuthenticationException.class,
		    () -> billableServiceService.getBillableServices(new BillableServiceSearch(), null));
		assertThrows(APIAuthenticationException.class,
		    () -> billableServiceService.existsActiveBillableServiceByName("General Consultation", null));
		assertThrows(APIAuthenticationException.class,
		    () -> billableServiceService.existsActiveBillableServiceByShortName("Gen Consult", null));
		assertThrows(APIAuthenticationException.class, () -> billableServiceService.getUniqueFieldsById(0));
		
		Context.addProxyPrivilege(PrivilegeConstants.VIEW_BILLABLE_SERVICES);
		try {
			assertNotNull(billableServiceService.getBillableService(0));
			assertNotNull(billableServiceService.getBillableServiceByUuid(uuid));
			assertFalse(billableServiceService.getBillableServices(new BillableServiceSearch(), null).isEmpty());
			assertTrue(billableServiceService.existsActiveBillableServiceByName("General Consultation", null));
			assertTrue(billableServiceService.existsActiveBillableServiceByShortName("Gen Consult", null));
			assertNotNull(billableServiceService.getUniqueFieldsById(0));
		}
		finally {
			Context.removeProxyPrivilege(PrivilegeConstants.VIEW_BILLABLE_SERVICES);
		}
	}
	
	@Test
	public void shouldRequireManagePrivilegeToSaveAndRetire() {
		BillableService entity = billableServiceService.getBillableService(0);
		Context.logout();
		
		Context.addProxyPrivilege(PrivilegeConstants.VIEW_BILLABLE_SERVICES);
		Context.addProxyPrivilege(PrivilegeConstants.PURGE_BILLABLE_SERVICES);
		try {
			assertThrows(APIAuthenticationException.class, () -> billableServiceService.saveBillableService(entity));
			assertThrows(APIAuthenticationException.class,
			    () -> billableServiceService.retireBillableService(entity, "reason"));
			assertThrows(APIAuthenticationException.class, () -> billableServiceService.unretireBillableService(entity));
		}
		finally {
			Context.removeProxyPrivilege(PrivilegeConstants.VIEW_BILLABLE_SERVICES);
			Context.removeProxyPrivilege(PrivilegeConstants.PURGE_BILLABLE_SERVICES);
		}
		
		Context.addProxyPrivilege(PrivilegeConstants.MANAGE_BILLABLE_SERVICES);
		try {
			assertDoesNotThrow(() -> billableServiceService.saveBillableService(entity));
			assertDoesNotThrow(() -> billableServiceService.retireBillableService(entity, "reason"));
			assertDoesNotThrow(() -> billableServiceService.unretireBillableService(entity));
		}
		finally {
			Context.removeProxyPrivilege(PrivilegeConstants.MANAGE_BILLABLE_SERVICES);
		}
	}
	
	@Test
	public void shouldRequirePurgePrivilegeToPurge() {
		BillableService entity = billableServiceService.getBillableService(0);
		Context.logout();
		
		Context.addProxyPrivilege(PrivilegeConstants.VIEW_BILLABLE_SERVICES);
		Context.addProxyPrivilege(PrivilegeConstants.MANAGE_BILLABLE_SERVICES);
		try {
			assertThrows(APIAuthenticationException.class, () -> billableServiceService.purgeBillableService(entity));
		}
		finally {
			Context.removeProxyPrivilege(PrivilegeConstants.VIEW_BILLABLE_SERVICES);
			Context.removeProxyPrivilege(PrivilegeConstants.MANAGE_BILLABLE_SERVICES);
		}
		
		Context.addProxyPrivilege(PrivilegeConstants.PURGE_BILLABLE_SERVICES);
		try {
			assertDoesNotThrow(() -> billableServiceService.purgeBillableService(entity));
		}
		finally {
			Context.removeProxyPrivilege(PrivilegeConstants.PURGE_BILLABLE_SERVICES);
		}
	}
	
	@Test
	public void saveBillableService_shouldThrowValidationExceptionIfExactNameExists() {
		BillableService newService = createSampleService("General Consultation", "Unique Short");
		
		ValidationException ex = assertThrows(ValidationException.class,
		    () -> billableServiceService.saveBillableService(newService));
		assertTrue(ex.getErrors().hasFieldErrors("name"));
		assertEquals("billing.error.billableService.nameDuplicate", ex.getErrors().getFieldError("name").getCode());
		assertTrue(ex.getMessage().contains("A billable service with this name already exists."));
	}
	
	@Test
	public void saveBillableService_shouldThrowValidationExceptionIfNameExistsCaseInsensitiveAndWithWhitespace() {
		BillableService newService = createSampleService("  general CONSULTATION  ", "Unique Short");
		
		ValidationException ex = assertThrows(ValidationException.class,
		    () -> billableServiceService.saveBillableService(newService));
		assertTrue(ex.getErrors().hasFieldErrors("name"));
	}
	
	@Test
	public void saveBillableService_shouldThrowValidationExceptionIfBlankName() {
		BillableService newService = createSampleService("   ", "Unique Short");
		
		ValidationException ex = assertThrows(ValidationException.class,
		    () -> billableServiceService.saveBillableService(newService));
		assertTrue(ex.getErrors().hasFieldErrors("name"));
	}
	
	@Test
	public void saveBillableService_shouldThrowValidationExceptionIfShortNameExists() {
		BillableService newService = createSampleService("Unique Service Name", "Gen Consult");
		
		ValidationException ex = assertThrows(ValidationException.class,
		    () -> billableServiceService.saveBillableService(newService));
		assertTrue(ex.getErrors().hasFieldErrors("shortName"));
		assertEquals("billing.error.billableService.shortNameDuplicate",
		    ex.getErrors().getFieldError("shortName").getCode());
		assertTrue(ex.getMessage().contains("A billable service with this short name already exists."));
	}
	
	@Test
	public void saveBillableService_shouldThrowValidationExceptionIfShortNameExistsCaseInsensitiveAndWithWhitespace() {
		BillableService newService = createSampleService("Unique Service Name", "  gen consult  ");
		
		ValidationException ex = assertThrows(ValidationException.class,
		    () -> billableServiceService.saveBillableService(newService));
		assertTrue(ex.getErrors().hasFieldErrors("shortName"));
	}
	
	@Test
	public void saveBillableService_shouldAllowMultipleServicesWithNullOrBlankShortName() {
		BillableService first = createSampleService("First No Short", null);
		BillableService second = createSampleService("Second No Short", "");
		BillableService third = createSampleService("Third No Short", "   ");
		
		assertNotNull(billableServiceService.saveBillableService(first).getId());
		assertNotNull(billableServiceService.saveBillableService(second).getId());
		assertNotNull(billableServiceService.saveBillableService(third).getId());
	}
	
	@Test
	public void saveBillableService_shouldAllowDuplicateNameAndShortNameWhenExistingServiceIsRetired() {
		// Service 3 in BillableServiceTest.xml is retired ("Retired Service" / "Retired")
		BillableService newService = createSampleService("Retired Service", "Retired");
		
		BillableService saved = billableServiceService.saveBillableService(newService);
		assertNotNull(saved.getId());
		assertEquals("Retired Service", saved.getName());
	}
	
	@Test
	public void saveBillableService_shouldAllowUpdatingExistingServiceWithoutChangingNameOrShortName() {
		BillableService existingService = billableServiceService.getBillableService(0);
		assertNotNull(existingService);
		existingService.setServiceStatus(BillableServiceStatus.DISABLED);
		
		BillableService updated = billableServiceService.saveBillableService(existingService);
		assertEquals(BillableServiceStatus.DISABLED, updated.getServiceStatus());
	}
	
	@Test
	public void saveBillableService_shouldRejectUpdatingServiceToDuplicateAnotherServiceName() {
		BillableService existingService = billableServiceService.getBillableService(1);
		assertNotNull(existingService);
		existingService.setName("general consultation");
		
		ValidationException ex = assertThrows(ValidationException.class,
		    () -> billableServiceService.saveBillableService(existingService));
		assertTrue(ex.getErrors().hasFieldErrors("name"));
	}
	
	@Test
	public void saveBillableService_shouldRejectUpdatingServiceToDuplicateAnotherServiceShortName() {
		BillableService existingService = billableServiceService.getBillableService(1);
		assertNotNull(existingService);
		existingService.setShortName("gen consult");
		
		ValidationException ex = assertThrows(ValidationException.class,
		    () -> billableServiceService.saveBillableService(existingService));
		assertTrue(ex.getErrors().hasFieldErrors("shortName"));
	}
	
	@Test
	public void saveBillableService_shouldAllowRetiringLegacyDuplicateService() {
		// Simulate legacy DB duplicate inserted directly via DAO bypassing validator
		BillableServiceDAO dao = Context.getRegisteredComponent("billableServiceDAO", BillableServiceDAO.class);
		BillableService legacyDuplicate = createSampleService("General Consultation", "Gen Consult");
		legacyDuplicate.setUuid(UUID.randomUUID().toString());
		dao.saveBillableService(legacyDuplicate);
		Context.flushSession();
		
		legacyDuplicate.setRetired(true);
		legacyDuplicate.setRetireReason("Cleaning up duplicate");
		BillableService retired = billableServiceService.saveBillableService(legacyDuplicate);
		assertTrue(retired.getRetired());
	}
	
	@Test
	public void saveBillableService_shouldAllowUpdatingUnrelatedFieldsOnLegacyDuplicateService() {
		BillableServiceDAO dao = Context.getRegisteredComponent("billableServiceDAO", BillableServiceDAO.class);
		BillableService legacyDuplicate = createSampleService("General Consultation", "Gen Consult");
		legacyDuplicate.setUuid(UUID.randomUUID().toString());
		dao.saveBillableService(legacyDuplicate);
		Context.flushSession();
		
		legacyDuplicate.setServiceStatus(BillableServiceStatus.DISABLED);
		BillableService updated = billableServiceService.saveBillableService(legacyDuplicate);
		assertEquals(BillableServiceStatus.DISABLED, updated.getServiceStatus());
		
		updated.setShortName("Gen Consult Legacy");
		BillableService renamedShort = billableServiceService.saveBillableService(updated);
		assertEquals("Gen Consult Legacy", renamedShort.getShortName());
	}
	
	@Test
	public void saveBillableService_shouldRejectChangingLegacyDuplicateToAnotherConflictingValue() {
		BillableServiceDAO dao = Context.getRegisteredComponent("billableServiceDAO", BillableServiceDAO.class);
		BillableService legacyDuplicate = createSampleService("General Consultation", "Gen Consult");
		legacyDuplicate.setUuid(UUID.randomUUID().toString());
		dao.saveBillableService(legacyDuplicate);
		Context.flushSession();
		
		legacyDuplicate.setShortName("Spec Consult");
		ValidationException shortNameEx = assertThrows(ValidationException.class,
		    () -> billableServiceService.saveBillableService(legacyDuplicate));
		assertTrue(shortNameEx.getErrors().hasFieldErrors("shortName"));
		
		legacyDuplicate.setShortName("Gen Consult");
		legacyDuplicate.setName("Specialist Consultation");
		ValidationException nameEx = assertThrows(ValidationException.class,
		    () -> billableServiceService.saveBillableService(legacyDuplicate));
		assertTrue(nameEx.getErrors().hasFieldErrors("name"));
	}
	
	@Test
	public void saveBillableService_shouldRejectReactivatingRetiredServiceWhenActiveDuplicateExists() {
		BillableService retiredService = billableServiceService.getBillableService(3);
		assertTrue(retiredService.getRetired());
		
		BillableService activeReplacement = createSampleService(retiredService.getName(), retiredService.getShortName());
		billableServiceService.saveBillableService(activeReplacement);
		Context.flushSession();
		
		retiredService.setRetired(false);
		assertThrows(ValidationException.class, () -> billableServiceService.saveBillableService(retiredService));
	}
	
	@Test
	public void saveBillableService_shouldAllowDistinctServicesSharingSameServiceType() {
		// Service 0 and 1 already share serviceType concept 1000
		BillableService anotherConsultation = createSampleService("OPD Consultation", "OPD");
		
		BillableService saved = billableServiceService.saveBillableService(anotherConsultation);
		assertNotNull(saved.getId());
		assertEquals(1000, saved.getServiceType().getConceptId());
	}
	
	@Test
	public void unretireBillableService_shouldThrowValidationExceptionIfActiveDuplicateExists() {
		BillableService retiredService = billableServiceService.getBillableService(3);
		assertTrue(retiredService.getRetired());
		
		// Create an active service taking the retired service's name and shortName
		BillableService activeReplacement = createSampleService(retiredService.getName(), retiredService.getShortName());
		billableServiceService.saveBillableService(activeReplacement);
		
		assertThrows(ValidationException.class, () -> billableServiceService.unretireBillableService(retiredService));
	}
	
	@Test
	public void saveBillableService_shouldRejectDuplicateNameAndShortNameWithBackslashes() {
		BillableService original = createSampleService("Lab\\Panel", "A\\B");
		billableServiceService.saveBillableService(original);
		Context.flushSession();
		
		BillableService duplicateName = createSampleService("  lab\\panel  ", "UniqueShort");
		ValidationException nameEx = assertThrows(ValidationException.class,
		    () -> billableServiceService.saveBillableService(duplicateName));
		assertTrue(nameEx.getErrors().hasFieldErrors("name"));
		
		BillableService duplicateShortName = createSampleService("Unique Backslash Service", "  a\\b  ");
		ValidationException shortNameEx = assertThrows(ValidationException.class,
		    () -> billableServiceService.saveBillableService(duplicateShortName));
		assertTrue(shortNameEx.getErrors().hasFieldErrors("shortName"));
	}
	
	@Test
	public void saveBillableService_shouldRejectDuplicateWhenStoredOrIncomingFieldsHaveTabsOrNewlines() {
		BillableService padded = createSampleService("\tConsultation\t", "\nOPDC\r\n");
		billableServiceService.saveBillableService(padded);
		Context.flushSession();
		
		BillableService duplicateName = createSampleService("Consultation", "UniqueOPDC");
		ValidationException nameEx = assertThrows(ValidationException.class,
		    () -> billableServiceService.saveBillableService(duplicateName));
		assertTrue(nameEx.getErrors().hasFieldErrors("name"));
		
		BillableService duplicateShortName = createSampleService("Unique Consultation", "OPDC");
		ValidationException shortNameEx = assertThrows(ValidationException.class,
		    () -> billableServiceService.saveBillableService(duplicateShortName));
		assertTrue(shortNameEx.getErrors().hasFieldErrors("shortName"));
	}
	
	private BillableService createSampleService(String name, String shortName) {
		Concept concept = conceptService.getConcept(1002);
		Concept serviceType = conceptService.getConcept(1000);
		Concept serviceCategory = conceptService.getConcept(1001);
		
		BillableService service = new BillableService();
		service.setName(name);
		service.setShortName(shortName);
		service.setConcept(concept);
		service.setServiceType(serviceType);
		service.setServiceCategory(serviceCategory);
		service.setServiceStatus(BillableServiceStatus.ENABLED);
		service.setUuid(UUID.randomUUID().toString());
		return service;
	}
}
