/*
 * This Source Code Form is subject to the terms of the Mozilla Public License,
 * v. 2.0. If a copy of the MPL was not distributed with this file, You can
 * obtain one at http://mozilla.org/MPL/2.0/. OpenMRS is also distributed under
 * the terms of the Healthcare Disclaimer located at http://openmrs.org/license.
 *
 * Copyright (C) OpenMRS Inc. OpenMRS is a registered trademark and the OpenMRS
 * graphic logo is a trademark of OpenMRS Inc.
 */
package org.openmrs.module.billing.validator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.UUID;

import org.apache.commons.lang3.StringUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.openmrs.Concept;
import org.openmrs.api.ConceptService;
import org.openmrs.api.context.Context;
import org.openmrs.module.billing.TestConstants;
import org.openmrs.module.billing.api.BillableServiceService;
import org.openmrs.module.billing.api.db.BillableServiceDAO;
import org.openmrs.module.billing.api.model.BillableService;
import org.openmrs.module.billing.api.model.BillableServiceStatus;
import org.openmrs.test.jupiter.BaseModuleContextSensitiveTest;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.validation.Errors;

/**
 * Integration tests for {@link BillableServiceValidator}.
 */
public class BillableServiceValidatorTest extends BaseModuleContextSensitiveTest {
	
	private BillableServiceValidator validator;
	
	private BillableServiceService billableServiceService;
	
	private ConceptService conceptService;
	
	@BeforeEach
	public void setup() {
		validator = new BillableServiceValidator();
		billableServiceService = Context.getService(BillableServiceService.class);
		conceptService = Context.getConceptService();
		
		executeDataSet(TestConstants.CORE_DATASET2);
		executeDataSet(TestConstants.BASE_DATASET_DIR + "BillableServiceTest.xml");
	}
	
	@Test
	public void supports_shouldReturnTrueForBillableService() {
		assertTrue(validator.supports(BillableService.class));
		assertFalse(validator.supports(Object.class));
	}
	
	@Test
	public void validate_shouldRejectNonBillableServiceTarget() {
		Object target = new Object();
		Errors errors = new BeanPropertyBindingResult(target, "target");
		validator.validate(target, errors);
		
		assertTrue(errors.hasGlobalErrors());
		assertEquals("error.general", errors.getGlobalError().getCode());
	}
	
	@Test
	public void validate_shouldPassForUniqueBillableService() {
		BillableService service = buildService("Unique Service Name", "Unique Short", 1000);
		
		Errors errors = new BeanPropertyBindingResult(service, "billableService");
		validator.validate(service, errors);
		
		assertFalse(errors.hasErrors());
	}
	
	@Test
	public void validate_shouldRejectBlankName() {
		BillableService service = buildService("   ", "Unique Short", 1000);
		
		Errors errors = new BeanPropertyBindingResult(service, "billableService");
		validator.validate(service, errors);
		
		assertTrue(errors.hasFieldErrors("name"));
		assertEquals("billing.error.billableService.nameRequired", errors.getFieldError("name").getCode());
	}
	
	@Test
	public void validate_shouldRejectNameExceedingMaxLength() {
		BillableService service = buildService(StringUtils.repeat("a", 256), "Unique Short", 1000);
		
		Errors errors = new BeanPropertyBindingResult(service, "billableService");
		validator.validate(service, errors);
		
		assertTrue(errors.hasFieldErrors("name"));
		assertEquals("error.exceededMaxLengthOfField", errors.getFieldError("name").getCode());
	}
	
	@Test
	public void validate_shouldRejectShortNameExceedingMaxLength() {
		BillableService service = buildService("Valid Name", StringUtils.repeat("b", 256), 1000);
		
		Errors errors = new BeanPropertyBindingResult(service, "billableService");
		validator.validate(service, errors);
		
		assertTrue(errors.hasFieldErrors("shortName"));
		assertEquals("error.exceededMaxLengthOfField", errors.getFieldError("shortName").getCode());
	}
	
	@Test
	public void validate_shouldRejectDuplicateNameCaseInsensitiveAndTrimmed() {
		BillableService service = buildService("  general consultation  ", "Unique Short", 1000);
		
		Errors errors = new BeanPropertyBindingResult(service, "billableService");
		validator.validate(service, errors);
		
		assertTrue(errors.hasFieldErrors("name"));
		assertEquals("billing.error.billableService.nameDuplicate", errors.getFieldError("name").getCode());
	}
	
