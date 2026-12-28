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

import java.util.Objects;
import java.util.function.BiPredicate;

import javax.annotation.Nonnull;

import org.apache.commons.lang3.StringUtils;
import org.openmrs.annotation.Handler;
import org.openmrs.api.context.Context;
import org.openmrs.module.billing.api.BillableServiceService;
import org.openmrs.module.billing.api.model.BillableService;
import org.springframework.validation.Errors;
import org.springframework.validation.ValidationUtils;
import org.springframework.validation.Validator;

/**
 * Validator for {@link BillableService} instances. Enforces required name, field lengths, and
 * case-insensitive uniqueness on {@code name} and {@code shortName} among active (non-retired)
 * billable services.
 */
@Handler(supports = { BillableService.class }, order = 50)
public class BillableServiceValidator implements Validator {
	
	private static final int MAX_FIELD_LENGTH = 255;
	
	@Override
	public boolean supports(@Nonnull Class<?> clazz) {
		return BillableService.class.isAssignableFrom(clazz);
	}
	
	@Override
	public void validate(@Nonnull Object target, @Nonnull Errors errors) {
		if (!(target instanceof BillableService)) {
			errors.reject("error.general");
			return;
		}
		
		BillableService billableService = (BillableService) target;
		
		ValidationUtils.rejectIfEmptyOrWhitespace(errors, "name", "billing.error.billableService.nameRequired",
		    "Service name is required.");
		
		validateMaxLength(billableService.getName(), "name", errors);
		validateMaxLength(billableService.getShortName(), "shortName", errors);
		
		// Skip active-uniqueness checks when retiring a service so existing duplicate
		// records in legacy installations can still be retired cleanly.
		if (Boolean.TRUE.equals(billableService.getRetired())) {
			return;
		}
		
		boolean checkName = !errors.hasFieldErrors("name");
		boolean checkShortName = !errors.hasFieldErrors("shortName")
		        && StringUtils.isNotBlank(billableService.getShortName());
		if (!checkName && !checkShortName) {
			return;
		}
		
		BillableServiceService service = Context.getService(BillableServiceService.class);
		Integer selfId = billableService.getId();
		
		if (selfId != null) {
			BillableServiceService.UniqueFields persisted = service.getUniqueFieldsById(selfId);
			// Skip duplicate checks for unchanged fields on already-active rows so unrelated edits
			// on legacy duplicates succeed. Retired rows becoming active are still checked in full.
			if (persisted != null && !Boolean.TRUE.equals(persisted.getRetired())) {
				checkName = checkName && hasNormalizedValueChanged(billableService.getName(), persisted.getName());
				checkShortName = checkShortName
				        && hasNormalizedValueChanged(billableService.getShortName(), persisted.getShortName());
				if (!checkName && !checkShortName) {
					return;
				}
			}
		}
		
		if (checkName) {
			rejectIfDuplicate(billableService.getName(), selfId, service::existsActiveBillableServiceByName, "name",
			    "billing.error.billableService.nameDuplicate", "A billable service with this name already exists.", errors);
		}
		
		if (checkShortName) {
			rejectIfDuplicate(billableService.getShortName(), selfId, service::existsActiveBillableServiceByShortName,
			    "shortName", "billing.error.billableService.shortNameDuplicate",
			    "A billable service with this short name already exists.", errors);
		}
	}
	
	private boolean hasNormalizedValueChanged(String incoming, String persisted) {
		return !Objects.equals(BillableServiceService.normalizeUniqueValue(incoming),
		    BillableServiceService.normalizeUniqueValue(persisted));
	}
	
	private void validateMaxLength(String value, String fieldName, Errors errors) {
		if (!errors.hasFieldErrors(fieldName) && value != null && value.length() > MAX_FIELD_LENGTH) {
			errors.rejectValue(fieldName, "error.exceededMaxLengthOfField", new Object[] { MAX_FIELD_LENGTH },
			    "Field exceeds maximum length of " + MAX_FIELD_LENGTH + " characters.");
		}
	}
	
	private void rejectIfDuplicate(String value, Integer selfId, BiPredicate<String, Integer> duplicateCheck,
	        String fieldName, String errorCode, String defaultMessage, Errors errors) {
		if (duplicateCheck.test(value, selfId)) {
			errors.rejectValue(fieldName, errorCode, defaultMessage);
		}
	}
}
