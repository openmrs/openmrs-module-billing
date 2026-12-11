/*
 * This Source Code Form is subject to the terms of the Mozilla Public License,
 * v. 2.0. If a copy of the MPL was not distributed with this file, You can
 * obtain one at http://mozilla.org/MPL/2.0/. OpenMRS is also distributed under
 * the terms of the Healthcare Disclaimer located at http://openmrs.org/license.
 *
 * Copyright (C) OpenMRS Inc. OpenMRS is a registered trademark and the OpenMRS
 * graphic logo is a trademark of OpenMRS Inc.
 */
package org.openmrs.module.billing.web.rest.controller.base;

import javax.servlet.http.HttpServletResponse;

import org.openmrs.api.ValidationException;
import org.openmrs.module.webservices.rest.SimpleObject;
import org.openmrs.module.webservices.rest.web.RestConstants;
import org.openmrs.module.webservices.rest.web.RestUtil;
import org.openmrs.module.webservices.rest.web.v1_0.controller.MainResourceController;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseBody;

/**
 * REST controller for cashier resources.
 */
@Controller
@RequestMapping("/rest/" + RestConstants.VERSION_1 + CashierResourceController.BILLING_NAMESPACE)
public class CashierResourceController extends MainResourceController {
	
	public static final String BILLING_NAMESPACE = "/billing";
	
	@Override
	public String getNamespace() {
		return RestConstants.VERSION_1 + CashierResourceController.BILLING_NAMESPACE;
	}
	
	@ExceptionHandler(ValidationException.class)
	@ResponseBody
	public SimpleObject apiValidationExceptionHandler(ValidationException ex, HttpServletResponse response) {
		return wrapApiValidationException(ex, response);
	}
	
	/**
	 * Converts an OpenMRS {@link ValidationException} thrown from the service layer into an HTTP 400
	 * REST error response.
	 */
	public static SimpleObject wrapApiValidationException(ValidationException ex, HttpServletResponse response) {
		response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
		if (ex.getErrors() != null) {
			return RestUtil.wrapValidationErrorResponse(
			    new org.openmrs.module.webservices.validation.ValidationException(ex.getMessage(), ex.getErrors()));
		}
		return RestUtil.wrapErrorResponse(ex, ex.getMessage());
	}
}
