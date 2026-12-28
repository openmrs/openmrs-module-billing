/*
 * This Source Code Form is subject to the terms of the Mozilla Public License,
 * v. 2.0. If a copy of the MPL was not distributed with this file, You can
 * obtain one at http://mozilla.org/MPL/2.0/. OpenMRS is also distributed under
 * the terms of the Healthcare Disclaimer located at http://openmrs.org/license.
 *
 * Copyright (C) OpenMRS Inc. OpenMRS is a registered trademark and the OpenMRS
 * graphic logo is a trademark of OpenMRS Inc.
 */
package org.openmrs.module.billing.db;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.openmrs.Concept;
import org.openmrs.api.ConceptService;
import org.openmrs.api.context.Context;
import org.openmrs.module.billing.TestConstants;
import org.openmrs.module.billing.api.base.PagingInfo;
import org.openmrs.module.billing.api.db.BillableServiceDAO;
import org.openmrs.module.billing.api.model.BillableService;
import org.openmrs.module.billing.api.model.BillableServiceStatus;
import org.openmrs.module.billing.api.search.BillableServiceSearch;
import org.openmrs.test.jupiter.BaseModuleContextSensitiveTest;

public class HibernateBillableServiceDAOTest extends BaseModuleContextSensitiveTest {
	
	private BillableServiceDAO billableServiceDAO;
	
	private ConceptService conceptService;
	
	@BeforeEach
	public void setup() {
		billableServiceDAO = Context.getRegisteredComponent("billableServiceDAO", BillableServiceDAO.class);
		conceptService = Context.getConceptService();
		
		executeDataSet(TestConstants.CORE_DATASET2);
		executeDataSet(TestConstants.BASE_DATASET_DIR + "BillableServiceTest.xml");
	}
	
	@Test
	public void getBillableService_shouldReturnBillableServiceById() {
		BillableService service = billableServiceDAO.getBillableService(0);
		assertNotNull(service);
		assertEquals(0, service.getId());
		assertEquals("General Consultation", service.getName());
	}
	
	@Test
	public void getBillableService_shouldReturnNullIfBillableServiceNotFound() {
		BillableService service = billableServiceDAO.getBillableService(999);
		assertNull(service);
	}
	
	@Test
	public void getBillableServiceByUuid_shouldReturnBillableServiceByUuid() {
		BillableService service = billableServiceDAO.getBillableService(0);
		assertNotNull(service);
		String uuid = service.getUuid();
		
		BillableService foundService = billableServiceDAO.getBillableServiceByUuid(uuid);
		assertNotNull(foundService);
		assertEquals(uuid, foundService.getUuid());
		assertEquals(0, foundService.getId());
	}
	
	@Test
	public void getBillableServiceByUuid_shouldReturnNullIfUuidNotFound() {
		BillableService service = billableServiceDAO.getBillableServiceByUuid("nonexistent-uuid");
		assertNull(service);
	}
	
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
		
		BillableService savedService = billableServiceDAO.saveBillableService(newService);
		Context.flushSession();
		
