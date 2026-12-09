/**
 * DatatakeGroupManager.java
 *
 * (C) 2026 Dr. Bassler & Co. Managementberatung GmbH
 */
package de.dlr.proseo.dtmgr.rest;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.ConcurrentModificationException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import de.dlr.proseo.dtmgr.rest.model.DatatakeGroupUtil;
import de.dlr.proseo.dtmgr.rest.model.RestDatatake;
import de.dlr.proseo.dtmgr.rest.model.RestDatatakeGroup;
import de.dlr.proseo.logging.logger.ProseoLogger;
import de.dlr.proseo.logging.messages.DatatakeMgrMessage;
import de.dlr.proseo.model.Datatake;
import de.dlr.proseo.model.DatatakeGroup;
import de.dlr.proseo.model.Mission;
import de.dlr.proseo.model.dao.DatatakeGroupRepository;
import de.dlr.proseo.model.dao.DatatakeRepository;
import de.dlr.proseo.model.dao.MissionRepository;
import de.dlr.proseo.model.service.SecurityService;
import de.dlr.proseo.model.util.NotModifiedException;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityNotFoundException;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.TypedQuery;
import jakarta.persistence.criteria.CommonAbstractCriteria;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Order;
import jakarta.persistence.criteria.Path;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;

/**
 * Service methods to query, create, modify and delete datatake groups and to manage the datatakes belonging to them
 *
 * @author Dr. Thomas Bassler supported by Claude
 */
@Component
public class DatatakeGroupManager {

	/** Repository for datatake groups */
	@Autowired
	private DatatakeGroupRepository datatakeGroupRepo;

	/** Repository for datatakes */
	@Autowired
	private DatatakeRepository datatakeRepo;

	/** Repository for missions */
	@Autowired
	private MissionRepository missionRepo;

	/** Common helper methods for the Datatake Manager */
	@Autowired
	private DatatakeMgrHelper helper;

	/** Utility class for user authorizations */
	@Autowired
	private SecurityService securityService;

	/** JPA entity manager */
	@PersistenceContext
	private EntityManager em;

	/** A logger for this class */
	private static ProseoLogger logger = new ProseoLogger(DatatakeGroupManager.class);

	/**
	 * Attributes allowed as sort criteria in "orderBy" (whitelist), mapped to the corresponding path in the query;
	 * no other sort criteria will be accepted, so no client input ever becomes part of the query structure
	 */
	private static final Map<String, Function<Root<DatatakeGroup>, Path<?>>> SORTABLE_ATTRIBUTES;
	static {
		Map<String, Function<Root<DatatakeGroup>, Path<?>>> sortableAttributes = new HashMap<>();
		sortableAttributes.put("id", root -> root.get("id"));
		sortableAttributes.put("dtGroupIdentifier", root -> root.get("dtGroupIdentifier"));
		SORTABLE_ATTRIBUTES = Collections.unmodifiableMap(sortableAttributes);
	}

	/**
	 * Get the datatake groups of the mission the user is logged in to, filtered by datatake group identifier and sensing start
	 * time range of the datatakes in the group
	 *
	 * @param dtGroupIdentifier the (external) datatake group identifier (optional)
	 * @param startTimeFrom earliest sensing start time of a datatake in the group (optional)
	 * @param startTimeTo latest sensing start time of a datatake in the group (optional)
	 * @param recordFrom first record of filtered and ordered result to return (optional, default first)
	 * @param recordTo last record of filtered and ordered result to return (optional, default last)
	 * @param orderBy array of strings containing a column name and an optional sort direction (ASC/DESC), may be empty
	 * @return a list of datatake groups
	 * @throws IllegalArgumentException if the last record number is below the first record number, if the start times
	 *         are invalid or if any of the sort criteria is invalid
	 * @throws EntityNotFoundException if no datatake groups with the given search criteria can be found
	 */
	@Transactional(isolation = Isolation.REPEATABLE_READ, readOnly = true)
	public List<RestDatatakeGroup> getDatatakeGroups(String dtGroupIdentifier, String startTimeFrom, String startTimeTo,
			Long recordFrom, Long recordTo, String[] orderBy) throws IllegalArgumentException, EntityNotFoundException {
		if (logger.isTraceEnabled()) logger.trace(">>> getDatatakeGroups({}, {}, {}, {}, {}, {})", dtGroupIdentifier,
				startTimeFrom, startTimeTo, recordFrom, recordTo, orderBy);

		// Check arguments
		if (null == recordFrom)
			recordFrom = 0L;
		if (null != recordTo && recordTo < recordFrom) {
			throw new IllegalArgumentException(logger.log(DatatakeMgrMessage.BOUNDS_MISMATCH, recordFrom, recordTo));
		}
		Instant[] sensingStartTimes = helper.parseSensingStartTimes(startTimeFrom, startTimeTo, "datatake groups");

		// Get the datatake group list
		List<DatatakeGroup> datatakeGroups = selectDatatakeGroups(dtGroupIdentifier, sensingStartTimes[0], sensingStartTimes[1],
				recordFrom, recordTo, orderBy);

		if (datatakeGroups.isEmpty()) {
			throw new EntityNotFoundException(logger.log(DatatakeMgrMessage.NO_DATATAKE_GROUPS_FOUND, securityService.getMission()));
		}

		// Convert the list to REST datatake groups
		List<RestDatatakeGroup> result = new ArrayList<>();
		for (DatatakeGroup modelDatatakeGroup: datatakeGroups) {
			result.add(DatatakeGroupUtil.toRestDatatakeGroup(modelDatatakeGroup));
		}

		logger.log(DatatakeMgrMessage.DATATAKE_GROUPS_RETRIEVED, result.size(), securityService.getMission());

		return result;
	}

