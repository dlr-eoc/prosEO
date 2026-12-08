/**
 * DatatakeManager.java
 * 
 * (C) 2021 Dr. Bassler & Co. Managementberatung GmbH
 */
package de.dlr.proseo.dtmgr.rest;

import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Isolation;

import de.dlr.proseo.model.Datatake;
import de.dlr.proseo.model.dao.DatatakeRepository;
import de.dlr.proseo.dtmgr.rest.model.DatatakeUtil;
import de.dlr.proseo.dtmgr.rest.model.RestDatatake;
import de.dlr.proseo.logging.logger.ProseoLogger;
import de.dlr.proseo.logging.messages.DatatakeMgrMessage;
import de.dlr.proseo.logging.messages.GeneralMessage;
import de.dlr.proseo.model.service.SecurityService;
import de.dlr.proseo.model.util.OrbitTimeFormatter;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityNotFoundException;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.TypedQuery;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.JoinType;
import jakarta.persistence.criteria.Order;
import jakarta.persistence.criteria.Path;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;

/**
 * Service methods to query the database about datatakes and to mark data segments as received
 * 
 * @author Dr. Thomas Bassler
 */
@Component
public class DatatakeManager {
	
	/** Repository for datatakes */
	@Autowired
	private DatatakeRepository datatakeRepo;

	/** Utility class for user authorizations */
	@Autowired
	private SecurityService securityService;

	/** JPA entity manager */
	@PersistenceContext
	private EntityManager em;

	/** A logger for this class */
	private static ProseoLogger logger = new ProseoLogger(DatatakeManager.class);
	
	/**
	 * Attributes allowed as sort criteria in "orderBy" (whitelist), mapped to the corresponding path in the query;
	 * no other sort criteria will be accepted, so no client input ever becomes part of the query structure
	 */
	private static final Map<String, Function<Root<Datatake>, Path<?>>> SORTABLE_ATTRIBUTES;
	static {
		Map<String, Function<Root<Datatake>, Path<?>>> sortableAttributes = new HashMap<>();
		sortableAttributes.put("id", root -> root.get("id"));
		sortableAttributes.put("datatakeId", root -> root.get("datatakeId"));
		sortableAttributes.put("spacecraft.code", root -> root.get("spacecraft").get("code"));
		sortableAttributes.put("payload.name", root -> root.get("payload").get("name"));
		sortableAttributes.put("orbit.orbitNumber", root -> root.join("orbit", JoinType.LEFT).get("orbitNumber"));
		sortableAttributes.put("instrumentMode", root -> root.get("instrumentMode"));
		sortableAttributes.put("sensingStartTime", root -> root.get("sensingStartTime"));
		sortableAttributes.put("datatakeDuration", root -> root.get("datatakeDuration"));
		sortableAttributes.put("isComplete", root -> root.get("isComplete"));
		sortableAttributes.put("deliveryStopTime", root -> root.get("deliveryStopTime"));
		sortableAttributes.put("processingTime", root -> root.get("processingTime"));
		SORTABLE_ATTRIBUTES = Collections.unmodifiableMap(sortableAttributes);
	}

	/**
	 * Query the database for datatakes matching the given selection criteria
	 * 
	 * @param spacecraftCode the spacecraft code (optional)
	 * @param payload the spacecraft payload name (optional)
	 * @param datatakeId the (external) datatake ID (optional)
	 * @param sensingStartTimeFrom earliest sensing start time (optional)
	 * @param sensingStartTimeTo latest sensing start time (optional)
	 * @param recordFrom first record of filtered and ordered result to return (optional, default first)
	 * @param recordTo last record of filtered and ordered result to return (optional, default last)
	 * @param orderBy array of strings containing a column name and an optional sort direction (ASC/DESC), may be empty
	 * @return a list of datatakes ordered as requested, reduced to the record range requested
	 * @throws IllegalArgumentException if any of the sort criteria is invalid
	 */
	private List<Datatake> selectDatatakes(String spacecraftCode, String payload, String datatakeId, Instant sensingStartTimeFrom,
			Instant sensingStartTimeTo, Long recordFrom, Long recordTo, String[] orderBy) throws IllegalArgumentException {
		if (logger.isTraceEnabled()) logger.trace(">>> selectDatatakes({}, {}, {}, {}, {}, {}, {}, {})", spacecraftCode, payload,
				datatakeId, sensingStartTimeFrom, sensingStartTimeTo, recordFrom, recordTo, orderBy);

		CriteriaBuilder cb = em.getCriteriaBuilder();
		CriteriaQuery<Datatake> query = cb.createQuery(Datatake.class);
		Root<Datatake> root = query.from(Datatake.class);

		// Selection criteria (all values are passed as bind parameters by the JPA provider)
		query.select(root).where(createDatatakePredicates(cb, root, spacecraftCode, payload, datatakeId,
				sensingStartTimeFrom, sensingStartTimeTo));

		// Sort criteria (validated against whitelist)
		query.orderBy(createDatatakeOrders(cb, root, orderBy));

		TypedQuery<Datatake> typedQuery = em.createQuery(query);

		// Record range (record numbers follow the convention of the Order Manager: recordTo is exclusive)
		if (null != recordFrom && 0 <= recordFrom) {
			typedQuery.setFirstResult((int) Math.min(recordFrom, Integer.MAX_VALUE));
		}
		if (null != recordTo && 0 <= recordTo) {
			long firstRecord = (null == recordFrom || recordFrom < 0 ? 0L : recordFrom);
			typedQuery.setMaxResults((int) Math.min(recordTo - firstRecord, Integer.MAX_VALUE));
		}

		return typedQuery.getResultList();
	}

