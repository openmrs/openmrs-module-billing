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

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.openmrs.api.APIAuthenticationException;
import org.openmrs.api.context.Context;
import org.openmrs.module.billing.TestConstants;
import org.openmrs.module.billing.api.PaymentModeAttributeTypeService;
import org.openmrs.module.billing.api.impl.PaymentModeAttributeTypeServiceImpl;
import org.openmrs.module.billing.api.model.PaymentModeAttributeType;
import org.openmrs.module.billing.api.util.PrivilegeConstants;
import org.openmrs.test.jupiter.BaseModuleContextSensitiveTest;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for {@link PaymentModeAttributeTypeServiceImpl}.
 */
public class PaymentModeAttributeTypeServiceImplTest extends BaseModuleContextSensitiveTest {
	
	private PaymentModeAttributeTypeService service;
	
	@BeforeEach
	public void setup() {
		service = Context.getService(PaymentModeAttributeTypeService.class);
		executeDataSet(TestConstants.CORE_DATASET2);
		executeDataSet(TestConstants.BASE_DATASET_DIR + "PaymentModeTest.xml");
		executeDataSet(TestConstants.BASE_DATASET_DIR + "PaymentModeAttributeTypeTest.xml");
	}
	
	/**
	 * @see PaymentModeAttributeTypeServiceImpl#getPaymentModeAttributeType(Integer)
	 */
	@Test
	public void getPaymentModeAttributeType_shouldReturnAttributeTypeWithSpecifiedId() {
		PaymentModeAttributeType type = service.getPaymentModeAttributeType(0);
		assertNotNull(type);
		assertEquals(0, type.getId());
	}
	
	/**
	 * @see PaymentModeAttributeTypeServiceImpl#getPaymentModeAttributeType(Integer)
	 */
	@Test
	public void getPaymentModeAttributeType_shouldReturnNullIfIdIsNull() {
		PaymentModeAttributeType type = service.getPaymentModeAttributeType(null);
		assertNull(type);
	}
	
	/**
	 * @see PaymentModeAttributeTypeServiceImpl#getPaymentModeAttributeTypeByUuid(String)
	 */
	@Test
	public void getPaymentModeAttributeTypeByUuid_shouldReturnAttributeTypeWithSpecifiedUuid() {
		PaymentModeAttributeType type = service.getPaymentModeAttributeTypeByUuid("4028814B39B565A20139B56712DD0003");
		assertNotNull(type);
		assertEquals("4028814B39B565A20139B56712DD0003", type.getUuid());
	}
	
	/**
	 * @see PaymentModeAttributeTypeServiceImpl#getPaymentModeAttributeTypeByUuid(String)
	 */
	@Test
	public void getPaymentModeAttributeTypeByUuid_shouldReturnNullIfUuidIsNull() {
		PaymentModeAttributeType type = service.getPaymentModeAttributeTypeByUuid(null);
		assertNull(type);
	}
	
	/**
	 * @see PaymentModeAttributeTypeServiceImpl#getPaymentModeAttributeTypeByUuid(String)
	 */
	@Test
	public void getPaymentModeAttributeTypeByUuid_shouldReturnNullIfUuidIsEmpty() {
		PaymentModeAttributeType type = service.getPaymentModeAttributeTypeByUuid("");
		assertNull(type);
	}
	
	/**
	 * @see PaymentModeAttributeTypeServiceImpl#getPaymentModeAttributeTypeByUuid(String)
	 */
	@Test
	public void getPaymentModeAttributeTypeByUuid_shouldReturnNullForNonExistentUuid() {
		PaymentModeAttributeType type = service.getPaymentModeAttributeTypeByUuid("non-existent-uuid-12345");
		assertNull(type);
	}
	