	/**
	 * Count the datatake groups of the mission the user is logged in to, filtered by datatake group identifier and sensing start
	 * time range of the datatakes in the group
	 *
	 * @param dtGroupIdentifier the (external) datatake group identifier (optional)
	 * @param startTimeFrom earliest sensing start time of a datatake in the group (optional)
	 * @param startTimeTo latest sensing start time of a datatake in the group (optional)
	 * @return the number of datatake groups found as string
	 * @throws IllegalArgumentException if the start times are invalid
	 * @throws EntityNotFoundException if no datatake groups with the given search criteria can be found
	 */
	@Transactional(isolation = Isolation.REPEATABLE_READ, readOnly = true)
	public String countDatatakeGroups(String dtGroupIdentifier, String startTimeFrom, String startTimeTo)
			throws IllegalArgumentException, EntityNotFoundException {
		if (logger.isTraceEnabled()) logger.trace(">>> countDatatakeGroups({}, {}, {})", dtGroupIdentifier, startTimeFrom,
				startTimeTo);

		Instant[] sensingStartTimes = helper.parseSensingStartTimes(startTimeFrom, startTimeTo, "datatake groups");

		CriteriaBuilder cb = em.getCriteriaBuilder();
		CriteriaQuery<Long> query = cb.createQuery(Long.class);
		Root<DatatakeGroup> root = query.from(DatatakeGroup.class);
		query.select(cb.count(root)).where(createDatatakeGroupPredicates(cb, query, root, dtGroupIdentifier,
				sensingStartTimes[0], sensingStartTimes[1]));

		Long count = em.createQuery(query).getSingleResult();

		if (null == count || 0 == count) {
			throw new EntityNotFoundException(logger.log(DatatakeMgrMessage.NO_DATATAKE_GROUPS_FOUND, securityService.getMission()));
		}

		logger.log(DatatakeMgrMessage.DATATAKE_GROUPS_COUNTED, count, securityService.getMission());

		return count.toString();
	}

	/**
	 * Find the datatake group with the given database ID
	 *
	 * @param id the database ID of the datatake group
	 * @return the requested datatake group
	 * @throws IllegalArgumentException if no database ID was given
	 * @throws EntityNotFoundException if no datatake group with the given database ID exists
	 * @throws SecurityException if the datatake group does not belong to the mission the user is logged in to
	 */
	@Transactional(isolation = Isolation.REPEATABLE_READ, readOnly = true)
	public RestDatatakeGroup getDatatakeGroupById(Long id) throws IllegalArgumentException, EntityNotFoundException,
			SecurityException {
		if (logger.isTraceEnabled()) logger.trace(">>> getDatatakeGroupById({})", id);

		DatatakeGroup modelDatatakeGroup = findDatatakeGroupForMission(id);

		logger.log(DatatakeMgrMessage.DATATAKE_GROUP_RETRIEVED, id);

		return DatatakeGroupUtil.toRestDatatakeGroup(modelDatatakeGroup);
	}

