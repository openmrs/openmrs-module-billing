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

import org.openmrs.annotation.Authorized;
import org.openmrs.api.OpenmrsService;
import org.openmrs.module.billing.api.base.PagingInfo;
import org.openmrs.module.billing.api.model.BillableService;
import org.openmrs.module.billing.api.search.BillableServiceSearch;
import org.openmrs.module.billing.api.util.PrivilegeConstants;

import java.util.List;
import java.util.Locale;

/**
 * Service interface for managing billable services in the billing system.
 * <p>
 * Billable services represent items or services that can be added to bills, such as procedures,
 * consultations, medications, or other medical services that have associated prices.
 * </p>
 *
 * @see BillableService
 * @see BillableServiceSearch
 */
public interface BillableServiceService extends OpenmrsService {
	
	/**
	 * Retrieves a billable service by its database ID.
	 *
	 * @param id the database ID of the billable service
	 * @return the billable service with the specified ID, or null if not found
	 */
	@Authorized({ PrivilegeConstants.VIEW_BILLABLE_SERVICES })
	BillableService getBillableService(Integer id);
	
	/**
	 * Retrieves a billable service by its UUID.
	 *
	 * @param uuid the UUID of the billable service
	 * @return the billable service with the specified UUID, or null if not found
	 */
	@Authorized({ PrivilegeConstants.VIEW_BILLABLE_SERVICES })
	BillableService getBillableServiceByUuid(String uuid);
	
	/**
	 * Searches for billable services using the specified search criteria.
	 * <p>
	 * By default, retired billable services are excluded from search results unless explicitly included
	 * via {@link BillableServiceSearch#setIncludeRetired(Boolean)}. The search supports filtering by
	 * service status, category, type, concept, and name.
	 * </p>
	 *
	 * @param billableServiceSearch the search criteria
	 * @param pagingInfo optional paging information (can be null for no paging)
	 * @return a list of billable services matching the search criteria, or an empty list if none found
	 * @see BillableServiceSearch
	 */
	@Authorized({ PrivilegeConstants.VIEW_BILLABLE_SERVICES })
	List<BillableService> getBillableServices(BillableServiceSearch billableServiceSearch, PagingInfo pagingInfo);
	
	/**
	 * Checks whether an active (non-retired) billable service exists with a case-insensitively and
	 * whitespace-normalized matching {@code name}, optionally excluding a service ID during updates.
	 *
	 * @param name the service name to check
	 * @param excludeId optional billable service ID to exclude from the check
	 * @return true if a conflicting active billable service exists, false otherwise
	 */
	@Authorized({ PrivilegeConstants.VIEW_BILLABLE_SERVICES, PrivilegeConstants.MANAGE_BILLABLE_SERVICES })
	boolean existsActiveBillableServiceByName(String name, Integer excludeId);
	
	/**
	 * Checks whether an active (non-retired) billable service exists with a case-insensitively and
	 * whitespace-normalized matching {@code shortName}, optionally excluding a service ID during
	 * updates.
	 *
	 * @param shortName the service short name to check
	 * @param excludeId optional billable service ID to exclude from the check
	 * @return true if a conflicting active billable service exists, false otherwise
	 */
	@Authorized({ PrivilegeConstants.VIEW_BILLABLE_SERVICES, PrivilegeConstants.MANAGE_BILLABLE_SERVICES })
	boolean existsActiveBillableServiceByShortName(String shortName, Integer excludeId);
	
	/**
	 * Reads the persisted uniqueness-relevant fields for a billable service without flushing pending
	 * changes on the current Hibernate session.
	 *
	 * @param id the billable service ID
	 * @return persisted unique fields, or null if no row exists with the given ID
	 */
	@Authorized({ PrivilegeConstants.VIEW_BILLABLE_SERVICES, PrivilegeConstants.MANAGE_BILLABLE_SERVICES })
	UniqueFields getUniqueFieldsById(Integer id);
	
	/**
	 * Normalizes a billable service name or short name for case-insensitive, whitespace-trimmed
	 * comparison.
	 *
	 * @param value the raw field value
	 * @return trimmed lower-case value, or null if {@code value} is null
	 */
	static String normalizeUniqueValue(String value) {
		return value == null ? null : value.trim().toLowerCase(Locale.ROOT);
	}
	
	/**
	 * Immutable snapshot of the persisted fields needed for uniqueness validation on updates.
	 */
	final class UniqueFields {
		
		private final String name;
		
		private final String shortName;
		
		private final Boolean retired;
		
		public UniqueFields(String name, String shortName, Boolean retired) {
			this.name = name;
			this.shortName = shortName;
			this.retired = retired;
		}
		
		public String getName() {
			return name;
		}
		
		public String getShortName() {
			return shortName;
		}
		
		public Boolean getRetired() {
			return retired;
		}
	}
	
	/**
	 * Saves a billable service to the database.
	 * <p>
	 * If the billable service is new (no ID), it will be created. If it already exists, it will be
	 * updated.
	 * </p>
	 *
	 * @param billableService the billable service to save
	 * @return the saved billable service with updated metadata
	 * @throws IllegalArgumentException if the billable service is null or invalid
	 */
	@Authorized({ PrivilegeConstants.MANAGE_BILLABLE_SERVICES })
	BillableService saveBillableService(BillableService billableService);
	
	/**
	 * Permanently deletes a billable service from the database.
	 * <p>
	 * <strong>Warning:</strong> This operation cannot be undone. All associated data (service prices,
	 * attributes, etc.) will also be removed due to cascade delete rules. Consider retiring the service
	 * instead for soft deletion.
	 * </p>
	 *
	 * @param billableService the billable service to permanently delete
	 */
	@Authorized({ PrivilegeConstants.PURGE_BILLABLE_SERVICES })
	void purgeBillableService(BillableService billableService);
	
	@Authorized({ PrivilegeConstants.MANAGE_BILLABLE_SERVICES })
	BillableService retireBillableService(BillableService billableService, String reason);
	
	@Authorized({ PrivilegeConstants.MANAGE_BILLABLE_SERVICES })
	BillableService unretireBillableService(BillableService billableService);
}