	/**
	 * @see PaymentModeAttributeTypeServiceImpl#getAllPaymentModeAttributeTypes(boolean)
	 */
	@Test
	public void getAllPaymentModeAttributeTypes_shouldReturnNonRetiredTypes() {
		List<PaymentModeAttributeType> types = service.getAllPaymentModeAttributeTypes(false);
		assertNotNull(types);
		assertFalse(types.isEmpty());
		assertEquals(3, types.size());
		for (PaymentModeAttributeType type : types) {
			assertFalse(type.getRetired());
		}
	}
	
	/**
	 * @see PaymentModeAttributeTypeServiceImpl#getAllPaymentModeAttributeTypes(boolean)
	 */
	@Test
	public void getAllPaymentModeAttributeTypes_shouldReturnAllIncludingRetired() {
		List<PaymentModeAttributeType> types = service.getAllPaymentModeAttributeTypes(true);
		assertNotNull(types);
		assertEquals(4, types.size());
	}
	
	/**
	 * @see PaymentModeAttributeTypeServiceImpl#getAllPaymentModeAttributeTypes(boolean)
	 */
	@Test
	public void getAllPaymentModeAttributeTypes_shouldReturnResultsOrderedByName() {
		List<PaymentModeAttributeType> types = service.getAllPaymentModeAttributeTypes(true);
		assertNotNull(types);
		for (int i = 1; i < types.size(); i++) {
			assertTrue(types.get(i - 1).getName().compareToIgnoreCase(types.get(i).getName()) <= 0,
			    "Results should be ordered by name");
		}
	}
	
	/**
	 * @see PaymentModeAttributeTypeServiceImpl#savePaymentModeAttributeType(PaymentModeAttributeType)
	 */
	@Test
	public void savePaymentModeAttributeType_shouldSaveAndReturnAttributeType() {
		PaymentModeAttributeType type = service.getPaymentModeAttributeType(0);
		assertNotNull(type);
		type.setName("Updated Name");
		
		PaymentModeAttributeType saved = service.savePaymentModeAttributeType(type);
		Context.flushSession();
		
		assertNotNull(saved);
		assertEquals("Updated Name", saved.getName());
		
		PaymentModeAttributeType fetched = service.getPaymentModeAttributeType(0);
		assertEquals("Updated Name", fetched.getName());
	}
	
	/**
	 * @see PaymentModeAttributeTypeServiceImpl#savePaymentModeAttributeType(PaymentModeAttributeType)
	 */
	@Test
	public void savePaymentModeAttributeType_shouldThrowIfNull() {
		assertThrows(IllegalArgumentException.class, () -> service.savePaymentModeAttributeType(null));
	}
	
	/**
	 * @see PaymentModeAttributeTypeServiceImpl#purgePaymentModeAttributeType(PaymentModeAttributeType)
	 */
	@Test
	public void purgePaymentModeAttributeType_shouldDeleteAttributeType() {
		PaymentModeAttributeType type = service.getPaymentModeAttributeType(0);
		assertNotNull(type);
		
		service.purgePaymentModeAttributeType(type);
		Context.flushSession();
		
		assertNull(service.getPaymentModeAttributeType(0));
	}
	
	/**
	 * @see PaymentModeAttributeTypeServiceImpl#purgePaymentModeAttributeType(PaymentModeAttributeType)
	 */
	@Test
	public void purgePaymentModeAttributeType_shouldThrowIfNull() {
		assertThrows(IllegalArgumentException.class, () -> service.purgePaymentModeAttributeType(null));
	}
	
	@Test
	public void shouldRequireViewPaymentModesPrivilegeToRead() {
		String uuid = service.getPaymentModeAttributeType(0).getUuid();
		Context.logout();
		
		assertThrows(APIAuthenticationException.class, () -> service.getPaymentModeAttributeType(0));
		assertThrows(APIAuthenticationException.class, () -> service.getPaymentModeAttributeTypeByUuid(uuid));
		assertThrows(APIAuthenticationException.class, () -> service.getAllPaymentModeAttributeTypes(false));
		
		Context.addProxyPrivilege(PrivilegeConstants.VIEW_PAYMENT_MODES);
		try {
			assertNotNull(service.getPaymentModeAttributeType(0));
			assertNotNull(service.getPaymentModeAttributeTypeByUuid(uuid));
			assertFalse(service.getAllPaymentModeAttributeTypes(false).isEmpty());
		}
		finally {
			Context.removeProxyPrivilege(PrivilegeConstants.VIEW_PAYMENT_MODES);
		}
	}
	