	/**
	 * Create a datatake group from the given REST datatake group; the datatakes given in the REST datatake group are assigned
	 * to the new group
	 *
	 * @param restDatatakeGroup the datatake group to create (database ID must not be set)
	 * @return the datatake group after persisting, including database ID and version
	 * @throws IllegalArgumentException if mandatory attributes are missing, if a datatake group with the same identifier
	 *         already exists, or if any of the datatakes cannot be found or already belongs to another datatake group
	 * @throws SecurityException if the datatake group does not belong to the mission the user is logged in to
	 */
	@Transactional(isolation = Isolation.REPEATABLE_READ)
	public RestDatatakeGroup createDatatakeGroup(RestDatatakeGroup restDatatakeGroup) throws IllegalArgumentException,
			SecurityException {
		if (logger.isTraceEnabled()) logger.trace(">>> createDatatakeGroup({})",
				(null == restDatatakeGroup ? "null" : restDatatakeGroup.getDtGroupIdentifier()));

		// Check input data (mission authorization first)
		if (null == restDatatakeGroup) {
			throw new IllegalArgumentException(logger.log(DatatakeMgrMessage.DATATAKE_GROUP_DATA_MISSING));
		}
		helper.checkMissionAuthorization(restDatatakeGroup.getMissionCode());

		if (null != restDatatakeGroup.getId() && 0 != restDatatakeGroup.getId()) {
			throw new IllegalArgumentException(logger.log(DatatakeMgrMessage.DATABASE_ID_NOT_ALLOWED, "datatake group"));
		}
		helper.checkFieldSet(restDatatakeGroup.getDtGroupIdentifier(), "dtGroupIdentifier", "datatake group");

		// Make sure the datatake group does not exist yet
		if (datatakeGroupRepo.findByMissionCodeAndIdentifier(restDatatakeGroup.getMissionCode(),
				restDatatakeGroup.getDtGroupIdentifier()).isPresent()) {
			throw new IllegalArgumentException(logger.log(DatatakeMgrMessage.DUPLICATE_DATATAKE_GROUP,
					restDatatakeGroup.getDtGroupIdentifier(), restDatatakeGroup.getMissionCode()));
		}

		// Resolve the datatakes before persisting anything
		Set<Datatake> datatakes = findDatatakes(restDatatakeGroup.getMissionCode(), null, restDatatakeGroup.getDatatakes());

		// Create the datatake group
		DatatakeGroup modelDatatakeGroup = DatatakeGroupUtil.toModelDatatakeGroup(restDatatakeGroup);
		Mission mission = missionRepo.findByCode(restDatatakeGroup.getMissionCode());
		modelDatatakeGroup.setMission(mission);
		modelDatatakeGroup = datatakeGroupRepo.save(modelDatatakeGroup);

		applyDatatakes(modelDatatakeGroup, datatakes);

		logger.log(DatatakeMgrMessage.DATATAKE_GROUP_CREATED, modelDatatakeGroup.getDtGroupIdentifier(), mission.getCode(),
				modelDatatakeGroup.getId());

		return DatatakeGroupUtil.toRestDatatakeGroup(modelDatatakeGroup);
	}

