/*
 * This Source Code Form is subject to the terms of the Mozilla Public License,
 * v. 2.0. If a copy of the MPL was not distributed with this file, You can
 * obtain one at http://mozilla.org/MPL/2.0/. OpenMRS is also distributed under
 * the terms of the Healthcare Disclaimer located at http://openmrs.org/license.
 *
 * Copyright (C) OpenMRS Inc. OpenMRS is a registered trademark and the OpenMRS
 * graphic logo is a trademark of OpenMRS Inc.
 */
package org.openmrs.module.billing.api;

import org.openmrs.Concept;
import org.openmrs.annotation.Authorized;
import org.openmrs.module.billing.api.model.BillExemption;
import org.openmrs.module.billing.api.model.ExemptionType;
import org.openmrs.module.billing.api.util.PrivilegeConstants;

import java.util.List;

public interface BillExemptionService {
	
	@Authorized({ PrivilegeConstants.MANAGE_BILL_EXEMPTIONS })
	BillExemption save(BillExemption billExemption);
	
	@Authorized({ PrivilegeConstants.VIEW_BILL_EXEMPTIONS })
	BillExemption getBillingExemptionById(Integer id);
	
	@Authorized({ PrivilegeConstants.VIEW_BILL_EXEMPTIONS })
	BillExemption getBillingExemptionByUuid(String uuid);
	
	@Authorized({ PrivilegeConstants.VIEW_BILL_EXEMPTIONS })
	List<BillExemption> getExemptionsByConcept(Concept concept, ExemptionType itemType, boolean includeRetired);
	
	@Authorized({ PrivilegeConstants.VIEW_BILL_EXEMPTIONS })
	List<BillExemption> getExemptionsByItemType(ExemptionType itemType, boolean includeRetired);
}