	@Test
	public void validate_shouldRejectDuplicateShortNameCaseInsensitiveAndTrimmed() {
		BillableService service = buildService("Unique Service Name", "  gen consult  ", 1000);
		
		Errors errors = new BeanPropertyBindingResult(service, "billableService");
		validator.validate(service, errors);
		
		assertTrue(errors.hasFieldErrors("shortName"));
		assertEquals("billing.error.billableService.shortNameDuplicate", errors.getFieldError("shortName").getCode());
	}
	
	@Test
	public void validate_shouldAllowBlankOrNullShortName() {
		BillableService service = buildService("Unique Name Without Short", "   ", 1000);
		
		Errors errors = new BeanPropertyBindingResult(service, "billableService");
		validator.validate(service, errors);
		
		assertFalse(errors.hasErrors());
	}
	
	@Test
	public void validate_shouldAllowExistingServiceUpdatedWithoutNameOrShortNameChange() {
		BillableService existing = billableServiceService.getBillableService(0);
		existing.setServiceStatus(BillableServiceStatus.DISABLED);
		
		Errors errors = new BeanPropertyBindingResult(existing, "billableService");
		validator.validate(existing, errors);
		
		assertFalse(errors.hasErrors());
	}
	
	@Test
	public void validate_shouldRejectUpdatingServiceToCollideWithAnotherService() {
		BillableService existing = billableServiceService.getBillableService(1);
		existing.setName("General Consultation");
		existing.setShortName("Gen Consult");
		
		Errors errors = new BeanPropertyBindingResult(existing, "billableService");
		validator.validate(existing, errors);
		
		assertTrue(errors.hasFieldErrors("name"));
		assertTrue(errors.hasFieldErrors("shortName"));
		assertEquals("billing.error.billableService.nameDuplicate", errors.getFieldError("name").getCode());
		assertEquals("billing.error.billableService.shortNameDuplicate", errors.getFieldError("shortName").getCode());
	}
	
	@Test
	public void validate_shouldAllowSameNameAndShortNameAsRetiredService() {
		// Service 3 in BillableServiceTest.xml is retired ("Retired Service" / "Retired")
		BillableService service = buildService("Retired Service", "Retired", 1000);
		
		Errors errors = new BeanPropertyBindingResult(service, "billableService");
		validator.validate(service, errors);
		
		assertFalse(errors.hasErrors());
	}
	
	@Test
	public void validate_shouldSkipUniquenessWhenTargetIsRetired() {
		BillableService service = buildService("General Consultation", "Gen Consult", 1000);
		service.setId(999);
		service.setRetired(true);
		
		Errors errors = new BeanPropertyBindingResult(service, "billableService");
		validator.validate(service, errors);
		
		assertFalse(errors.hasErrors());
	}
	
	@Test
	public void validate_shouldAllowMultipleServicesSharingSameServiceType() {
		// Service 0 and 1 already share serviceType concept 1000
		BillableService service = buildService("Pediatric Consultation", "Ped Consult", 1000);
		
		Errors errors = new BeanPropertyBindingResult(service, "billableService");
		validator.validate(service, errors);
		
		assertFalse(errors.hasErrors());
	}
	
	@Test
	public void validate_shouldRejectDuplicateNameAndShortNameContainingBackslashes() {
		BillableService existing = buildService("Lab\\Panel", "A\\B", 1000);
		billableServiceService.saveBillableService(existing);
		Context.flushSession();
		
		BillableService duplicate = buildService("  lab\\panel  ", "  a\\b  ", 1000);
		Errors duplicateErrors = new BeanPropertyBindingResult(duplicate, "billableService");
		validator.validate(duplicate, duplicateErrors);
		
		assertTrue(duplicateErrors.hasFieldErrors("name"));
		assertTrue(duplicateErrors.hasFieldErrors("shortName"));
		assertEquals("billing.error.billableService.nameDuplicate", duplicateErrors.getFieldError("name").getCode());
		assertEquals("billing.error.billableService.shortNameDuplicate",
		    duplicateErrors.getFieldError("shortName").getCode());
		
		Errors selfErrors = new BeanPropertyBindingResult(existing, "billableService");
		validator.validate(existing, selfErrors);
		assertFalse(selfErrors.hasErrors());
	}
	
	@Test
	public void validate_shouldTreatSqlLikeWildcardsLiterallyDuringDuplicateChecks() {
		BillableService existing = buildService("100% Panel", "LAB_1", 1000);
		billableServiceService.saveBillableService(existing);
		Context.flushSession();
		
		BillableService nonMatchingSimilar = buildService("100X Panel", "LABX1", 1000);
		Errors similarErrors = new BeanPropertyBindingResult(nonMatchingSimilar, "billableService");
		validator.validate(nonMatchingSimilar, similarErrors);
		assertFalse(similarErrors.hasErrors());
		
		BillableService exactWildcardDuplicate = buildService("  100% panel  ", "  lab_1  ", 1000);
		Errors duplicateErrors = new BeanPropertyBindingResult(exactWildcardDuplicate, "billableService");
		validator.validate(exactWildcardDuplicate, duplicateErrors);
		
		assertTrue(duplicateErrors.hasFieldErrors("name"));
		assertTrue(duplicateErrors.hasFieldErrors("shortName"));
	}
	