	@Test
	public void shouldRequireManagePaymentModesPrivilegeToSave() {
		PaymentModeAttributeType type = service.getPaymentModeAttributeType(0);
		Context.logout();
		
		Context.addProxyPrivilege(PrivilegeConstants.VIEW_PAYMENT_MODES);
		Context.addProxyPrivilege(PrivilegeConstants.PURGE_PAYMENT_MODES);
		try {
			assertThrows(APIAuthenticationException.class, () -> service.savePaymentModeAttributeType(type));
		}
		finally {
			Context.removeProxyPrivilege(PrivilegeConstants.VIEW_PAYMENT_MODES);
			Context.removeProxyPrivilege(PrivilegeConstants.PURGE_PAYMENT_MODES);
		}
		
		Context.addProxyPrivilege(PrivilegeConstants.MANAGE_PAYMENT_MODES);
		try {
			assertDoesNotThrow(() -> service.savePaymentModeAttributeType(type));
		}
		finally {
			Context.removeProxyPrivilege(PrivilegeConstants.MANAGE_PAYMENT_MODES);
		}
	}
	
	@Test
	public void shouldRequirePurgePaymentModesPrivilegeToPurge() {
		PaymentModeAttributeType type = service.getPaymentModeAttributeType(0);
		Context.logout();
		
		Context.addProxyPrivilege(PrivilegeConstants.VIEW_PAYMENT_MODES);
		Context.addProxyPrivilege(PrivilegeConstants.MANAGE_PAYMENT_MODES);
		try {
			assertThrows(APIAuthenticationException.class, () -> service.purgePaymentModeAttributeType(type));
		}
		finally {
			Context.removeProxyPrivilege(PrivilegeConstants.VIEW_PAYMENT_MODES);
			Context.removeProxyPrivilege(PrivilegeConstants.MANAGE_PAYMENT_MODES);
		}
		
		Context.addProxyPrivilege(PrivilegeConstants.PURGE_PAYMENT_MODES);
		try {
			assertDoesNotThrow(() -> service.purgePaymentModeAttributeType(type));
		}
		finally {
			Context.removeProxyPrivilege(PrivilegeConstants.PURGE_PAYMENT_MODES);
		}
	}
	
	@Test
	public void shouldRejectCashierMetadataPrivileges() {
		PaymentModeAttributeType type = service.getPaymentModeAttributeType(0);
		Context.logout();
		
		Context.addProxyPrivilege(PrivilegeConstants.VIEW_METADATA);
		Context.addProxyPrivilege(PrivilegeConstants.MANAGE_METADATA);
		Context.addProxyPrivilege(PrivilegeConstants.PURGE_METADATA);
		try {
			assertThrows(APIAuthenticationException.class, () -> service.getPaymentModeAttributeType(0));
			assertThrows(APIAuthenticationException.class, () -> service.getPaymentModeAttributeTypeByUuid(type.getUuid()));
			assertThrows(APIAuthenticationException.class, () -> service.getAllPaymentModeAttributeTypes(false));
			assertThrows(APIAuthenticationException.class, () -> service.savePaymentModeAttributeType(type));
			assertThrows(APIAuthenticationException.class, () -> service.purgePaymentModeAttributeType(type));
		}
		finally {
			Context.removeProxyPrivilege(PrivilegeConstants.VIEW_METADATA);
			Context.removeProxyPrivilege(PrivilegeConstants.MANAGE_METADATA);
			Context.removeProxyPrivilege(PrivilegeConstants.PURGE_METADATA);
		}
	}
}