	/**
	 * Update the datatake group with the given database ID from the given REST datatake group; the REST datatake group represents
	 * the complete new state, i. e. datatakes not contained in the REST datatake group will be removed from the group (but not
	 * deleted), datatakes not yet in the group will be added
	 *
	 * @param id the database ID of the datatake group
	 * @param restDatatakeGroup the new state of the datatake group
	 * @return the datatake group after modification (with incremented version)
	 * @throws IllegalArgumentException if no database ID was given, if mandatory attributes are missing, if the changed identifier
	 *         is already used by another datatake group, or if any of the datatakes cannot be found or already belongs to another
	 *         datatake group
	 * @throws EntityNotFoundException if no datatake group with the given database ID exists
	 * @throws SecurityException if the datatake group does not belong to the mission the user is logged in to
	 * @throws ConcurrentModificationException if the datatake group was modified since retrieval by the client
	 * @throws NotModifiedException if applying the REST datatake group would not change any data
	 */
	@Transactional(isolation = Isolation.REPEATABLE_READ)
	public RestDatatakeGroup modifyDatatakeGroup(Long id, RestDatatakeGroup restDatatakeGroup) throws IllegalArgumentException,
			EntityNotFoundException, SecurityException, ConcurrentModificationException, NotModifiedException {
		if (logger.isTraceEnabled()) logger.trace(">>> modifyDatatakeGroup({}, {})", id,
				(null == restDatatakeGroup ? "null" : restDatatakeGroup.getDtGroupIdentifier()));

		// Check input data (mission authorization of existing datatake group first)
		if (null == restDatatakeGroup) {
			throw new IllegalArgumentException(logger.log(DatatakeMgrMessage.DATATAKE_GROUP_DATA_MISSING));
		}
		DatatakeGroup modelDatatakeGroup = findDatatakeGroupForMission(id);
		helper.checkMissionAuthorization(restDatatakeGroup.getMissionCode());

		// Make sure we are allowed to change the datatake group (no intermediate update)
		if (null == restDatatakeGroup.getVersion()
				|| modelDatatakeGroup.getVersion() != restDatatakeGroup.getVersion().intValue()) {
			throw new ConcurrentModificationException(logger.log(DatatakeMgrMessage.CONCURRENT_GROUP_UPDATE, id));
		}
		helper.checkFieldSet(restDatatakeGroup.getDtGroupIdentifier(), "dtGroupIdentifier", "datatake group");

		boolean datatakeGroupChanged = false;

		// Datatake group identifier (must remain unique)
		if (!modelDatatakeGroup.getDtGroupIdentifier().equals(restDatatakeGroup.getDtGroupIdentifier())) {
			Optional<DatatakeGroup> otherDatatakeGroup = datatakeGroupRepo.findByMissionCodeAndIdentifier(
					restDatatakeGroup.getMissionCode(), restDatatakeGroup.getDtGroupIdentifier());
			if (otherDatatakeGroup.isPresent() && !otherDatatakeGroup.get().getId().equals(modelDatatakeGroup.getId())) {
				throw new IllegalArgumentException(logger.log(DatatakeMgrMessage.DUPLICATE_DATATAKE_GROUP,
						restDatatakeGroup.getDtGroupIdentifier(), restDatatakeGroup.getMissionCode()));
			}
			datatakeGroupChanged = true;
			modelDatatakeGroup.setDtGroupIdentifier(restDatatakeGroup.getDtGroupIdentifier());
		}

		// Datatakes
		Set<Datatake> datatakes = findDatatakes(restDatatakeGroup.getMissionCode(), modelDatatakeGroup,
				restDatatakeGroup.getDatatakes());
		if (applyDatatakes(modelDatatakeGroup, datatakes)) {
			datatakeGroupChanged = true;
		}

		// Save datatake group only if anything was actually changed
		if (!datatakeGroupChanged) {
			throw new NotModifiedException(logger.log(DatatakeMgrMessage.DATATAKE_GROUP_NOT_MODIFIED, id));
		}
		modelDatatakeGroup.incrementVersion();
		modelDatatakeGroup = datatakeGroupRepo.save(modelDatatakeGroup);
		logger.log(DatatakeMgrMessage.DATATAKE_GROUP_MODIFIED, id);

		return DatatakeGroupUtil.toRestDatatakeGroup(modelDatatakeGroup);
	}

	/**
	 * Delete the datatake group with the given database ID; the datatakes of the group are not deleted, but only removed
	 * from the group
	 *
	 * @param id the database ID of the datatake group
	 * @throws IllegalArgumentException if no database ID was given
	 * @throws EntityNotFoundException if no datatake group with the given database ID exists
	 * @throws SecurityException if the datatake group does not belong to the mission the user is logged in to
	 */
	@Transactional(isolation = Isolation.REPEATABLE_READ)
	public void deleteDatatakeGroupById(Long id) throws IllegalArgumentException, EntityNotFoundException, SecurityException {
		if (logger.isTraceEnabled()) logger.trace(">>> deleteDatatakeGroupById({})", id);

		DatatakeGroup modelDatatakeGroup = findDatatakeGroupForMission(id);

		// Remove the datatakes from the group (datatakes are the owning side of the association)
		applyDatatakes(modelDatatakeGroup, new HashSet<>());

		datatakeGroupRepo.delete(modelDatatakeGroup);

		logger.log(DatatakeMgrMessage.DATATAKE_GROUP_DELETED, id);
	}