	@Test
	public void validate_shouldRejectDuplicateWhenStoredOrIncomingFieldsArePaddedWithTabsOrNewlines() {
		BillableService paddedStored = buildService("\tConsultation\t", "\nOPDC\r\n", 1000);
		billableServiceService.saveBillableService(paddedStored);
		Context.flushSession();
		
		BillableService unpaddedIncoming = buildService("consultation", "opdc", 1000);
		Errors unpaddedErrors = new BeanPropertyBindingResult(unpaddedIncoming, "billableService");
		validator.validate(unpaddedIncoming, unpaddedErrors);
		
		assertTrue(unpaddedErrors.hasFieldErrors("name"));
		assertTrue(unpaddedErrors.hasFieldErrors("shortName"));
		assertEquals("billing.error.billableService.nameDuplicate", unpaddedErrors.getFieldError("name").getCode());
		assertEquals("billing.error.billableService.shortNameDuplicate",
		    unpaddedErrors.getFieldError("shortName").getCode());
		
		BillableService paddedIncoming = buildService("\tgeneral consultation\r\n", "\ngen consult\t", 1000);
		Errors paddedErrors = new BeanPropertyBindingResult(paddedIncoming, "billableService");
		validator.validate(paddedIncoming, paddedErrors);
		
		assertTrue(paddedErrors.hasFieldErrors("name"));
		assertTrue(paddedErrors.hasFieldErrors("shortName"));
	}
	
	@Test
	public void validate_shouldAllowUnchangedFieldsOnLegacyActiveDuplicateAndRejectNewCollisions() {
		BillableServiceDAO dao = Context.getRegisteredComponent("billableServiceDAO", BillableServiceDAO.class);
		BillableService legacyDuplicate = buildService("General Consultation", "Gen Consult", 1000);
		legacyDuplicate.setUuid(UUID.randomUUID().toString());
		dao.saveBillableService(legacyDuplicate);
		Context.flushSession();
		
		// Unrelated edit and case/whitespace-equivalent values remain allowed
		legacyDuplicate.setServiceStatus(BillableServiceStatus.DISABLED);
		legacyDuplicate.setName("  general consultation  ");
		legacyDuplicate.setShortName("\tgen consult\t");
		Errors unchangedErrors = new BeanPropertyBindingResult(legacyDuplicate, "billableService");
		validator.validate(legacyDuplicate, unchangedErrors);
		assertFalse(unchangedErrors.hasErrors());
		
		// Changing either field to collide with another active service is still rejected
		legacyDuplicate.setName("Specialist Consultation");
		legacyDuplicate.setShortName("Spec Consult");
		Errors collidingErrors = new BeanPropertyBindingResult(legacyDuplicate, "billableService");
		validator.validate(legacyDuplicate, collidingErrors);
		assertTrue(collidingErrors.hasFieldErrors("name"));
		assertTrue(collidingErrors.hasFieldErrors("shortName"));
	}
	
	@Test
	public void validate_shouldCheckUniquenessWhenPersistedRetiredServiceIsUnretired() {
		BillableService retired = billableServiceService.getBillableService(3);
		BillableService activeReplacement = buildService(retired.getName(), retired.getShortName(), 1000);
		billableServiceService.saveBillableService(activeReplacement);
		Context.flushSession();
		
		retired.setRetired(false);
		Errors errors = new BeanPropertyBindingResult(retired, "billableService");
		validator.validate(retired, errors);
		
		assertTrue(errors.hasFieldErrors("name"));
		assertTrue(errors.hasFieldErrors("shortName"));
	}
	
	private BillableService buildService(String name, String shortName, int serviceTypeConceptId) {
		Concept concept = conceptService.getConcept(1002);
		Concept serviceType = conceptService.getConcept(serviceTypeConceptId);
		Concept serviceCategory = conceptService.getConcept(1001);
		
		BillableService service = new BillableService();
		service.setName(name);
		service.setShortName(shortName);
		service.setConcept(concept);
		service.setServiceType(serviceType);
		service.setServiceCategory(serviceCategory);
		service.setServiceStatus(BillableServiceStatus.ENABLED);
		return service;
	}
}
