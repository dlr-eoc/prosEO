/**
 * DatatakeManager.java
 * 
 * (C) 2021 Dr. Bassler & Co. Managementberatung GmbH
 */
package de.dlr.proseo.dtmgr.rest;

import java.time.DateTimeException;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.ConcurrentModificationException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Isolation;

import de.dlr.proseo.model.DataSegment;
import de.dlr.proseo.model.Datatake;
import de.dlr.proseo.model.DatatakeGroup;
import de.dlr.proseo.model.Downlink;
import de.dlr.proseo.model.GroundStation;
import de.dlr.proseo.model.Orbit;
import de.dlr.proseo.model.Payload;
import de.dlr.proseo.model.Spacecraft;
import de.dlr.proseo.model.dao.DatatakeGroupRepository;
import de.dlr.proseo.model.dao.DatatakeRepository;
import de.dlr.proseo.model.dao.DownlinkRepository;
import de.dlr.proseo.model.dao.GroundStationRepository;
import de.dlr.proseo.model.dao.OrbitRepository;
import de.dlr.proseo.model.dao.SpacecraftRepository;
import de.dlr.proseo.dtmgr.rest.model.DatatakeUtil;
import de.dlr.proseo.dtmgr.rest.model.RestDataSegment;
import de.dlr.proseo.dtmgr.rest.model.RestDatatake;
import de.dlr.proseo.dtmgr.rest.model.RestGroundStation;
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

	/** Repository for spacecrafts */
	@Autowired
	private SpacecraftRepository spacecraftRepo;

	/** Repository for orbits */
	@Autowired
	private OrbitRepository orbitRepo;

	/** Repository for datatake groups */
	@Autowired
	private DatatakeGroupRepository datatakeGroupRepo;

	/** Repository for downlinks */
	@Autowired
	private DownlinkRepository downlinkRepo;

	/** Repository for ground stations */
	@Autowired
	private GroundStationRepository groundStationRepo;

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
		
		Instant[] sensingStartTimes = parseSensingStartTimes(startTimeFrom, startTimeTo, datatakeId);

		// Get the datatake list
		List<Datatake> datatakes = selectDatatakes(spacecraftCode, payload, datatakeId, sensingStartTimes[0], sensingStartTimes[1],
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
	 * @throws IllegalArgumentException if no database ID was given
	 * @throws EntityNotFoundException if the spacecraft code or the datatake ID cannot be found
	 * @throws SecurityException if the datatake does not belong to the mission the user is logged in to
	 */
	@Transactional(isolation = Isolation.REPEATABLE_READ)
	public RestDatatake markProcessed(Long id) throws IllegalArgumentException, EntityNotFoundException, SecurityException {
		if (logger.isTraceEnabled()) logger.trace(">>> markProcessed({})", id);
		
		// Get the datatake (checks mission authorization)
		Datatake datatake = findDatatakeForMission(id);

		if (null == datatake.getProcessingTime()) {
			datatake.setProcessingTime(Instant.now());

			logger.log(DatatakeMgrMessage.DATATAKE_PROCESSED,
					datatake.getDatatakeId(), datatake.getSpacecraft().getCode());
		} else {
			logger.log(DatatakeMgrMessage.DATATAKE_ALREADY_PROCESSED,
					datatake.getDatatakeId(), datatake.getSpacecraft().getCode());
		}

		return DatatakeUtil.toRestDatatake(datatake);
	}

	/**
	 * Count the datatakes matching the given selection criteria; only datatakes belonging to the mission the user is logged in to
	 * will be counted
	 *
	 * @param spacecraftCode the spacecraft code (optional)
	 * @param payload the spacecraft payload name (optional)
	 * @param datatakeId the (external) datatake ID (optional)
	 * @param startTimeFrom earliest sensing start time (optional)
	 * @param startTimeTo latest sensing start time (optional)
	 * @return the number of datatakes found as string
	 * @throws IllegalArgumentException if the start times are invalid
	 * @throws EntityNotFoundException if no datatakes with the given search criteria can be found
	 */
	@Transactional(isolation = Isolation.REPEATABLE_READ, readOnly = true)
	public String countDatatakes(String spacecraftCode, String payload, String datatakeId, String startTimeFrom,
			String startTimeTo) throws IllegalArgumentException, EntityNotFoundException {
		if (logger.isTraceEnabled()) logger.trace(">>> countDatatakes({}, {}, {}, {}, {})", spacecraftCode, payload, datatakeId,
				startTimeFrom, startTimeTo);

		Instant[] sensingStartTimes = parseSensingStartTimes(startTimeFrom, startTimeTo, datatakeId);

		CriteriaBuilder cb = em.getCriteriaBuilder();
		CriteriaQuery<Long> query = cb.createQuery(Long.class);
		Root<Datatake> root = query.from(Datatake.class);
		query.select(cb.count(root)).where(createDatatakePredicates(cb, root, spacecraftCode, payload, datatakeId,
				sensingStartTimes[0], sensingStartTimes[1]));

		Long count = em.createQuery(query).getSingleResult();

		if (null == count || 0 == count) {
			throw new EntityNotFoundException(logger.log(DatatakeMgrMessage.NO_DATATAKES_FOUND, securityService.getMission()));
		}

		logger.log(DatatakeMgrMessage.DATATAKES_COUNTED, count, securityService.getMission());

		return count.toString();
	}

	/**
	 * Find the datatake with the given database ID
	 *
	 * @param id the database ID of the datatake
	 * @return the requested datatake
	 * @throws IllegalArgumentException if no database ID was given
	 * @throws EntityNotFoundException if no datatake with the given database ID exists
	 * @throws SecurityException if the datatake does not belong to the mission the user is logged in to
	 */
	@Transactional(isolation = Isolation.REPEATABLE_READ, readOnly = true)
	public RestDatatake getDatatakeById(Long id) throws IllegalArgumentException, EntityNotFoundException, SecurityException {
		if (logger.isTraceEnabled()) logger.trace(">>> getDatatakeById({})", id);

		Datatake datatake = findDatatakeForMission(id);

		logger.log(DatatakeMgrMessage.DATATAKE_RETRIEVED, id);

		return DatatakeUtil.toRestDatatake(datatake);
	}

	/**
	 * Create a datatake including its data segments from the given REST datatake
	 *
	 * @param restDatatake the datatake to create (database IDs must not be set)
	 * @return the datatake after persisting, including database IDs and versions
	 * @throws IllegalArgumentException if mandatory attributes are missing or invalid, if referenced objects cannot be found
	 *         or if a datatake with the same identification already exists
	 * @throws SecurityException if the datatake does not belong to the mission the user is logged in to
	 */
	@Transactional(isolation = Isolation.REPEATABLE_READ)
	public RestDatatake createDatatake(RestDatatake restDatatake) throws IllegalArgumentException, SecurityException {
		if (logger.isTraceEnabled()) logger.trace(">>> createDatatake({})",
				(null == restDatatake ? "null" : restDatatake.getSpacecraftCode() + "/" + restDatatake.getDatatakeId()));

		// Check input data (mission authorization first)
		if (null == restDatatake) {
			throw new IllegalArgumentException(logger.log(DatatakeMgrMessage.DATATAKE_DATA_MISSING));
		}
		checkMissionAuthorization(restDatatake.getMissionCode());

		if (null != restDatatake.getId() && 0 != restDatatake.getId()) {
			throw new IllegalArgumentException(logger.log(DatatakeMgrMessage.DATABASE_ID_NOT_ALLOWED, "datatake"));
		}
		for (RestDataSegment restDataSegment: restDatatake.getDataSegments()) {
			if (null != restDataSegment && null != restDataSegment.getId() && 0 != restDataSegment.getId()) {
				throw new IllegalArgumentException(logger.log(DatatakeMgrMessage.DATABASE_ID_NOT_ALLOWED, "data segment"));
			}
		}
		checkMandatoryAttributes(restDatatake);

		// Make sure the datatake does not exist yet
		if (datatakeRepo.findByMissionAndPayloadAndId(restDatatake.getMissionCode(), restDatatake.getSpacecraftCode(),
				restDatatake.getPayloadName(), restDatatake.getDatatakeId()).isPresent()) {
			throw new IllegalArgumentException(logger.log(DatatakeMgrMessage.DUPLICATE_DATATAKE,
					restDatatake.getSpacecraftCode(), restDatatake.getPayloadName(), restDatatake.getDatatakeId()));
		}

		// Convert to model datatake and set object references
		Datatake modelDatatake = toModelDatatake(restDatatake);
		Spacecraft spacecraft = findSpacecraft(restDatatake.getMissionCode(), restDatatake.getSpacecraftCode());
		modelDatatake.setSpacecraft(spacecraft);
		modelDatatake.setPayload(findPayload(spacecraft, restDatatake.getPayloadName()));
		modelDatatake.setOrbit(findOrbit(restDatatake.getMissionCode(), restDatatake.getSpacecraftCode(),
				restDatatake.getOrbitNumber()));
		modelDatatake.setDatatakeGroup(findDatatakeGroup(restDatatake.getMissionCode(), restDatatake.getDtGroupIdentifier()));

		// Resolve object references of the data segments (model segments are matched by segment number)
		Map<Integer, DataSegment> modelSegments = new HashMap<>();
		for (DataSegment modelSegment: modelDatatake.getDataSegments()) {
			modelSegments.put(modelSegment.getSegmentNumber(), modelSegment);
		}
		for (RestDataSegment restDataSegment: restDatatake.getDataSegments()) {
			DataSegment modelSegment = modelSegments.get(restDataSegment.getSegmentNumber().intValue());
			modelSegment.setDownlink(findDownlink(restDatatake.getMissionCode(), restDatatake.getSpacecraftCode(),
					restDataSegment.getDownlinkId()));
			modelSegment.getGroundStations().addAll(findGroundStations(restDataSegment.getGroundStations()));
		}

		// Persist datatake first, then the data segments (owning side of the association)
		List<DataSegment> newSegments = new ArrayList<>(modelDatatake.getDataSegments());
		modelDatatake.getDataSegments().clear();
		modelDatatake = datatakeRepo.save(modelDatatake);

		for (DataSegment modelSegment: newSegments) {
			modelSegment.setDatatake(modelDatatake);
			em.persist(modelSegment);
			modelDatatake.getDataSegments().add(modelSegment);
		}

		logger.log(DatatakeMgrMessage.DATATAKE_CREATED, modelDatatake.getDatatakeId(), spacecraft.getCode(),
				modelDatatake.getId());

		return DatatakeUtil.toRestDatatake(modelDatatake);
	}

	/**
	 * Update the datatake with the given database ID from the given REST datatake; the REST datatake represents the complete
	 * new state, i. e. data segments not contained in the REST datatake will be deleted, data segments not yet present will be
	 * created (data segments are matched by segment number)
	 *
	 * @param id the database ID of the datatake
	 * @param restDatatake the new state of the datatake
	 * @return the datatake after modification (with incremented version, if anything was changed)
	 * @throws IllegalArgumentException if no database ID was given, if mandatory attributes are missing or invalid, if referenced
	 *         objects cannot be found or if the datatake identification (spacecraft, payload, datatake ID) was changed
	 * @throws EntityNotFoundException if no datatake with the given database ID exists
	 * @throws SecurityException if the datatake does not belong to the mission the user is logged in to
	 * @throws ConcurrentModificationException if the datatake or any of its data segments was modified since retrieval
	 *         by the client
	 */
	@Transactional(isolation = Isolation.REPEATABLE_READ)
	public RestDatatake modifyDatatake(Long id, RestDatatake restDatatake) throws IllegalArgumentException,
			EntityNotFoundException, SecurityException, ConcurrentModificationException {
		if (logger.isTraceEnabled()) logger.trace(">>> modifyDatatake({}, {})", id,
				(null == restDatatake ? "null" : restDatatake.getSpacecraftCode() + "/" + restDatatake.getDatatakeId()));

		// Check input data (mission authorization first)
		if (null == restDatatake) {
			throw new IllegalArgumentException(logger.log(DatatakeMgrMessage.DATATAKE_DATA_MISSING));
		}
		checkMissionAuthorization(restDatatake.getMissionCode());

		Datatake modelDatatake = findDatatakeForMission(id);

		// Make sure we are allowed to change the datatake (no intermediate update)
		if (null == restDatatake.getVersion() || modelDatatake.getVersion() != restDatatake.getVersion().intValue()) {
			throw new ConcurrentModificationException(logger.log(DatatakeMgrMessage.CONCURRENT_UPDATE, id));
		}
		checkMandatoryAttributes(restDatatake);
		Datatake changedDatatake = toModelDatatake(restDatatake);

		boolean datatakeChanged = false;

		// Datatake identification must not be changed
		if (!modelDatatake.getSpacecraft().getCode().equals(restDatatake.getSpacecraftCode())
				|| !modelDatatake.getPayload().getName().equals(restDatatake.getPayloadName())
				|| !modelDatatake.getDatatakeId().equals(restDatatake.getDatatakeId())) {
			throw new IllegalArgumentException(logger.log(DatatakeMgrMessage.DATATAKE_IDENTIFICATION_CHANGED, id,
					modelDatatake.getSpacecraft().getCode(), modelDatatake.getPayload().getName(), modelDatatake.getDatatakeId()));
		}

		// Object references
		Orbit orbit = findOrbit(restDatatake.getMissionCode(), restDatatake.getSpacecraftCode(), restDatatake.getOrbitNumber());
		if (!Objects.equals(modelDatatake.getOrbit(), orbit)) {
			datatakeChanged = true;
			modelDatatake.setOrbit(orbit);
		}
		DatatakeGroup datatakeGroup = findDatatakeGroup(restDatatake.getMissionCode(), restDatatake.getDtGroupIdentifier());
		if (!Objects.equals(modelDatatake.getDatatakeGroup(), datatakeGroup)) {
			datatakeChanged = true;
			modelDatatake.setDatatakeGroup(datatakeGroup);
		}

		// Scalar attributes
		if (!Objects.equals(modelDatatake.getInstrumentMode(), changedDatatake.getInstrumentMode())) {
			datatakeChanged = true;
			modelDatatake.setInstrumentMode(changedDatatake.getInstrumentMode());
		}
		if (!Objects.equals(modelDatatake.getSensingStartTime(), changedDatatake.getSensingStartTime())) {
			datatakeChanged = true;
			modelDatatake.setSensingStartTime(changedDatatake.getSensingStartTime());
		}
		if (!Objects.equals(modelDatatake.getDatatakeDuration(), changedDatatake.getDatatakeDuration())) {
			datatakeChanged = true;
			modelDatatake.setDatatakeDuration(changedDatatake.getDatatakeDuration());
		}
		if (!Objects.equals(modelDatatake.getIsComplete(), changedDatatake.getIsComplete())) {
			datatakeChanged = true;
			modelDatatake.setIsComplete(changedDatatake.getIsComplete());
		}
		if (!Objects.equals(modelDatatake.getDeliveryStopTime(), changedDatatake.getDeliveryStopTime())) {
			datatakeChanged = true;
			modelDatatake.setDeliveryStopTime(changedDatatake.getDeliveryStopTime());
		}
		if (!Objects.equals(modelDatatake.getProcessingTime(), changedDatatake.getProcessingTime())) {
			datatakeChanged = true;
			modelDatatake.setProcessingTime(changedDatatake.getProcessingTime());
		}
		if (!new HashMap<>(modelDatatake.getParameters()).equals(changedDatatake.getParameters())) {
			datatakeChanged = true;
			modelDatatake.getParameters().clear();
			modelDatatake.getParameters().putAll(changedDatatake.getParameters());
		}

		// Data segments
		if (modifyDataSegments(modelDatatake, changedDatatake, restDatatake)) {
			datatakeChanged = true;
		}

		// Save datatake only if anything was actually changed
		if (datatakeChanged) {
			modelDatatake.incrementVersion();
			modelDatatake = datatakeRepo.save(modelDatatake);
			logger.log(DatatakeMgrMessage.DATATAKE_MODIFIED, id);
		}

		return DatatakeUtil.toRestDatatake(modelDatatake);
	}

	/**
	 * Delete the datatake with the given database ID including its data segments
	 *
	 * @param id the database ID of the datatake
	 * @throws IllegalArgumentException if no database ID was given
	 * @throws EntityNotFoundException if no datatake with the given database ID exists
	 * @throws SecurityException if the datatake does not belong to the mission the user is logged in to
	 */
	@Transactional(isolation = Isolation.REPEATABLE_READ)
	public void deleteDatatakeById(Long id) throws IllegalArgumentException, EntityNotFoundException, SecurityException {
		if (logger.isTraceEnabled()) logger.trace(">>> deleteDatatakeById({})", id);

		Datatake modelDatatake = findDatatakeForMission(id);

		// Delete data segments first (owning side of the association)
		for (DataSegment modelSegment: new ArrayList<>(modelDatatake.getDataSegments())) {
			modelDatatake.getDataSegments().remove(modelSegment);
			em.remove(modelSegment);
		}

		datatakeRepo.delete(modelDatatake);

		logger.log(DatatakeMgrMessage.DATATAKE_DELETED, id);
	}

	/**
	 * Apply the data segments of the changed datatake to the model datatake: segments are matched by segment number; segments
	 * missing in the changed datatake are deleted, new segments are created, existing segments are updated
	 *
	 * @param modelDatatake the persistent datatake
	 * @param changedDatatake the datatake converted from the REST input (not persistent)
	 * @param restDatatake the REST input (for resolving object references)
	 * @return true, if any data segment was created, modified or deleted, false otherwise
	 * @throws IllegalArgumentException if any referenced downlink or ground station cannot be found
	 * @throws ConcurrentModificationException if any data segment was modified since retrieval by the client
	 */
	private boolean modifyDataSegments(Datatake modelDatatake, Datatake changedDatatake, RestDatatake restDatatake)
			throws IllegalArgumentException, ConcurrentModificationException {
		if (logger.isTraceEnabled()) logger.trace(">>> modifyDataSegments({}, {}, {})",
				(null == modelDatatake ? "null" : modelDatatake.getId()),
				(null == changedDatatake ? "null" : changedDatatake.getDatatakeId()),
				(null == restDatatake ? "null" : restDatatake.getDatatakeId()));

		boolean segmentsChanged = false;

		Map<Integer, DataSegment> modelSegments = new HashMap<>();
		for (DataSegment modelSegment: modelDatatake.getDataSegments()) {
			modelSegments.put(modelSegment.getSegmentNumber(), modelSegment);
		}
		Map<Integer, DataSegment> changedSegments = new HashMap<>();
		for (DataSegment changedSegment: changedDatatake.getDataSegments()) {
			changedSegments.put(changedSegment.getSegmentNumber(), changedSegment);
		}

		// Delete segments not contained in the changed datatake
		for (DataSegment modelSegment: modelSegments.values()) {
			if (!changedSegments.containsKey(modelSegment.getSegmentNumber())) {
				segmentsChanged = true;
				modelDatatake.getDataSegments().remove(modelSegment);
				em.remove(modelSegment);
			}
		}

		// Create or update the remaining segments
		for (RestDataSegment restDataSegment: restDatatake.getDataSegments()) {
			Integer segmentNumber = restDataSegment.getSegmentNumber().intValue();
			DataSegment changedSegment = changedSegments.get(segmentNumber);
			Downlink downlink = findDownlink(restDatatake.getMissionCode(), restDatatake.getSpacecraftCode(),
					restDataSegment.getDownlinkId());
			List<GroundStation> groundStations = findGroundStations(restDataSegment.getGroundStations());

			DataSegment modelSegment = modelSegments.get(segmentNumber);
			if (null == modelSegment) {
				// New segment
				segmentsChanged = true;
				changedSegment.setId(null);
				changedSegment.setDatatake(modelDatatake);
				changedSegment.setDownlink(downlink);
				changedSegment.getGroundStations().clear();
				changedSegment.getGroundStations().addAll(groundStations);
				em.persist(changedSegment);
				modelDatatake.getDataSegments().add(changedSegment);
				continue;
			}

			// Existing segment: make sure we are allowed to change it (no intermediate update)
			if (null != restDataSegment.getVersion() && modelSegment.getVersion() != restDataSegment.getVersion().intValue()) {
				throw new ConcurrentModificationException(logger.log(DatatakeMgrMessage.CONCURRENT_SEGMENT_UPDATE,
						segmentNumber, modelDatatake.getId()));
			}

			boolean segmentChanged = false;
			if (!Objects.equals(modelSegment.getSensingStartTime(), changedSegment.getSensingStartTime())) {
				segmentChanged = true;
				modelSegment.setSensingStartTime(changedSegment.getSensingStartTime());
			}
			if (!Objects.equals(modelSegment.getSegmentDuration(), changedSegment.getSegmentDuration())) {
				segmentChanged = true;
				modelSegment.setSegmentDuration(changedSegment.getSegmentDuration());
			}
			if (!Objects.equals(modelSegment.getDownlinkStart(), changedSegment.getDownlinkStart())) {
				segmentChanged = true;
				modelSegment.setDownlinkStart(changedSegment.getDownlinkStart());
			}
			if (!Objects.equals(modelSegment.getDownlinkStop(), changedSegment.getDownlinkStop())) {
				segmentChanged = true;
				modelSegment.setDownlinkStop(changedSegment.getDownlinkStop());
			}
			if (!Objects.equals(modelSegment.getChannel(), changedSegment.getChannel())) {
				segmentChanged = true;
				modelSegment.setChannel(changedSegment.getChannel());
			}
			if (!Objects.equals(modelSegment.getDownlink(), downlink)) {
				segmentChanged = true;
				modelSegment.setDownlink(downlink);
			}
			// Compare as plain list (Hibernate's PersistentBag compares by object identity only)
			if (!new ArrayList<>(modelSegment.getGroundStations()).equals(groundStations)) {
				segmentChanged = true;
				modelSegment.getGroundStations().clear();
				modelSegment.getGroundStations().addAll(groundStations);
			}

			if (segmentChanged) {
				segmentsChanged = true;
				modelSegment.incrementVersion();
			}
		}

		return segmentsChanged;
	}

	/**
	 * Find the datatake with the given database ID and make sure the user is authorized for the datatake's mission
	 *
	 * @param id the database ID of the datatake
	 * @return the datatake
	 * @throws IllegalArgumentException if no database ID was given
	 * @throws EntityNotFoundException if no datatake with the given database ID exists
	 * @throws SecurityException if the datatake does not belong to the mission the user is logged in to
	 */
	private Datatake findDatatakeForMission(Long id) throws IllegalArgumentException, EntityNotFoundException, SecurityException {
		if (logger.isTraceEnabled()) logger.trace(">>> findDatatakeForMission({})", id);

		if (null == id || 0 == id) {
			throw new IllegalArgumentException(logger.log(DatatakeMgrMessage.DATATAKE_ID_MISSING));
		}

		Optional<Datatake> datatake = datatakeRepo.findById(id);
		if (datatake.isEmpty()) {
			throw new EntityNotFoundException(logger.log(DatatakeMgrMessage.DATATAKE_NOT_FOUND,
					id, securityService.getMission()));
		}

		checkMissionAuthorization(datatake.get().getSpacecraft().getMission().getCode());

		return datatake.get();
	}

	/**
	 * Make sure the user is authorized for the given mission
	 *
	 * @param missionCode the mission code to check
	 * @throws IllegalArgumentException if no mission code was given
	 * @throws SecurityException if the user is not logged in to the given mission
	 */
	private void checkMissionAuthorization(String missionCode) throws IllegalArgumentException, SecurityException {
		if (logger.isTraceEnabled()) logger.trace(">>> checkMissionAuthorization({})", missionCode);

		if (null == missionCode || missionCode.isBlank()) {
			throw new IllegalArgumentException(logger.log(GeneralMessage.FIELD_NOT_SET, "missionCode", "datatake"));
		}
		if (!securityService.isAuthorizedForMission(missionCode)) {
			throw new SecurityException(logger.log(GeneralMessage.ILLEGAL_CROSS_MISSION_ACCESS,
					missionCode, securityService.getMission()));
		}
	}

	/**
	 * Check that all mandatory attributes of the REST datatake and its data segments are set, that the data segments belong
	 * to the datatake and that the segment numbers are unique
	 *
	 * @param restDatatake the REST datatake to check
	 * @throws IllegalArgumentException if any of the checks fails
	 */
	private void checkMandatoryAttributes(RestDatatake restDatatake) throws IllegalArgumentException {
		if (logger.isTraceEnabled()) logger.trace(">>> checkMandatoryAttributes({})",
				(null == restDatatake ? "null" : restDatatake.getDatatakeId()));

		checkFieldSet(restDatatake.getSpacecraftCode(), "spacecraftCode", "datatake");
		checkFieldSet(restDatatake.getPayloadName(), "payloadName", "datatake");
		checkFieldSet(restDatatake.getDatatakeId(), "datatakeId", "datatake");
		checkFieldSet(restDatatake.getSensingStartTime(), "sensingStartTime", "datatake");
		checkFieldSet(restDatatake.getDatatakeDuration(), "datatakeDuration", "datatake");
		checkFieldSet(restDatatake.getIsComplete(), "isComplete", "datatake");

		Set<Long> segmentNumbers = new HashSet<>();
		for (RestDataSegment restDataSegment: restDatatake.getDataSegments()) {
			checkFieldSet(restDataSegment, "dataSegments[]", "datatake");
			checkFieldSet(restDataSegment.getSegmentNumber(), "segmentNumber", "data segment");
			checkFieldSet(restDataSegment.getSensingStartTime(), "sensingStartTime", "data segment");
			checkFieldSet(restDataSegment.getSegmentDuration(), "segmentDuration", "data segment");

			if (!Objects.equals(restDatatake.getMissionCode(), restDataSegment.getMissionCode())
					|| !Objects.equals(restDatatake.getSpacecraftCode(), restDataSegment.getSpacecraftCode())
					|| !Objects.equals(restDatatake.getPayloadName(), restDataSegment.getPayloadName())
					|| !Objects.equals(restDatatake.getDatatakeId(), restDataSegment.getDatatakeId())) {
				throw new IllegalArgumentException(logger.log(DatatakeMgrMessage.SEGMENT_DATATAKE_MISMATCH,
						restDataSegment.getSegmentNumber(), restDatatake.getDatatakeId()));
			}
			if (!segmentNumbers.add(restDataSegment.getSegmentNumber())) {
				throw new IllegalArgumentException(logger.log(DatatakeMgrMessage.DUPLICATE_SEGMENT_NUMBER,
						restDataSegment.getSegmentNumber(), restDatatake.getDatatakeId()));
			}
			if (null != restDataSegment.getId() && 0 != restDataSegment.getId() && null == restDataSegment.getVersion()) {
				throw new IllegalArgumentException(logger.log(GeneralMessage.FIELD_NOT_SET, "version", "data segment"));
			}
		}
	}

	/**
	 * Make sure a mandatory field is set
	 *
	 * @param value the field value
	 * @param fieldName the name of the field
	 * @param context the object the field belongs to
	 * @throws IllegalArgumentException if the field value is null or a blank string
	 */
	private void checkFieldSet(Object value, String fieldName, String context) throws IllegalArgumentException {
		if (null == value || (value instanceof String && ((String) value).isBlank())) {
			throw new IllegalArgumentException(logger.log(GeneralMessage.FIELD_NOT_SET, fieldName, context));
		}
	}

	/**
	 * Convert a REST datatake into a model datatake, mapping timestamp errors to IllegalArgumentException
	 *
	 * @param restDatatake the REST datatake (mandatory attributes already checked)
	 * @return the model datatake (without object references)
	 * @throws IllegalArgumentException if any timestamp or parameter is invalid
	 */
	private Datatake toModelDatatake(RestDatatake restDatatake) throws IllegalArgumentException {
		if (logger.isTraceEnabled()) logger.trace(">>> toModelDatatake({})",
				(null == restDatatake ? "null" : restDatatake.getDatatakeId()));

		try {
			return DatatakeUtil.toModelDatatake(restDatatake);
		} catch (DateTimeException e) {
			throw new IllegalArgumentException(logger.log(DatatakeMgrMessage.INVALID_TIMESTAMP,
					restDatatake.getDatatakeId(), e.getMessage()));
		}
	}

	/**
	 * Find the spacecraft with the given code in the given mission
	 *
	 * @param missionCode the mission code
	 * @param spacecraftCode the spacecraft code
	 * @return the spacecraft
	 * @throws IllegalArgumentException if no such spacecraft exists
	 */
	private Spacecraft findSpacecraft(String missionCode, String spacecraftCode) throws IllegalArgumentException {
		if (logger.isTraceEnabled()) logger.trace(">>> findSpacecraft({}, {})", missionCode, spacecraftCode);

		Spacecraft spacecraft = spacecraftRepo.findByMissionAndCode(missionCode, spacecraftCode);
		if (null == spacecraft) {
			throw new IllegalArgumentException(logger.log(DatatakeMgrMessage.INVALID_SPACECRAFT_CODE, spacecraftCode, missionCode));
		}
		return spacecraft;
	}

	/**
	 * Find the payload with the given name on the given spacecraft
	 *
	 * @param spacecraft the spacecraft
	 * @param payloadName the payload name
	 * @return the payload
	 * @throws IllegalArgumentException if no such payload exists
	 */
	private Payload findPayload(Spacecraft spacecraft, String payloadName) throws IllegalArgumentException {
		if (logger.isTraceEnabled()) logger.trace(">>> findPayload({}, {})",
				(null == spacecraft ? "null" : spacecraft.getCode()), payloadName);

		for (Payload payload: spacecraft.getPayloads()) {
			if (payload.getName().equals(payloadName)) {
				return payload;
			}
		}
		throw new IllegalArgumentException(logger.log(DatatakeMgrMessage.INVALID_PAYLOAD, payloadName, spacecraft.getCode()));
	}

	/**
	 * Find the orbit with the given number for the given spacecraft
	 *
	 * @param missionCode the mission code
	 * @param spacecraftCode the spacecraft code
	 * @param orbitNumber the orbit number (optional)
	 * @return the orbit or null, if no orbit number was given
	 * @throws IllegalArgumentException if an orbit number was given, but no such orbit exists
	 */
	private Orbit findOrbit(String missionCode, String spacecraftCode, Long orbitNumber) throws IllegalArgumentException {
		if (logger.isTraceEnabled()) logger.trace(">>> findOrbit({}, {}, {})", missionCode, spacecraftCode, orbitNumber);

		if (null == orbitNumber) {
			return null;
		}
		Orbit orbit = orbitRepo.findByMissionCodeAndSpacecraftCodeAndOrbitNumber(missionCode, spacecraftCode,
				orbitNumber.intValue());
		if (null == orbit) {
			throw new IllegalArgumentException(logger.log(DatatakeMgrMessage.ORBIT_NOT_FOUND, orbitNumber, spacecraftCode));
		}
		return orbit;
	}

	/**
	 * Find the datatake group with the given identifier in the given mission
	 *
	 * @param missionCode the mission code
	 * @param dtGroupIdentifier the datatake group identifier (optional)
	 * @return the datatake group or null, if no identifier was given
	 * @throws IllegalArgumentException if an identifier was given, but no such datatake group exists
	 */
	private DatatakeGroup findDatatakeGroup(String missionCode, String dtGroupIdentifier) throws IllegalArgumentException {
		if (logger.isTraceEnabled()) logger.trace(">>> findDatatakeGroup({}, {})", missionCode, dtGroupIdentifier);

		if (null == dtGroupIdentifier) {
			return null;
		}
		Optional<DatatakeGroup> datatakeGroup = datatakeGroupRepo.findByMissionCodeAndIdentifier(missionCode, dtGroupIdentifier);
		if (datatakeGroup.isEmpty()) {
			throw new IllegalArgumentException(logger.log(DatatakeMgrMessage.DATATAKE_GROUP_NOT_FOUND,
					dtGroupIdentifier, missionCode));
		}
		return datatakeGroup.get();
	}

	/**
	 * Find the downlink with the given ID for the given spacecraft
	 *
	 * @param missionCode the mission code
	 * @param spacecraftCode the spacecraft code
	 * @param downlinkId the (external) downlink ID (optional)
	 * @return the downlink or null, if no downlink ID was given
	 * @throws IllegalArgumentException if a downlink ID was given, but no such downlink exists
	 */
	private Downlink findDownlink(String missionCode, String spacecraftCode, String downlinkId) throws IllegalArgumentException {
		if (logger.isTraceEnabled()) logger.trace(">>> findDownlink({}, {}, {})", missionCode, spacecraftCode, downlinkId);

		if (null == downlinkId) {
			return null;
		}
		Optional<Downlink> downlink = downlinkRepo.findByMissionAndSpacecraftAndId(missionCode, spacecraftCode, downlinkId);
		if (downlink.isEmpty()) {
			throw new IllegalArgumentException(logger.log(DatatakeMgrMessage.DOWNLINK_NOT_FOUND, downlinkId, spacecraftCode));
		}
		return downlink.get();
	}

	/**
	 * Find the ground stations for the given REST ground stations (by station ID)
	 *
	 * @param restGroundStations the REST ground stations (may be null)
	 * @return a list of ground stations in the order given (empty, if no ground stations were given)
	 * @throws IllegalArgumentException if any of the ground stations cannot be found
	 */
	private List<GroundStation> findGroundStations(List<RestGroundStation> restGroundStations) throws IllegalArgumentException {
		if (logger.isTraceEnabled()) logger.trace(">>> findGroundStations({})",
				(null == restGroundStations ? "null" : restGroundStations.size()));

		List<GroundStation> groundStations = new ArrayList<>();
		if (null == restGroundStations) {
			return groundStations;
		}
		for (RestGroundStation restGroundStation: restGroundStations) {
			String stationId = (null == restGroundStation ? null : restGroundStation.getStationId());
			Optional<GroundStation> groundStation = (null == stationId ? Optional.empty()
					: groundStationRepo.findByStationId(stationId));
			if (groundStation.isEmpty()) {
				throw new IllegalArgumentException(logger.log(DatatakeMgrMessage.GROUND_STATION_NOT_FOUND, stationId));
			}
			groundStations.add(groundStation.get());
		}
		return groundStations;
	}

	/**
	 * Parse the given sensing start time limits
	 *
	 * @param startTimeFrom earliest sensing start time (optional)
	 * @param startTimeTo latest sensing start time (optional)
	 * @param datatakeId the (external) datatake ID (optional, for logging only)
	 * @return an array of two instants (lower and upper limit, either may be null)
	 * @throws IllegalArgumentException if any of the time limits is invalid or the lower limit is after the upper limit
	 */
	private Instant[] parseSensingStartTimes(String startTimeFrom, String startTimeTo, String datatakeId)
			throws IllegalArgumentException {
		if (logger.isTraceEnabled()) logger.trace(">>> parseSensingStartTimes({}, {}, {})", startTimeFrom, startTimeTo, datatakeId);

		Instant sensingStartTimeFrom = null, sensingStartTimeTo = null;
		try {
			if (null != startTimeFrom) {
				sensingStartTimeFrom = OrbitTimeFormatter.parseDateTime(startTimeFrom);
			}
			if (null != startTimeTo) {
				sensingStartTimeTo = OrbitTimeFormatter.parseDateTime(startTimeTo);
			}
		} catch (DateTimeParseException e) {
			throw new IllegalArgumentException(
					logger.log(DatatakeMgrMessage.INVALID_START_TIMES, startTimeFrom, startTimeTo, datatakeId));
		}
		if (null != sensingStartTimeFrom && null != sensingStartTimeTo && sensingStartTimeFrom.isAfter(sensingStartTimeTo)) {
			throw new IllegalArgumentException(
					logger.log(DatatakeMgrMessage.INVALID_START_TIMES, startTimeFrom, startTimeTo, datatakeId));
		}

		return new Instant[] { sensingStartTimeFrom, sensingStartTimeTo };
	}
}
