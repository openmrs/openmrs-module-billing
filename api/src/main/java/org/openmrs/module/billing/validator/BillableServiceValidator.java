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

import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;

import javax.annotation.Nonnull;

import org.apache.commons.lang3.StringUtils;
import org.openmrs.annotation.Handler;
import org.openmrs.api.context.Context;
import org.openmrs.module.billing.api.BillableServiceService;
import org.openmrs.module.billing.api.model.BillableService;
import org.openmrs.module.billing.api.search.BillableServiceSearch;
import org.openmrs.module.billing.api.util.PrivilegeConstants;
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
		
		if (!errors.hasFieldErrors("name")) {
			String normalizedName = billableService.getName().trim();
			BillableServiceSearch nameSearch = new BillableServiceSearch();
			nameSearch.setName(normalizedName);
			nameSearch.setIncludeRetired(false);
			rejectIfDuplicate(billableService, nameSearch, BillableService::getName, normalizedName, "name",
			    "billing.error.billableService.nameDuplicate", "A billable service with this name already exists.", errors);
		}
		
		if (!errors.hasFieldErrors("shortName") && StringUtils.isNotBlank(billableService.getShortName())) {
			String normalizedShortName = billableService.getShortName().trim();
			BillableServiceSearch shortNameSearch = new BillableServiceSearch();
			shortNameSearch.setShortName(normalizedShortName);
			shortNameSearch.setIncludeRetired(false);
			rejectIfDuplicate(billableService, shortNameSearch, BillableService::getShortName, normalizedShortName,
			    "shortName", "billing.error.billableService.shortNameDuplicate",
			    "A billable service with this short name already exists.", errors);
		}
	}
	
	private void validateMaxLength(String value, String fieldName, Errors errors) {
		if (!errors.hasFieldErrors(fieldName) && value != null && value.length() > MAX_FIELD_LENGTH) {
			errors.rejectValue(fieldName, "error.exceededMaxLengthOfField", new Object[] { MAX_FIELD_LENGTH },
			    "Field exceeds maximum length of " + MAX_FIELD_LENGTH + " characters.");
		}
	}
	
	private void rejectIfDuplicate(BillableService target, BillableServiceSearch search,
	        Function<BillableService, String> fieldExtractor, String normalizedValue, String fieldName, String errorCode,
	        String defaultMessage, Errors errors) {
		List<BillableService> candidates = fetchBillableServices(search);
		for (BillableService existing : candidates) {
			if (existing == null || Boolean.TRUE.equals(existing.getRetired())
			        || (target.getId() != null && Objects.equals(existing.getId(), target.getId()))) {
				continue;
			}
			String existingValue = fieldExtractor.apply(existing);
			if (existingValue != null && existingValue.trim().equalsIgnoreCase(normalizedValue)) {
				errors.rejectValue(fieldName, errorCode, defaultMessage);
				return;
			}
		}
	}
	
	private List<BillableService> fetchBillableServices(BillableServiceSearch search) {
		BillableServiceService service = Context.getService(BillableServiceService.class);
		Context.addProxyPrivilege(PrivilegeConstants.VIEW_BILLABLE_SERVICES);
		try {
			List<BillableService> results = service.getBillableServices(search, null);
			return results != null ? results : Collections.emptyList();
		}
		finally {
			Context.removeProxyPrivilege(PrivilegeConstants.VIEW_BILLABLE_SERVICES);
		}
	}
}