		assertNotNull(savedService);
		assertNotNull(savedService.getId());
		assertEquals("New Test Service", savedService.getName());
		assertEquals(BillableServiceStatus.ENABLED, savedService.getServiceStatus());
	}
	
	@Test
	public void saveBillableService_shouldUpdateExistingBillableService() {
		BillableService existingService = billableServiceDAO.getBillableService(1);
		assertNotNull(existingService);
		
		String newName = "Updated Consultation";
		existingService.setName(newName);
		
		billableServiceDAO.saveBillableService(existingService);
		Context.flushSession();
		Context.clearSession();
		
		BillableService updatedService = billableServiceDAO.getBillableService(1);
		assertEquals(newName, updatedService.getName());
	}
	
	@Test
	public void getBillableServices_shouldReturnAllBillableServicesWhenSearchIsEmpty() {
		BillableServiceSearch search = new BillableServiceSearch();
		List<BillableService> services = billableServiceDAO.getBillableServices(search, null);
		
		assertNotNull(services);
		assertFalse(services.isEmpty());
		// Should return 3 non-retired services (0, 1, 2)
		assertEquals(3, services.size());
	}
	
	@Test
	public void getBillableServices_shouldExcludeRetiredServicesByDefault() {
		BillableServiceSearch search = new BillableServiceSearch();
		search.setIncludeRetired(false);
		
		List<BillableService> services = billableServiceDAO.getBillableServices(search, null);
		assertNotNull(services);
		
		for (BillableService service : services) {
			assertFalse(service.getRetired());
		}
	}
	
	@Test
	public void getBillableServices_shouldIncludeRetiredServicesWhenRequested() {
		BillableServiceSearch search = new BillableServiceSearch();
		search.setIncludeRetired(true);
		
		List<BillableService> services = billableServiceDAO.getBillableServices(search, null);
		assertNotNull(services);
		// Should return all 4 services including retired one
		assertTrue(services.size() >= 4);
	}
	
	@Test
	public void getBillableServices_shouldFilterByServiceStatus() {
		BillableServiceSearch search = new BillableServiceSearch();
		search.setServiceStatus(BillableServiceStatus.DISABLED);
		
		List<BillableService> services = billableServiceDAO.getBillableServices(search, null);
		assertNotNull(services);
		assertFalse(services.isEmpty());
		
		for (BillableService service : services) {
			assertEquals(BillableServiceStatus.DISABLED, service.getServiceStatus());
		}
	}
	
	@Test
	public void getBillableServices_shouldFilterByServiceTypeUuid() {
		Concept serviceType = conceptService.getConcept(1000);
		assertNotNull(serviceType);
		
		BillableServiceSearch search = new BillableServiceSearch();
		search.setServiceTypeUuid(serviceType.getUuid());
		
		List<BillableService> services = billableServiceDAO.getBillableServices(search, null);
		assertNotNull(services);
		assertFalse(services.isEmpty());
		
		for (BillableService service : services) {
			assertEquals(serviceType.getUuid(), service.getServiceType().getUuid());
		}
	}
	
	@Test
	public void getBillableServices_shouldFilterByServiceCategoryUuid() {
		Concept serviceCategory = conceptService.getConcept(1001);
		assertNotNull(serviceCategory);
		
		BillableServiceSearch search = new BillableServiceSearch();
		search.setServiceCategoryUuid(serviceCategory.getUuid());
		
		List<BillableService> services = billableServiceDAO.getBillableServices(search, null);
		assertNotNull(services);
		assertFalse(services.isEmpty());
		
		for (BillableService service : services) {
			assertEquals(serviceCategory.getUuid(), service.getServiceCategory().getUuid());
		}
	}
	
	@Test
	public void getBillableServices_shouldFilterByConceptUuid() {
		Concept concept = conceptService.getConcept(1002);
		assertNotNull(concept);
		
		BillableServiceSearch search = new BillableServiceSearch();
		search.setConceptUuid(concept.getUuid());
		
		List<BillableService> services = billableServiceDAO.getBillableServices(search, null);
		assertNotNull(services);
		assertFalse(services.isEmpty());
		
		for (BillableService service : services) {
			assertEquals(concept.getUuid(), service.getConcept().getUuid());
		}
	}
	
	@Test
	public void getBillableServices_shouldFilterByNamePartialMatch() {
		BillableServiceSearch search = new BillableServiceSearch();
		search.setName("consultation");
		
		List<BillableService> services = billableServiceDAO.getBillableServices(search, null);
		assertNotNull(services);
		assertFalse(services.isEmpty());
		
		for (BillableService service : services) {
			assertTrue(service.getName().toLowerCase().contains("consultation"));
		}
	}
	
	@Test
	public void getBillableServices_shouldReturnEmptyListWhenSearchReturnsNoResults() {
		BillableServiceSearch search = new BillableServiceSearch();
		search.setName("NonexistentService");
		
		List<BillableService> services = billableServiceDAO.getBillableServices(search, null);
		assertNotNull(services);
		assertTrue(services.isEmpty());
	}
	
	@Test
	public void getBillableServices_shouldApplyPagingCorrectly() {
		BillableServiceSearch search = new BillableServiceSearch();
		PagingInfo pagingInfo = new PagingInfo(1, 2);
		
		List<BillableService> services = billableServiceDAO.getBillableServices(search, pagingInfo);
		assertNotNull(services);
		assertTrue(services.size() <= 2);
		assertNotNull(pagingInfo.getTotalRecordCount());
		assertTrue(pagingInfo.getTotalRecordCount() >= 3);
	}
	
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
		
		BillableService savedService = billableServiceDAO.saveBillableService(newService);
		Context.flushSession();
		
		Integer serviceId = savedService.getId();
		assertNotNull(serviceId);
		
		billableServiceDAO.purgeBillableService(savedService);
		Context.flushSession();
		Context.clearSession();
		
		BillableService deletedService = billableServiceDAO.getBillableService(serviceId);
		assertNull(deletedService);
	}
	
	@Test
	public void existsActiveByNormalizedField_shouldMatchBackslashesAndLikeWildcardsLiterally() {
		Concept concept = conceptService.getConcept(1002);
		Concept serviceType = conceptService.getConcept(1000);
		Concept serviceCategory = conceptService.getConcept(1001);
		
		BillableService backslashService = new BillableService();
		backslashService.setName("Lab\\Panel");
		backslashService.setShortName("A\\B");
		backslashService.setConcept(concept);
		backslashService.setServiceType(serviceType);
		backslashService.setServiceCategory(serviceCategory);
		backslashService.setServiceStatus(BillableServiceStatus.ENABLED);
		backslashService.setUuid(UUID.randomUUID().toString());
		billableServiceDAO.saveBillableService(backslashService);
		
		BillableService wildcardService = new BillableService();
		wildcardService.setName("100% Coverage");
		wildcardService.setShortName("PCT_100");
		wildcardService.setConcept(concept);
		wildcardService.setServiceType(serviceType);
		wildcardService.setServiceCategory(serviceCategory);
		wildcardService.setServiceStatus(BillableServiceStatus.ENABLED);
		wildcardService.setUuid(UUID.randomUUID().toString());
		billableServiceDAO.saveBillableService(wildcardService);
		
		Context.flushSession();
		
		assertTrue(billableServiceDAO.existsActiveBillableServiceByName("Lab\\Panel", null));
		assertTrue(billableServiceDAO.existsActiveBillableServiceByName("  lab\\panel  ", null));
		assertTrue(billableServiceDAO.existsActiveBillableServiceByShortName("  a\\b  ", null));
		assertTrue(billableServiceDAO.existsActiveBillableServiceByName("  100% coverage  ", null));
		assertTrue(billableServiceDAO.existsActiveBillableServiceByShortName("  pct_100  ", null));
		
		assertFalse(billableServiceDAO.existsActiveBillableServiceByName("Lab\\Panel", backslashService.getId()));
		assertFalse(billableServiceDAO.existsActiveBillableServiceByShortName("A\\B", backslashService.getId()));
		assertFalse(billableServiceDAO.existsActiveBillableServiceByName("LabPanel", null));
		assertFalse(billableServiceDAO.existsActiveBillableServiceByName("100X Coverage", null));
		assertFalse(billableServiceDAO.existsActiveBillableServiceByShortName("PCTX100", null));
		assertFalse(billableServiceDAO.existsActiveBillableServiceByName("Retired Service", null));
		assertFalse(billableServiceDAO.existsActiveBillableServiceByShortName("Retired", null));
		assertFalse(billableServiceDAO.existsActiveBillableServiceByName("   ", null));
	}
	
	@Test
	public void existsActiveByNormalizedField_shouldNormalizeTabsAndNewlinesIdentically() {
		Concept concept = conceptService.getConcept(1002);
		Concept serviceType = conceptService.getConcept(1000);
		Concept serviceCategory = conceptService.getConcept(1001);
		
		BillableService paddedService = new BillableService();
		paddedService.setName("\tConsultation\t");
		paddedService.setShortName("\nOPDC\r\n");
		paddedService.setConcept(concept);
		paddedService.setServiceType(serviceType);
		paddedService.setServiceCategory(serviceCategory);
		paddedService.setServiceStatus(BillableServiceStatus.ENABLED);
		paddedService.setUuid(UUID.randomUUID().toString());
		billableServiceDAO.saveBillableService(paddedService);
		
		BillableService cleanService = new BillableService();
		cleanService.setName("Clean Padded Check");
		cleanService.setShortName("CPC");
		cleanService.setConcept(concept);
		cleanService.setServiceType(serviceType);
		cleanService.setServiceCategory(serviceCategory);
		cleanService.setServiceStatus(BillableServiceStatus.ENABLED);
		cleanService.setUuid(UUID.randomUUID().toString());
		billableServiceDAO.saveBillableService(cleanService);
		
		Context.flushSession();
		
		assertTrue(billableServiceDAO.existsActiveBillableServiceByName("Consultation", null));
		assertTrue(billableServiceDAO.existsActiveBillableServiceByName("  consultation\n", null));
		assertTrue(billableServiceDAO.existsActiveBillableServiceByShortName("OPDC", null));
		assertTrue(billableServiceDAO.existsActiveBillableServiceByShortName("\topdc ", null));
		assertTrue(billableServiceDAO.existsActiveBillableServiceByName("\tclean padded check\r\n", null));
		assertTrue(billableServiceDAO.existsActiveBillableServiceByShortName("\ncpc\t", null));
		
		assertFalse(billableServiceDAO.existsActiveBillableServiceByName("Consultation", paddedService.getId()));
		assertFalse(billableServiceDAO.existsActiveBillableServiceByShortName("OPDC", paddedService.getId()));
	}
	
	@Test
	public void getUniqueFieldsById_shouldReadPersistedStateWithoutFlushingManagedChanges() {
		BillableService managed = billableServiceDAO.getBillableService(0);
		assertNotNull(managed);
		managed.setName("Modified In Memory");
		managed.setShortName("MOD");
		managed.setRetired(true);
		
		org.openmrs.module.billing.api.BillableServiceService.UniqueFields persisted = billableServiceDAO
		        .getUniqueFieldsById(0);
		assertNotNull(persisted);
		assertEquals("General Consultation", persisted.getName());
		assertEquals("Gen Consult", persisted.getShortName());
		assertFalse(persisted.getRetired());
		
		org.openmrs.module.billing.api.BillableServiceService.UniqueFields retired = billableServiceDAO
		        .getUniqueFieldsById(3);
		assertNotNull(retired);
		assertEquals("Retired Service", retired.getName());
		assertTrue(retired.getRetired());
		
		assertNull(billableServiceDAO.getUniqueFieldsById(999));
	}
}