	/**
	 * Add a datatake to the datatake group with the given database ID
	 *
	 * @param id the database ID of the datatake group
	 * @param spacecraftCode the spacecraft code
	 * @param payload the spacecraft payload name
	 * @param datatakeId the (external) datatake ID
	 * @return the datatake group after adding the datatake
	 * @throws IllegalArgumentException if no database ID or incomplete datatake identification was given, or if the datatake
	 *         already belongs to another datatake group
	 * @throws EntityNotFoundException if no datatake group with the given database ID or no such datatake exists
	 * @throws SecurityException if the datatake group does not belong to the mission the user is logged in to
	 * @throws NotModifiedException if the datatake group already contains a datatake with the given datatake ID
	 */
	@Transactional(isolation = Isolation.REPEATABLE_READ)
	public RestDatatakeGroup addDatatake(Long id, String spacecraftCode, String payload, String datatakeId)
			throws IllegalArgumentException, EntityNotFoundException, SecurityException, NotModifiedException {
		if (logger.isTraceEnabled()) logger.trace(">>> addDatatake({}, {}, {}, {})", id, spacecraftCode, payload, datatakeId);

		DatatakeGroup modelDatatakeGroup = findDatatakeGroupForMission(id);

		helper.checkFieldSet(spacecraftCode, "spacecraftCode", "datatake");
		helper.checkFieldSet(payload, "payload", "datatake");
		helper.checkFieldSet(datatakeId, "datatakeId", "datatake");

		// Nothing to do, if the group already contains a datatake with the given datatake ID
		for (Datatake groupDatatake: modelDatatakeGroup.getDatatakes()) {
			if (datatakeId.equals(groupDatatake.getDatatakeId())) {
				throw new NotModifiedException(logger.log(DatatakeMgrMessage.DATATAKE_ALREADY_IN_GROUP, datatakeId, id));
			}
		}

		String missionCode = modelDatatakeGroup.getMission().getCode();
		Optional<Datatake> modelDatatake = datatakeRepo.findByMissionAndPayloadAndId(missionCode, spacecraftCode, payload,
				datatakeId);
		if (modelDatatake.isEmpty()) {
			throw new EntityNotFoundException(logger.log(DatatakeMgrMessage.DATATAKE_NOT_FOUND_FOR_GROUP, spacecraftCode, payload,
					datatakeId));
		}

		Set<Datatake> datatakes = new HashSet<>(modelDatatakeGroup.getDatatakes());
		datatakes.add(checkDatatakeGroup(modelDatatake.get(), modelDatatakeGroup));
		applyDatatakes(modelDatatakeGroup, datatakes);

		modelDatatakeGroup.incrementVersion();
		modelDatatakeGroup = datatakeGroupRepo.save(modelDatatakeGroup);

		logger.log(DatatakeMgrMessage.DATATAKE_ADDED_TO_GROUP, datatakeId, id);

		return DatatakeGroupUtil.toRestDatatakeGroup(modelDatatakeGroup);
	}

	/**
	 * Remove a datatake from the datatake group with the given database ID (the datatake itself is not deleted)
	 *
	 * @param dtid the database ID of the datatake to remove
	 * @param id the database ID of the datatake group
	 * @return the datatake group after removal of the datatake
	 * @throws IllegalArgumentException if no database ID of the datatake group or the datatake was given
	 * @throws EntityNotFoundException if no datatake group with the given database ID exists or if the datatake does not
	 *         belong to the datatake group
	 * @throws SecurityException if the datatake group does not belong to the mission the user is logged in to
	 */
	@Transactional(isolation = Isolation.REPEATABLE_READ)
	public RestDatatakeGroup removeDatatake(Long dtid, Long id) throws IllegalArgumentException, EntityNotFoundException,
			SecurityException {
		if (logger.isTraceEnabled()) logger.trace(">>> removeDatatake({}, {})", dtid, id);

		DatatakeGroup modelDatatakeGroup = findDatatakeGroupForMission(id);

		if (null == dtid || 0 == dtid) {
			throw new IllegalArgumentException(logger.log(DatatakeMgrMessage.DATATAKE_ID_MISSING));
		}

		Set<Datatake> datatakes = new HashSet<>();
		boolean datatakeFound = false;
		for (Datatake modelDatatake: modelDatatakeGroup.getDatatakes()) {
			if (dtid.equals(modelDatatake.getId())) {
				datatakeFound = true;
			} else {
				datatakes.add(modelDatatake);
			}
		}
		if (!datatakeFound) {
			throw new EntityNotFoundException(logger.log(DatatakeMgrMessage.DATATAKE_NOT_IN_GROUP, dtid, id));
		}

		applyDatatakes(modelDatatakeGroup, datatakes);

		modelDatatakeGroup.incrementVersion();
		modelDatatakeGroup = datatakeGroupRepo.save(modelDatatakeGroup);

		logger.log(DatatakeMgrMessage.DATATAKE_REMOVED_FROM_GROUP, dtid, id);

		return DatatakeGroupUtil.toRestDatatakeGroup(modelDatatakeGroup);
	}

