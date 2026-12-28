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
import org.hibernate.FlushMode;
import org.hibernate.Session;
import org.hibernate.SessionFactory;
import org.hibernate.query.Query;
import org.openmrs.module.billing.api.BillableServiceService;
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
	
	/**
	 * {@inheritDoc}
	 */
	@Override
	public BillableServiceService.UniqueFields getUniqueFieldsById(@Nonnull Integer id) {
		Session session = sessionFactory.getCurrentSession();
		Query<Object[]> query = session.createQuery(
		    "select b.name, b.shortName, b.retired from BillableService b where b.id = :id", Object[].class);
		query.setParameter("id", id);
		// Avoid flushing pending changes on a managed entity before reading its stored values.
		query.setHibernateFlushMode(FlushMode.MANUAL);
		Object[] row = query.uniqueResult();
		if (row == null) {
			return null;
		}
		return new BillableServiceService.UniqueFields((String) row[0], (String) row[1], (Boolean) row[2]);
	}
	
	private boolean existsActiveByNormalizedField(String fieldName, String value, Integer excludeId) {
		if (StringUtils.isBlank(value)) {
			return false;
		}
		String normalizedTarget = BillableServiceService.normalizeUniqueValue(value);
		Session session = sessionFactory.getCurrentSession();
		CriteriaBuilder cb = session.getCriteriaBuilder();
		CriteriaQuery<String> cq = cb.createQuery(String.class);
		Root<BillableService> root = cq.from(BillableService.class);
		
		List<Predicate> predicates = new ArrayList<>();
		predicates.add(cb.isNotNull(root.get(fieldName)));
		predicates.add(cb.equal(root.get("retired"), false));
		if (excludeId != null) {
			predicates.add(cb.notEqual(root.get("id"), excludeId));
		}
		
		// Fetch only the single field column and apply identical Java normalization to both
		// stored and incoming values, avoiding SQL dialect TRIM differences (e.g., MySQL TRIM
		// not stripping tabs/newlines) and LIKE wildcard/escape ambiguities.
		cq.select(root.<String> get(fieldName)).where(predicates.toArray(new Predicate[0]));
		List<String> existingValues = session.createQuery(cq).getResultList();
		for (String existing : existingValues) {
			if (normalizedTarget.equals(BillableServiceService.normalizeUniqueValue(existing))) {
				return true;
			}
		}
		return false;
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
