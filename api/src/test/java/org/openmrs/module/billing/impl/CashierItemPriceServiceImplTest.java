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

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.openmrs.api.APIAuthenticationException;
import org.openmrs.api.context.Context;
import org.openmrs.module.billing.TestConstants;
import org.openmrs.module.billing.api.CashierItemPriceService;
import org.openmrs.module.billing.api.model.CashierItemPrice;
import org.openmrs.module.billing.api.util.PrivilegeConstants;
import org.openmrs.test.jupiter.BaseModuleContextSensitiveTest;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class CashierItemPriceServiceImplTest extends BaseModuleContextSensitiveTest {
	
	private CashierItemPriceService cashierItemPriceService;
	
	@BeforeEach
	public void setup() {
		cashierItemPriceService = Context.getService(CashierItemPriceService.class);
		executeDataSet(TestConstants.CORE_DATASET2);
		executeDataSet(TestConstants.BASE_DATASET_DIR + "StockOperationType.xml");
		executeDataSet(TestConstants.BASE_DATASET_DIR + "BillableServiceTest.xml");
		executeDataSet(TestConstants.BASE_DATASET_DIR + "PaymentModeTest.xml");
	}
	
	/**
	 * @see CashierItemPriceService#getCashierItemPrice(Integer)
	 */
	@Test
	public void getCashierItemPrice_shouldReturnCashierItemPriceWithSpecificId() {
		CashierItemPrice cashierItemPrice = cashierItemPriceService.getCashierItemPrice(1);
		assertNotNull(cashierItemPrice);
		assertEquals(1, cashierItemPrice.getId());
		assertEquals("Standard Price", cashierItemPrice.getName());
	}
	
	/**
	 * @see CashierItemPriceService#getCashierItemPrice(Integer)
	 */
	@Test
	public void getCashierItemPrice_shouldReturnNullIfIdNotFound() {
		assertNull(cashierItemPriceService.getCashierItemPrice(999));
	}
	
	/**
	 * @see CashierItemPriceService#getCashierItemPriceByUuid(String)
	 */
	@Test
	public void getCashierItemPriceByUuid_shouldReturnCashierItemPriceWithSpecificUuid() {
		CashierItemPrice cashierItemPrice = cashierItemPriceService
		        .getCashierItemPriceByUuid("8631b434-78aa-102b-91a0-001e378eb680");
		assertNotNull(cashierItemPrice);
		assertEquals("8631b434-78aa-102b-91a0-001e378eb680", cashierItemPrice.getUuid());
	}
	
	/**
	 * @see CashierItemPriceService#getCashierItemPriceByUuid(String)
	 */
	@Test
	public void getCashierItemPriceByUuid_shouldReturnNullIfUuidNotFound() {
		assertNull(cashierItemPriceService.getCashierItemPriceByUuid("wrong-uuid"));
	}
	
	/**
	 * @see CashierItemPriceService#saveCashierItemPrice(CashierItemPrice)
	 */
	@Test
	public void saveCashierItemPrice_shouldSaveValidCashierItemPrice() {
		CashierItemPrice cashierItemPrice = new CashierItemPrice();
		cashierItemPrice.setName("Test Cashier Item");
		cashierItemPrice.setPrice(BigDecimal.valueOf(100));
		cashierItemPriceService.saveCashierItemPrice(cashierItemPrice);
	}
	
	/**
	 * @see CashierItemPriceService#saveCashierItemPrice(CashierItemPrice)
	 */
	@Test
	public void saveCashierItemPriceShouldThrowAnIllegalArgumentExceptionIfCashierItemPriceIsNull() {
		assertThrows(IllegalArgumentException.class, () -> cashierItemPriceService.saveCashierItemPrice(null));
	}
	
	/**
	 * @see CashierItemPriceService#retireCashierItemPrice(CashierItemPrice, String)
	 */
	@Test
	public void retireCashierItemPrice_shouldRetireCashierItemPrice() {
		CashierItemPrice cashierItemPrice = cashierItemPriceService.getCashierItemPrice(0);
		assertNotNull(cashierItemPrice);
		assertFalse(cashierItemPrice.getRetired());
		cashierItemPriceService.retireCashierItemPrice(cashierItemPrice, "Retire reason");
		
		CashierItemPrice retiredItemPrice = cashierItemPriceService.getCashierItemPrice(0);
		assertNotNull(retiredItemPrice);
		assertTrue(retiredItemPrice.getRetired());
	}
	
	/**
	 * @see CashierItemPriceService#retireCashierItemPrice(CashierItemPrice, String)
	 */
	@Test
	public void retireCashierItemPrice_shouldThrowIllegalArgumentExceptionIfReasonIsEmpty() {
		CashierItemPrice cashierItemPrice = cashierItemPriceService.getCashierItemPrice(0);
		assertNotNull(cashierItemPrice);
		assertThrows(IllegalArgumentException.class,
		    () -> cashierItemPriceService.retireCashierItemPrice(cashierItemPrice, ""));
	}
	
	/**
	 * @see CashierItemPriceService#unretireCashierItemPrice(CashierItemPrice)
	 */
	@Test
	public void unretireCashierItemPrice_shouldUnretireCashierItemPrice() {
		CashierItemPrice retiredItemPrice = cashierItemPriceService.getCashierItemPrice(2);
		assertNotNull(retiredItemPrice);
		assertTrue(retiredItemPrice.getRetired());
		
		CashierItemPrice cashierItemPrice = cashierItemPriceService.unretireCashierItemPrice(retiredItemPrice);
		assertNotNull(cashierItemPrice);
		assertFalse(cashierItemPrice.getRetired());
	}
	
	/**
	 * @see CashierItemPriceService#purgeCashierItemPrice(CashierItemPrice)
	 */
	@Test
	public void purgeCashierItemPrice_shouldPurgeCashierItemPrice() {
		CashierItemPrice cashierItemPrice = cashierItemPriceService.getCashierItemPrice(0);
		assertNotNull(cashierItemPrice);
		
		cashierItemPriceService.purgeCashierItemPrice(cashierItemPrice);
		
		assertNull(cashierItemPriceService.getCashierItemPrice(0));
	}
	
	/**
	 * @see CashierItemPriceService#getCashierItemPrices(boolean)
	 */
	@Test
	public void getCashierItemPrices_shouldReturnAllCashierItemPrices() {
		List<CashierItemPrice> unretiredItems = cashierItemPriceService.getCashierItemPrices(false);
		assertNotNull(unretiredItems);
		assertEquals(2, unretiredItems.size());
		
		List<CashierItemPrice> allItems = cashierItemPriceService.getCashierItemPrices(true);
		assertNotNull(allItems);
		assertEquals(3, allItems.size());
	}
	
	@Test
	public void shouldRequireViewPrivilegeToRead() {
		String uuid = cashierItemPriceService.getCashierItemPrice(0).getUuid();
		Context.logout();
		
		assertThrows(APIAuthenticationException.class, () -> cashierItemPriceService.getCashierItemPrice(0));
		assertThrows(APIAuthenticationException.class, () -> cashierItemPriceService.getCashierItemPriceByUuid(uuid));
		assertThrows(APIAuthenticationException.class, () -> cashierItemPriceService.getCashierItemPrices(false));
		
		Context.addProxyPrivilege(PrivilegeConstants.VIEW_ITEM_PRICES);
		try {
			assertNotNull(cashierItemPriceService.getCashierItemPrice(0));
			assertNotNull(cashierItemPriceService.getCashierItemPriceByUuid(uuid));
			assertFalse(cashierItemPriceService.getCashierItemPrices(false).isEmpty());
		}
		finally {
			Context.removeProxyPrivilege(PrivilegeConstants.VIEW_ITEM_PRICES);
		}
	}
	
	@Test
	public void shouldRequireManagePrivilegeToSaveAndRetire() {
		CashierItemPrice entity = cashierItemPriceService.getCashierItemPrice(0);
		Context.logout();
		
		Context.addProxyPrivilege(PrivilegeConstants.VIEW_ITEM_PRICES);
		Context.addProxyPrivilege(PrivilegeConstants.PURGE_ITEM_PRICES);
		try {
			assertThrows(APIAuthenticationException.class, () -> cashierItemPriceService.saveCashierItemPrice(entity));
			assertThrows(APIAuthenticationException.class,
			    () -> cashierItemPriceService.retireCashierItemPrice(entity, "reason"));
			assertThrows(APIAuthenticationException.class, () -> cashierItemPriceService.unretireCashierItemPrice(entity));
		}
		finally {
			Context.removeProxyPrivilege(PrivilegeConstants.VIEW_ITEM_PRICES);
			Context.removeProxyPrivilege(PrivilegeConstants.PURGE_ITEM_PRICES);
		}
		
		Context.addProxyPrivilege(PrivilegeConstants.MANAGE_ITEM_PRICES);
		try {
			assertDoesNotThrow(() -> cashierItemPriceService.saveCashierItemPrice(entity));
			assertDoesNotThrow(() -> cashierItemPriceService.retireCashierItemPrice(entity, "reason"));
			assertDoesNotThrow(() -> cashierItemPriceService.unretireCashierItemPrice(entity));
		}
		finally {
			Context.removeProxyPrivilege(PrivilegeConstants.MANAGE_ITEM_PRICES);
		}
	}
	
	@Test
	public void shouldRequirePurgePrivilegeToPurge() {
		CashierItemPrice entity = cashierItemPriceService.getCashierItemPrice(0);
		Context.logout();
		
		Context.addProxyPrivilege(PrivilegeConstants.VIEW_ITEM_PRICES);
		Context.addProxyPrivilege(PrivilegeConstants.MANAGE_ITEM_PRICES);
		try {
			assertThrows(APIAuthenticationException.class, () -> cashierItemPriceService.purgeCashierItemPrice(entity));
		}
		finally {
			Context.removeProxyPrivilege(PrivilegeConstants.VIEW_ITEM_PRICES);
			Context.removeProxyPrivilege(PrivilegeConstants.MANAGE_ITEM_PRICES);
		}
		
		Context.addProxyPrivilege(PrivilegeConstants.PURGE_ITEM_PRICES);
		try {
			assertDoesNotThrow(() -> cashierItemPriceService.purgeCashierItemPrice(entity));
		}
		finally {
			Context.removeProxyPrivilege(PrivilegeConstants.PURGE_ITEM_PRICES);
		}
	}
}