	/**
	 * Create the selection predicates for datatake queries; the result is restricted to datatakes of the mission
	 * the user is logged in to
	 *
	 * @param cb the criteria builder to use
	 * @param root the query root (datatake)
	 * @param spacecraftCode the spacecraft code (optional)
	 * @param payload the spacecraft payload name (optional)
	 * @param datatakeId the (external) datatake ID (optional)
	 * @param sensingStartTimeFrom earliest sensing start time (optional)
	 * @param sensingStartTimeTo latest sensing start time (optional)
	 * @return an array of predicates to be combined by conjunction
	 */
	private Predicate[] createDatatakePredicates(CriteriaBuilder cb, Root<Datatake> root, String spacecraftCode, String payload,
			String datatakeId, Instant sensingStartTimeFrom, Instant sensingStartTimeTo) {
		if (logger.isTraceEnabled()) logger.trace(">>> createDatatakePredicates({}, {}, {}, {}, {})", spacecraftCode, payload,
				datatakeId, sensingStartTimeFrom, sensingStartTimeTo);

		List<Predicate> predicates = new ArrayList<>();
		
		predicates.add(cb.equal(root.get("spacecraft").get("mission").get("code"), securityService.getMission()));

		if (null != spacecraftCode) {
			predicates.add(cb.equal(root.get("spacecraft").get("code"), spacecraftCode));
		}
		if (null != payload) {
			predicates.add(cb.equal(root.get("payload").get("name"), payload));
		}
		if (null != datatakeId) {
			predicates.add(cb.equal(root.get("datatakeId"), datatakeId));
		}
		if (null != sensingStartTimeFrom) {
			predicates.add(cb.greaterThanOrEqualTo(root.<Instant>get("sensingStartTime"), sensingStartTimeFrom));
		}
		if (null != sensingStartTimeTo) {
			predicates.add(cb.lessThanOrEqualTo(root.<Instant>get("sensingStartTime"), sensingStartTimeTo));
		}

		return predicates.toArray(new Predicate[0]);
	}

	/**
	 * Create the sort orders for datatake queries from the "orderBy" request parameter; each entry must consist of an attribute
	 * name from the list of sortable attributes, optionally followed by white space and a sort direction (ASC/DESC, case-insensitive)
	 *
	 * @param cb the criteria builder to use
	 * @param root the query root (datatake)
	 * @param orderBy array of strings containing a column name and an optional sort direction (ASC/DESC), may be null or empty
	 * @return a list of sort orders (empty, if no sort criteria were given)
	 * @throws IllegalArgumentException if any of the sort criteria is invalid
	 */
	private List<Order> createDatatakeOrders(CriteriaBuilder cb, Root<Datatake> root, String[] orderBy)
			throws IllegalArgumentException {
		if (logger.isTraceEnabled()) logger.trace(">>> createDatatakeOrders({})", (Object) orderBy);

		List<Order> orders = new ArrayList<>();

		if (null == orderBy) {
			return orders;
		}

		for (String sortCriterion: orderBy) {
			if (null == sortCriterion || sortCriterion.isBlank()) {
				continue;
			}

			String[] tokens = sortCriterion.trim().split("\\s+");
			Function<Root<Datatake>, Path<?>> pathFunction = SORTABLE_ATTRIBUTES.get(tokens[0]);
			if (null == pathFunction || 2 < tokens.length) {
				throw new IllegalArgumentException(logger.log(DatatakeMgrMessage.INVALID_SORT_CRITERION, sortCriterion));
			}

			boolean ascending = true;
			if (2 == tokens.length) {
				switch (tokens[1].toUpperCase(Locale.ROOT)) {
				case "ASC":
					break;
				case "DESC":
					ascending = false;
					break;
				default:
					throw new IllegalArgumentException(logger.log(DatatakeMgrMessage.INVALID_SORT_CRITERION, sortCriterion));
				}
			}

			Path<?> path = pathFunction.apply(root);
			orders.add(ascending ? cb.asc(path) : cb.desc(path));
		}
		
		return orders;
	}