	/**
	 * Select datatake groups by the given criteria
	 *
	 * @param dtGroupIdentifier the (external) datatake group identifier (optional)
	 * @param sensingStartTimeFrom earliest sensing start time of a datatake in the group (optional)
	 * @param sensingStartTimeTo latest sensing start time of a datatake in the group (optional)
	 * @param recordFrom first record of filtered and ordered result to return
	 * @param recordTo last record of filtered and ordered result to return (optional)
	 * @param orderBy array of strings containing a column name and an optional sort direction (ASC/DESC), may be null or empty
	 * @return a list of datatake groups ordered as requested, reduced to the record range requested
	 * @throws IllegalArgumentException if any of the sort criteria is invalid
	 */
	private List<DatatakeGroup> selectDatatakeGroups(String dtGroupIdentifier, Instant sensingStartTimeFrom,
			Instant sensingStartTimeTo, Long recordFrom, Long recordTo, String[] orderBy) throws IllegalArgumentException {
		if (logger.isTraceEnabled()) logger.trace(">>> selectDatatakeGroups({}, {}, {}, {}, {}, {})", dtGroupIdentifier,
				sensingStartTimeFrom, sensingStartTimeTo, recordFrom, recordTo, orderBy);

		CriteriaBuilder cb = em.getCriteriaBuilder();
		CriteriaQuery<DatatakeGroup> query = cb.createQuery(DatatakeGroup.class);
		Root<DatatakeGroup> root = query.from(DatatakeGroup.class);

		// Selection criteria (all values are passed as bind parameters by the JPA provider)
		query.select(root).where(createDatatakeGroupPredicates(cb, query, root, dtGroupIdentifier,
				sensingStartTimeFrom, sensingStartTimeTo));

		// Sort criteria (validated against whitelist)
		query.orderBy(createDatatakeGroupOrders(cb, root, orderBy));

		TypedQuery<DatatakeGroup> typedQuery = em.createQuery(query);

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
	 * Create the selection predicates for datatake group queries; the result is restricted to datatake groups of the mission
	 * the user is logged in to; if a sensing start time limit is given, only datatake groups containing at least one datatake
	 * within the time limits are selected
	 *
	 * @param cb the criteria builder to use
	 * @param query the query to create the predicates for (needed for subqueries)
	 * @param root the query root (datatake group)
	 * @param dtGroupIdentifier the (external) datatake group identifier (optional)
	 * @param sensingStartTimeFrom earliest sensing start time of a datatake in the group (optional)
	 * @param sensingStartTimeTo latest sensing start time of a datatake in the group (optional)
	 * @return an array of predicates to be combined by conjunction
	 */
	private Predicate[] createDatatakeGroupPredicates(CriteriaBuilder cb, CommonAbstractCriteria query, Root<DatatakeGroup> root,
			String dtGroupIdentifier, Instant sensingStartTimeFrom, Instant sensingStartTimeTo) {
		if (logger.isTraceEnabled()) logger.trace(">>> createDatatakeGroupPredicates({}, {}, {})", dtGroupIdentifier,
				sensingStartTimeFrom, sensingStartTimeTo);

		List<Predicate> predicates = new ArrayList<>();

		predicates.add(cb.equal(root.get("mission").get("code"), securityService.getMission()));

		if (null != dtGroupIdentifier) {
			predicates.add(cb.equal(root.get("dtGroupIdentifier"), dtGroupIdentifier));
		}

		if (null != sensingStartTimeFrom || null != sensingStartTimeTo) {
			Subquery<Long> subquery = query.subquery(Long.class);
			Root<Datatake> datatake = subquery.from(Datatake.class);

			List<Predicate> datatakePredicates = new ArrayList<>();
			datatakePredicates.add(cb.equal(datatake.get("datatakeGroup"), root));
			if (null != sensingStartTimeFrom) {
				datatakePredicates.add(cb.greaterThanOrEqualTo(datatake.<Instant>get("sensingStartTime"), sensingStartTimeFrom));
			}
			if (null != sensingStartTimeTo) {
				datatakePredicates.add(cb.lessThanOrEqualTo(datatake.<Instant>get("sensingStartTime"), sensingStartTimeTo));
			}
			subquery.select(datatake.get("id")).where(datatakePredicates.toArray(new Predicate[0]));

			predicates.add(cb.exists(subquery));
		}

		return predicates.toArray(new Predicate[0]);
	}

	/**
	 * Create the sort orders for datatake group queries from the "orderBy" request parameter; each entry must consist of an
	 * attribute name from the list of sortable attributes, optionally followed by white space and a sort direction (ASC/DESC,
	 * case-insensitive)
	 *
	 * @param cb the criteria builder to use
	 * @param root the query root (datatake group)
	 * @param orderBy array of strings containing a column name and an optional sort direction (ASC/DESC), may be null or empty
	 * @return a list of sort orders (empty, if no sort criteria were given)
	 * @throws IllegalArgumentException if any of the sort criteria is invalid
	 */
	private List<Order> createDatatakeGroupOrders(CriteriaBuilder cb, Root<DatatakeGroup> root, String[] orderBy)
			throws IllegalArgumentException {
		if (logger.isTraceEnabled()) logger.trace(">>> createDatatakeGroupOrders({})", (Object) orderBy);

		List<Order> orders = new ArrayList<>();

		if (null == orderBy) {
			return orders;
		}

		for (String sortCriterion: orderBy) {
			if (null == sortCriterion || sortCriterion.isBlank()) {
				continue;
			}

			String[] tokens = sortCriterion.trim().split("\\s+");
			Function<Root<DatatakeGroup>, Path<?>> pathFunction = SORTABLE_ATTRIBUTES.get(tokens[0]);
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
	 * Find the datatake group with the given database ID and make sure the user is authorized for the group's mission
	 *
	 * @param id the database ID of the datatake group
	 * @return the datatake group
	 * @throws IllegalArgumentException if no database ID was given
	 * @throws EntityNotFoundException if no datatake group with the given database ID exists
	 * @throws SecurityException if the datatake group does not belong to the mission the user is logged in to
	 */
	private DatatakeGroup findDatatakeGroupForMission(Long id) throws IllegalArgumentException, EntityNotFoundException,
			SecurityException {
		if (logger.isTraceEnabled()) logger.trace(">>> findDatatakeGroupForMission({})", id);

		if (null == id || 0 == id) {
			throw new IllegalArgumentException(logger.log(DatatakeMgrMessage.DATATAKE_GROUP_ID_MISSING));
		}

		Optional<DatatakeGroup> datatakeGroup = datatakeGroupRepo.findById(id);
		if (datatakeGroup.isEmpty()) {
			throw new EntityNotFoundException(logger.log(DatatakeMgrMessage.DATATAKE_GROUP_NOT_FOUND_BY_ID, id));
		}

		helper.checkMissionAuthorization(datatakeGroup.get().getMission().getCode());

		return datatakeGroup.get();
	}

	/**
	 * Find the datatakes for the given REST datatakes (by spacecraft code, payload name and datatake ID) and make sure
	 * they belong to the given mission and either to no datatake group or to the given datatake group
	 *
	 * @param missionCode the mission code of the datatake group
	 * @param modelDatatakeGroup the datatake group the datatakes may already belong to (may be null for a new group)
	 * @param restDatatakes the REST datatakes (may be null)
	 * @return the set of datatakes found (empty, if no datatakes were given)
	 * @throws IllegalArgumentException if any datatake identification is incomplete, if any datatake cannot be found, belongs
	 *         to another mission or to another datatake group
	 */
	private Set<Datatake> findDatatakes(String missionCode, DatatakeGroup modelDatatakeGroup, List<RestDatatake> restDatatakes)
			throws IllegalArgumentException {
		if (logger.isTraceEnabled()) logger.trace(">>> findDatatakes({}, {}, {})", missionCode,
				(null == modelDatatakeGroup ? "null" : modelDatatakeGroup.getId()),
				(null == restDatatakes ? "null" : restDatatakes.size()));

		Set<Datatake> datatakes = new HashSet<>();
		if (null == restDatatakes) {
			return datatakes;
		}

		for (RestDatatake restDatatake: restDatatakes) {
			helper.checkFieldSet(restDatatake, "datatakes[]", "datatake group");
			helper.checkFieldSet(restDatatake.getSpacecraftCode(), "spacecraftCode", "datatake");
			helper.checkFieldSet(restDatatake.getPayloadName(), "payloadName", "datatake");
			helper.checkFieldSet(restDatatake.getDatatakeId(), "datatakeId", "datatake");

			if (null != restDatatake.getMissionCode() && !restDatatake.getMissionCode().equals(missionCode)) {
				throw new IllegalArgumentException(logger.log(DatatakeMgrMessage.DATATAKE_MISSION_MISMATCH,
						restDatatake.getMissionCode(), restDatatake.getDatatakeId(), missionCode));
			}

			Optional<Datatake> modelDatatake = datatakeRepo.findByMissionAndPayloadAndId(missionCode,
					restDatatake.getSpacecraftCode(), restDatatake.getPayloadName(), restDatatake.getDatatakeId());
			if (modelDatatake.isEmpty()) {
				throw new IllegalArgumentException(logger.log(DatatakeMgrMessage.DATATAKE_NOT_FOUND_FOR_GROUP,
						restDatatake.getSpacecraftCode(), restDatatake.getPayloadName(), restDatatake.getDatatakeId()));
			}

			datatakes.add(checkDatatakeGroup(modelDatatake.get(), modelDatatakeGroup));
		}

		return datatakes;
	}

	/**
	 * Make sure the given datatake belongs either to no datatake group or to the given datatake group
	 *
	 * @param modelDatatake the datatake to check
	 * @param modelDatatakeGroup the datatake group the datatake may belong to (may be null)
	 * @return the datatake
	 * @throws IllegalArgumentException if the datatake belongs to another datatake group
	 */
	private Datatake checkDatatakeGroup(Datatake modelDatatake, DatatakeGroup modelDatatakeGroup)
			throws IllegalArgumentException {
		if (logger.isTraceEnabled()) logger.trace(">>> checkDatatakeGroup({}, {})",
				(null == modelDatatake ? "null" : modelDatatake.getId()),
				(null == modelDatatakeGroup ? "null" : modelDatatakeGroup.getId()));

		DatatakeGroup currentGroup = modelDatatake.getDatatakeGroup();
		if (null != currentGroup && !currentGroup.equals(modelDatatakeGroup)) {
			throw new IllegalArgumentException(logger.log(DatatakeMgrMessage.DATATAKE_IN_OTHER_GROUP,
					modelDatatake.getDatatakeId(), currentGroup.getDtGroupIdentifier()));
		}
		return modelDatatake;
	}

	/**
	 * Make the given set of datatakes the datatakes of the datatake group: datatakes not in the set are removed from the group,
	 * datatakes not yet in the group are added; the version of each datatake changed is incremented (the version of the
	 * datatake group is left to the caller)
	 *
	 * @param modelDatatakeGroup the persistent datatake group
	 * @param datatakes the new set of datatakes (already checked)
	 * @return true, if any datatake was added or removed, false otherwise
	 */
	private boolean applyDatatakes(DatatakeGroup modelDatatakeGroup, Set<Datatake> datatakes) {
		if (logger.isTraceEnabled()) logger.trace(">>> applyDatatakes({}, {})",
				(null == modelDatatakeGroup ? "null" : modelDatatakeGroup.getId()),
				(null == datatakes ? "null" : datatakes.size()));

		boolean datatakesChanged = false;

		// Remove datatakes no longer in the group (remove from set before changing the datatake)
		for (Datatake modelDatatake: new ArrayList<>(modelDatatakeGroup.getDatatakes())) {
			if (!datatakes.contains(modelDatatake)) {
				datatakesChanged = true;
				modelDatatakeGroup.getDatatakes().remove(modelDatatake);
				modelDatatake.setDatatakeGroup(null);
				modelDatatake.incrementVersion();
			}
		}

		// Add new datatakes
		for (Datatake modelDatatake: datatakes) {
			if (!modelDatatakeGroup.getDatatakes().contains(modelDatatake)) {
				datatakesChanged = true;
				modelDatatake.setDatatakeGroup(modelDatatakeGroup);
				modelDatatake.incrementVersion();
				modelDatatakeGroup.getDatatakes().add(modelDatatake);
			}
		}

		return datatakesChanged;
	}
}
