/*
 * This Source Code Form is subject to the terms of the Mozilla Public License,
 * v. 2.0. If a copy of the MPL was not distributed with this file, You can
 * obtain one at http://mozilla.org/MPL/2.0/. OpenMRS is also distributed under
 * the terms of the Healthcare Disclaimer located at http://openmrs.org/license.
 *
 * Copyright (C) OpenMRS Inc. OpenMRS is a registered trademark and the OpenMRS
 * graphic logo is a trademark of OpenMRS Inc.
 */
package org.openmrs.module.billing.web.base.resource;

import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

import org.apache.commons.lang3.StringUtils;
import org.openmrs.api.context.Context;
import org.openmrs.module.billing.api.model.BillStatus;
import org.openmrs.module.billing.api.model.DiscountStatus;
import org.openmrs.module.billing.api.model.RefundStatus;
import org.openmrs.module.billing.api.search.BillSearch;
import org.openmrs.module.billing.api.util.PrivilegeConstants;
import org.openmrs.module.webservices.rest.web.ConversionUtil;
import org.openmrs.module.webservices.rest.web.RequestContext;
import org.openmrs.module.webservices.rest.web.response.ConversionException;
import org.openmrs.module.webservices.rest.web.response.InvalidSearchException;

/**
 * Utility class for building a {@link BillSearch} from the bill search request parameters
 */
public class BillSearchUtil {
	
	private BillSearchUtil() {
	}
	
	public static BillSearch buildBillSearchFromRequest(RequestContext context) {
		BillSearch billSearch = new BillSearch();
		
		String patientUuid = context.getRequest().getParameter("patientUuid");
		if (StringUtils.isNotBlank(patientUuid)) {
			billSearch.setPatientUuid(patientUuid);
		}
		
		String patientName = context.getRequest().getParameter("patientName");
		if (StringUtils.isNotBlank(patientName)) {
			billSearch.setPatientName(patientName);
		}
		
		String status = context.getRequest().getParameter("status");
		if (StringUtils.isNotBlank(status)) {
			List<BillStatus> statuses = Arrays.stream(status.split(",")).map(String::trim).filter(StringUtils::isNotBlank)
			        .map(s -> BillStatus.valueOf(s.toUpperCase(Locale.ROOT))).collect(Collectors.toList());
			billSearch.setStatuses(statuses);
		}
		
		String cashPointUuid = context.getRequest().getParameter("cashPointUuid");
		if (StringUtils.isNotBlank(cashPointUuid)) {
			billSearch.setCashPointUuid(cashPointUuid);
		}
		
		String visitUuid = context.getRequest().getParameter("visitUuid");
		if (StringUtils.isNotBlank(visitUuid)) {
			billSearch.setVisitUuid(visitUuid);
		}
		
		String locationUuid = context.getRequest().getParameter("locationUuid");
		if (StringUtils.isNotBlank(locationUuid)) {
			billSearch.setLocationUuid(locationUuid);
		}
		
		billSearch.setStartDate(parseDateParameter(context, "startDate"));
		billSearch.setEndDate(parseDateParameter(context, "endDate"));
		if (billSearch.getStartDate() != null && billSearch.getEndDate() != null
		        && billSearch.getStartDate().after(billSearch.getEndDate())) {
			throw new InvalidSearchException("startDate must not be after endDate");
		}
		
		String discountStatus = context.getRequest().getParameter("discountStatus");
		if (StringUtils.isNotBlank(discountStatus)) {
			billSearch.setDiscountStatuses(parseDiscountStatuses(discountStatus));
		}
		
		String refundStatus = context.getRequest().getParameter("refundStatus");
		if (StringUtils.isNotBlank(refundStatus)) {
			Context.requirePrivilege(PrivilegeConstants.VIEW_REFUNDS);
			List<RefundStatus> refundStatuses = parseRefundStatuses(refundStatus);
			if (refundStatuses.isEmpty()) {
				throw new InvalidSearchException("refundStatus parameter contained no valid values");
			}
			billSearch.setRefundStatuses(refundStatuses);
		}
		
		String includeAll = context.getRequest().getParameter("includeAll");
		if (StringUtils.isNotBlank(includeAll)) {
			billSearch.setIncludeVoidedLineItems(Boolean.parseBoolean(includeAll));
		}
		
		return billSearch;
	}
	
	private static Date parseDateParameter(RequestContext context, String name) {
		String value = context.getRequest().getParameter(name);
		if (StringUtils.isBlank(value)) {
			return null;
		}
		try {
			return (Date) ConversionUtil.convert(value, Date.class);
		}
		catch (ConversionException e) {
			throw new InvalidSearchException("Invalid " + name + " '" + value + "'. Expected an ISO 8601 date");
		}
	}
	
	private static List<DiscountStatus> parseDiscountStatuses(String param) {
		return Arrays.stream(param.split(",")).map(String::trim).filter(StringUtils::isNotBlank).map(s -> {
			try {
				return DiscountStatus.valueOf(s.toUpperCase(Locale.ROOT));
			}
			catch (IllegalArgumentException e) {
				throw new InvalidSearchException(
				        "Invalid discountStatus '" + s + "'. Allowed values: " + Arrays.toString(DiscountStatus.values()));
			}
		}).collect(Collectors.toList());
	}
	
	private static List<RefundStatus> parseRefundStatuses(String param) {
		return Arrays.stream(param.split(",")).map(String::trim).filter(StringUtils::isNotBlank).map(s -> {
			try {
				return RefundStatus.valueOf(s.toUpperCase(Locale.ROOT));
			}
			catch (IllegalArgumentException e) {
				throw new InvalidSearchException(
				        "Invalid refundStatus '" + s + "'. Allowed values: " + Arrays.toString(RefundStatus.values()));
			}
		}).collect(Collectors.toList());
	}
}