	/**
	 * Get the datatakes in the database (optionally using a lower and/or upper bound of the datatake ID)
	 * 
	 * @param spacecraftCode the spacecraft code (optional)
	 * @param payload the spacecraft payload name (optional)
	 * @param datatakeId the (external) datatake ID (optional)
	 * @param startTimeFrom earliest sensing start time (optional, default start of mission)
	 * @param startTimeTo latest sensing start time (optional, default end of mission)
	 * @param recordFrom first record of filtered and ordered result to return (optional, default first)
	 * @param recordTo last record of filtered and ordered result to return (optional, default last)
	 * @param orderBy array of strings containing a column name and an optional sort direction (ASC/DESC), may be empty
	 * @return a list of datatakes ordered as requested, reduced to the record range requested
	 * @throws IllegalArgumentException if the last record number is below the first record number, if the start times
	 *         are invalid or if any of the sort criteria is invalid
	 * @throws EntityNotFoundException if no datatakes with the given search criteria can be found
	 */
	@Transactional(isolation = Isolation.REPEATABLE_READ, readOnly = true)
	public List<RestDatatake> getDatatakes(String spacecraftCode, String payload, String datatakeId, String startTimeFrom, String startTimeTo, Long recordFrom, Long recordTo, String[] orderBy)
			throws IllegalArgumentException, EntityNotFoundException {
		if (logger.isTraceEnabled()) logger.trace(">>> getRestDatatakes({}, {}, {}, {}, {}, {}, {}, {})", spacecraftCode, payload, datatakeId, startTimeFrom, startTimeTo, recordFrom, recordTo, orderBy);
		
		// Check arguments
		if (null == recordFrom)
			recordFrom = 0L;
		if (null != recordTo) {
			if (recordTo < recordFrom) {
				throw new IllegalArgumentException(logger.log(DatatakeMgrMessage.BOUNDS_MISMATCH, recordFrom, recordTo));
			}
		}
		
		Instant sensingStartTimeFrom = null, sensingStartTimeTo = null;
		try {
			if (null != startTimeFrom) {
				sensingStartTimeFrom = OrbitTimeFormatter.parseDateTime(startTimeFrom);
			}
			if (null != startTimeTo) {
				sensingStartTimeTo = OrbitTimeFormatter.parseDateTime(startTimeTo); // must be set if startTimeFrom is set
			}
		} catch (DateTimeParseException e) {
			throw new IllegalArgumentException(
					logger.log(DatatakeMgrMessage.INVALID_START_TIMES, startTimeFrom, startTimeTo, datatakeId));
		}
		if (null != startTimeFrom && null != startTimeTo && sensingStartTimeFrom.isAfter(sensingStartTimeTo)) {
			throw new IllegalArgumentException(logger.log(DatatakeMgrMessage.INVALID_START_TIMES, startTimeFrom, startTimeTo));
		}
		
		// Get the datatake list
		List<Datatake> datatakes = selectDatatakes(spacecraftCode, payload, datatakeId, sensingStartTimeFrom, sensingStartTimeTo,
				recordFrom, recordTo, orderBy);
		
		if (null == datatakes || 0 == datatakes.size()) {
			throw new EntityNotFoundException(logger.log(DatatakeMgrMessage.NO_DATATAKES_FOUND, securityService.getMission()));
		}
		
		// Convert the list to RestDatatakes
		List<RestDatatake> result = new ArrayList<>();
		
		for (Datatake modelDatatake: datatakes) {
			RestDatatake restDatatake = DatatakeUtil.toRestDatatake(modelDatatake);
			
			result.add(restDatatake);
		}
		
		logger.log(DatatakeMgrMessage.DATATAKES_RETRIEVED, result.size(), spacecraftCode);
		
		return result;
		
	}

	/**
	 * Mark the datatake with the given datatake ID as processed (sets processing time for L0 product), assuming the mission
	 * code is set due to a user login
	 * 
	 * @param id the database ID of the datatake
	 * @return the updated datatake
	 * @throws EntityNotFoundException if the spacecraft code or the datatake ID cannot be found
	 * @throws SecurityException if the datatake does not belong to the mission the user is logged in to
	 */
	@Transactional(isolation = Isolation.REPEATABLE_READ)
	public RestDatatake markProcessed(Long id) throws EntityNotFoundException, SecurityException {
		if (logger.isTraceEnabled()) logger.trace(">>> markProcessed({})", id);
		
		// Get the datatake
		Optional<Datatake> datatake = datatakeRepo.findById(id);
		if (datatake.isEmpty()) {
			throw new EntityNotFoundException(logger.log(DatatakeMgrMessage.DATATAKE_NOT_FOUND,
					id, securityService.getMission()));
		}
		
		// Ensure the user is authorized for the mission of the datatake
		String datatakeMissionCode = datatake.get().getSpacecraft().getMission().getCode();
		if (!securityService.isAuthorizedForMission(datatakeMissionCode)) {
			throw new SecurityException(logger.log(GeneralMessage.ILLEGAL_CROSS_MISSION_ACCESS,
					datatakeMissionCode, securityService.getMission()));
		}
		
		if (null == datatake.get().getProcessingTime()) {
			datatake.get().setProcessingTime(Instant.now());
			
			logger.log(DatatakeMgrMessage.DATATAKE_PROCESSED,
					datatake.get().getDatatakeId(), datatake.get().getSpacecraft().getCode());
		} else {
			logger.log(DatatakeMgrMessage.DATATAKE_ALREADY_PROCESSED,
					datatake.get().getDatatakeId(), datatake.get().getSpacecraft().getCode());
		}
		
		return DatatakeUtil.toRestDatatake(datatake.get());
	}
}
