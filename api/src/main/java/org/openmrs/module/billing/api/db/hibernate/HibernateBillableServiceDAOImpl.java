/*
 * This Source Code Form is subject to the terms of the Mozilla Public License,
 * v. 2.0. If a copy of the MPL was not distributed with this file, You can
 * obtain one at http://mozilla.org/MPL/2.0/. OpenMRS is also distributed under
 * the terms of the Healthcare Disclaimer located at http://openmrs.org/license.
 *
 * Copyright (C) OpenMRS Inc. OpenMRS is a registered trademark and the OpenMRS
 * graphic logo is a trademark of OpenMRS Inc.
 */
package org.openmrs.module.billing.api.db.hibernate;

import lombok.RequiredArgsConstructor;
import org.apache.commons.lang.StringUtils;
import org.hibernate.Session;
import org.hibernate.SessionFactory;
import org.openmrs.module.billing.api.base.PagingInfo;
import org.openmrs.module.billing.api.db.BillableServiceDAO;
import org.openmrs.module.billing.api.model.BillableService;
import org.openmrs.module.billing.api.search.BillableServiceSearch;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import javax.persistence.TypedQuery;
import javax.persistence.criteria.CriteriaBuilder;
import javax.persistence.criteria.CriteriaQuery;
import javax.persistence.criteria.Predicate;
import javax.persistence.criteria.Root;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import static org.openmrs.module.billing.api.db.hibernate.PagingUtil.applyPaging;

@RequiredArgsConstructor
public class HibernateBillableServiceDAOImpl implements BillableServiceDAO {
	
	private final SessionFactory sessionFactory;
	
	/**
	 * {@inheritDoc}
	 */
	@Override
	public BillableService getBillableService(@Nonnull Integer id) {
		return sessionFactory.getCurrentSession().find(BillableService.class, id);
	}
	
	/**
	 * {@inheritDoc}
	 */
	@Override
	public BillableService getBillableServiceByUuid(@Nonnull String uuid) {
		TypedQuery<BillableService> query = sessionFactory.getCurrentSession()
		        .createQuery("select b from BillableService b where b.uuid = :uuid", BillableService.class);
		query.setParameter("uuid", uuid);
		return query.getResultStream().findFirst().orElse(null);
	}
	
	/**
	 * {@inheritDoc}
	 */
	@Override
	public List<BillableService> getBillableServices(@Nonnull BillableServiceSearch billableServiceSearch,
	        PagingInfo pagingInfo) {
		Session session = sessionFactory.getCurrentSession();
		
		CriteriaBuilder cb = session.getCriteriaBuilder();
		CriteriaQuery<BillableService> cq = cb.createQuery(BillableService.class);
		Root<BillableService> root = cq.from(BillableService.class);
		
		List<Predicate> predicates = buildBillServicesSearchPredicate(cb, root, billableServiceSearch);
		
		if (!predicates.isEmpty()) {
			cq.where(predicates.toArray(new Predicate[0]));
		}
		
		TypedQuery<BillableService> query = session.createQuery(cq);
		
		applyPaging(query, pagingInfo, predicates, sessionFactory, BillableService.class);
		
		return query.getResultList();
	}
	
	private List<Predicate> buildBillServicesSearchPredicate(CriteriaBuilder cb, Root<BillableService> root,
	        BillableServiceSearch billableServiceSearch) {
		List<Predicate> predicates = new ArrayList<>();
		
		if (billableServiceSearch.getServiceStatus() != null) {
			predicates.add(cb.equal(root.get("serviceStatus"), billableServiceSearch.getServiceStatus()));
		}
		
		if (StringUtils.isNotEmpty(billableServiceSearch.getServiceCategoryUuid())) {
			predicates
			        .add(cb.equal(root.get("serviceCategory").get("uuid"), billableServiceSearch.getServiceCategoryUuid()));
		}
		
		if (StringUtils.isNotEmpty(billableServiceSearch.getServiceTypeUuid())) {
			predicates.add(cb.equal(root.get("serviceType").get("uuid"), billableServiceSearch.getServiceTypeUuid()));
		}
		
		if (StringUtils.isNotEmpty(billableServiceSearch.getConceptUuid())) {
			predicates.add(cb.equal(root.get("concept").get("uuid"), billableServiceSearch.getConceptUuid()));
		}
		
		if (StringUtils.isNotEmpty(billableServiceSearch.getName())) {
			predicates.add(cb.like(cb.lower(root.get("name")), "%" + billableServiceSearch.getName().toLowerCase() + "%"));
		}
		
		if (StringUtils.isNotEmpty(billableServiceSearch.getShortName())) {
			predicates.add(
			    cb.like(cb.lower(root.get("shortName")), "%" + billableServiceSearch.getShortName().toLowerCase() + "%"));
		}
		
		if (!billableServiceSearch.getIncludeRetired()) {
			predicates.add(cb.equal(root.get("retired"), false));
		}
		
		return predicates;
	}
	
	/**
	 * {@inheritDoc}
	 */
	@Override
	public boolean existsActiveBillableServiceByName(@Nonnull String name, @Nullable Integer excludeId) {
		return existsActiveByNormalizedField("name", name, excludeId);
	}
	
	/**
	 * {@inheritDoc}
	 */
	@Override
	public boolean existsActiveBillableServiceByShortName(@Nonnull String shortName, @Nullable Integer excludeId) {
		return existsActiveByNormalizedField("shortName", shortName, excludeId);
	}
	
	private boolean existsActiveByNormalizedField(String fieldName, String value, Integer excludeId) {
		if (StringUtils.isBlank(value)) {
			return false;
		}
		Session session = sessionFactory.getCurrentSession();
		CriteriaBuilder cb = session.getCriteriaBuilder();
		CriteriaQuery<Long> cq = cb.createQuery(Long.class);
		Root<BillableService> root = cq.from(BillableService.class);
		
		List<Predicate> predicates = new ArrayList<>();
		// Compare trimmed, lowercased values with SQL '=' so LIKE escapes/wildcards (\, %, _)
		// are treated literally across H2 and MySQL.
		predicates.add(cb.equal(cb.lower(cb.trim(root.get(fieldName))), value.trim().toLowerCase(Locale.ROOT)));
		predicates.add(cb.equal(root.get("retired"), false));
		if (excludeId != null) {
			predicates.add(cb.notEqual(root.get("id"), excludeId));
		}
		
		cq.select(cb.count(root)).where(predicates.toArray(new Predicate[0]));
		return session.createQuery(cq).getSingleResult() > 0;
	}
	
	/**
	 * {@inheritDoc}
	 */
	@Override
	public BillableService saveBillableService(@Nonnull BillableService billableService) {
		sessionFactory.getCurrentSession().saveOrUpdate(billableService);
		return billableService;
	}
	
	/**
	 * {@inheritDoc}
	 */
	@Override
	public void purgeBillableService(BillableService billableService) {
		sessionFactory.getCurrentSession().delete(billableService);
	}
}
