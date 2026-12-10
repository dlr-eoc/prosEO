/**
 * GroundStationManager.java
 *
 * (C) 2026 Dr. Bassler & Co. Managementberatung GmbH
 */
package de.dlr.proseo.dtmgr.rest;

import java.util.ArrayList;
import java.util.Collections;
import java.util.ConcurrentModificationException;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import de.dlr.proseo.dtmgr.rest.model.GroundStationUtil;
import de.dlr.proseo.dtmgr.rest.model.RestGroundStation;
import de.dlr.proseo.logging.logger.ProseoLogger;
import de.dlr.proseo.logging.messages.DatatakeMgrMessage;
import de.dlr.proseo.model.DataSegment;
import de.dlr.proseo.model.Downlink;
import de.dlr.proseo.model.GroundStation;
import de.dlr.proseo.model.OrbitalPass;
import de.dlr.proseo.model.dao.GroundStationRepository;
import de.dlr.proseo.model.util.NotModifiedException;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityNotFoundException;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.TypedQuery;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.Order;
import jakarta.persistence.criteria.Path;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;

/**
 * Service methods to query, create, modify and delete ground stations; ground stations are mission-independent, therefore
 * no mission restrictions or cross-mission access checks apply
 *
 * @author Dr. Thomas Bassler supported by Claude
 */
@Component
public class GroundStationManager {

	/** Escape character for LIKE patterns */
	private static final char LIKE_ESCAPE = '\\';

	/** Repository for ground stations */
	@Autowired
	private GroundStationRepository groundStationRepo;

	/** Common helper methods for the Datatake Manager */
	@Autowired
	private DatatakeMgrHelper helper;

	/** JPA entity manager */
	@PersistenceContext
	private EntityManager em;

	/** A logger for this class */
	private static ProseoLogger logger = new ProseoLogger(GroundStationManager.class);

	/**
	 * Attributes allowed as sort criteria in "orderBy" (whitelist), mapped to the corresponding path in the query;
	 * no other sort criteria will be accepted, so no client input ever becomes part of the query structure
	 */
	private static final Map<String, Function<Root<GroundStation>, Path<?>>> SORTABLE_ATTRIBUTES;
	static {
		Map<String, Function<Root<GroundStation>, Path<?>>> sortableAttributes = new HashMap<>();
		sortableAttributes.put("id", root -> root.get("id"));
		sortableAttributes.put("stationId", root -> root.get("stationId"));
		sortableAttributes.put("stationName", root -> root.get("stationName"));
		SORTABLE_ATTRIBUTES = Collections.unmodifiableMap(sortableAttributes);
	}

	/**
	 * Get the ground stations filtered by station ID and station name
	 *
	 * @param stationId the ground station ID (optional)
	 * @param stationName the ground station name, may contain '*' as a wildcard (optional)
	 * @param recordFrom first record of filtered and ordered result to return (optional, default first)
	 * @param recordTo last record of filtered and ordered result to return (optional, default last)
	 * @param orderBy array of strings containing a column name and an optional sort direction (ASC/DESC), may be empty
	 * @return a list of ground stations
	 * @throws IllegalArgumentException if the last record number is below the first record number or if any of the sort
	 *         criteria is invalid
	 * @throws EntityNotFoundException if no ground stations with the given search criteria can be found
	 */
	@Transactional(isolation = Isolation.REPEATABLE_READ, readOnly = true)
	public List<RestGroundStation> getGroundStations(String stationId, String stationName, Long recordFrom, Long recordTo,
			String[] orderBy) throws IllegalArgumentException, EntityNotFoundException {
		if (logger.isTraceEnabled()) logger.trace(">>> getGroundStations({}, {}, {}, {}, {})", stationId, stationName, recordFrom,
				recordTo, orderBy);

		// Check arguments
		if (null == recordFrom)
			recordFrom = 0L;
		if (null != recordTo && recordTo < recordFrom) {
			throw new IllegalArgumentException(logger.log(DatatakeMgrMessage.BOUNDS_MISMATCH, recordFrom, recordTo));
		}

		// Get the ground station list
		List<GroundStation> groundStations = selectGroundStations(stationId, stationName, recordFrom, recordTo, orderBy);

		if (groundStations.isEmpty()) {
			throw new EntityNotFoundException(logger.log(DatatakeMgrMessage.NO_GROUND_STATIONS_FOUND));
		}

		// Convert the list to REST ground stations
		List<RestGroundStation> result = new ArrayList<>();
		for (GroundStation modelGroundStation: groundStations) {
			result.add(GroundStationUtil.toRestGroundStation(modelGroundStation));
		}

		logger.log(DatatakeMgrMessage.GROUND_STATIONS_RETRIEVED, result.size());

		return result;
	}

	/**
	 * Count the ground stations filtered by station ID and station name
	 *
	 * @param stationId the ground station ID (optional)
	 * @param stationName the ground station name, may contain '*' as a wildcard (optional)
	 * @return the number of ground stations found as string
	 * @throws EntityNotFoundException if no ground stations with the given search criteria can be found
	 */
	@Transactional(isolation = Isolation.REPEATABLE_READ, readOnly = true)
	public String countGroundStations(String stationId, String stationName) throws EntityNotFoundException {
		if (logger.isTraceEnabled()) logger.trace(">>> countGroundStations({}, {})", stationId, stationName);

		CriteriaBuilder cb = em.getCriteriaBuilder();
		CriteriaQuery<Long> query = cb.createQuery(Long.class);
		Root<GroundStation> root = query.from(GroundStation.class);
		query.select(cb.count(root)).where(createGroundStationPredicates(cb, root, stationId, stationName));

		Long count = em.createQuery(query).getSingleResult();

		if (null == count || 0 == count) {
			throw new EntityNotFoundException(logger.log(DatatakeMgrMessage.NO_GROUND_STATIONS_FOUND));
		}

		logger.log(DatatakeMgrMessage.GROUND_STATIONS_COUNTED, count);

		return count.toString();
	}

	/**
	 * Find the ground station with the given database ID
	 *
	 * @param id the database ID of the ground station
	 * @return the requested ground station
	 * @throws IllegalArgumentException if no database ID was given
	 * @throws EntityNotFoundException if no ground station with the given database ID exists
	 */
	@Transactional(isolation = Isolation.REPEATABLE_READ, readOnly = true)
	public RestGroundStation getGroundStationById(Long id) throws IllegalArgumentException, EntityNotFoundException {
		if (logger.isTraceEnabled()) logger.trace(">>> getGroundStationById({})", id);

		GroundStation modelGroundStation = findGroundStation(id);

		logger.log(DatatakeMgrMessage.GROUND_STATION_RETRIEVED, id);

		return GroundStationUtil.toRestGroundStation(modelGroundStation);
	}

	/**
	 * Create a ground station from the given REST ground station
	 *
	 * @param restGroundStation the ground station to create (database ID must not be set)
	 * @return the ground station after persisting, including database ID and version
	 * @throws IllegalArgumentException if mandatory attributes are missing or if a ground station with the same station ID
	 *         already exists
	 */
	@Transactional(isolation = Isolation.REPEATABLE_READ)
	public RestGroundStation createGroundStation(RestGroundStation restGroundStation) throws IllegalArgumentException {
		if (logger.isTraceEnabled()) logger.trace(">>> createGroundStation({})",
				(null == restGroundStation ? "null" : restGroundStation.getStationId()));

		// Check input data
		if (null == restGroundStation) {
			throw new IllegalArgumentException(logger.log(DatatakeMgrMessage.GROUND_STATION_DATA_MISSING));
		}
		if (null != restGroundStation.getId() && 0 != restGroundStation.getId()) {
			throw new IllegalArgumentException(logger.log(DatatakeMgrMessage.DATABASE_ID_NOT_ALLOWED, "ground station"));
		}
		checkMandatoryAttributes(restGroundStation);

		// Make sure the ground station does not exist yet
		if (groundStationRepo.findByStationId(restGroundStation.getStationId()).isPresent()) {
			throw new IllegalArgumentException(logger.log(DatatakeMgrMessage.DUPLICATE_GROUND_STATION,
					restGroundStation.getStationId()));
		}

		GroundStation modelGroundStation = groundStationRepo.save(GroundStationUtil.toModelGroundStation(restGroundStation));

		logger.log(DatatakeMgrMessage.GROUND_STATION_CREATED, modelGroundStation.getStationId(), modelGroundStation.getId());

		return GroundStationUtil.toRestGroundStation(modelGroundStation);
	}

	/**
	 * Update the ground station with the given database ID from the given REST ground station
	 *
	 * @param id the database ID of the ground station
	 * @param restGroundStation the new state of the ground station
	 * @return the ground station after modification (with incremented version)
	 * @throws IllegalArgumentException if no database ID was given, if mandatory attributes are missing or if the changed
	 *         station ID is already used by another ground station
	 * @throws EntityNotFoundException if no ground station with the given database ID exists
	 * @throws ConcurrentModificationException if the ground station was modified since retrieval by the client
	 * @throws NotModifiedException if applying the REST ground station would not change any data
	 */
	@Transactional(isolation = Isolation.REPEATABLE_READ)
	public RestGroundStation modifyGroundStation(Long id, RestGroundStation restGroundStation) throws IllegalArgumentException,
			EntityNotFoundException, ConcurrentModificationException, NotModifiedException {
		if (logger.isTraceEnabled()) logger.trace(">>> modifyGroundStation({}, {})", id,
				(null == restGroundStation ? "null" : restGroundStation.getStationId()));

		// Check input data
		if (null == restGroundStation) {
			throw new IllegalArgumentException(logger.log(DatatakeMgrMessage.GROUND_STATION_DATA_MISSING));
		}
		GroundStation modelGroundStation = findGroundStation(id);

		// Make sure we are allowed to change the ground station (no intermediate update)
		if (null == restGroundStation.getVersion()
				|| modelGroundStation.getVersion() != restGroundStation.getVersion().intValue()) {
			throw new ConcurrentModificationException(logger.log(DatatakeMgrMessage.CONCURRENT_GROUND_STATION_UPDATE, id));
		}
		checkMandatoryAttributes(restGroundStation);

		boolean groundStationChanged = false;

		// Station ID (must remain unique)
		if (!modelGroundStation.getStationId().equals(restGroundStation.getStationId())) {
			Optional<GroundStation> otherGroundStation = groundStationRepo.findByStationId(restGroundStation.getStationId());
			if (otherGroundStation.isPresent() && !otherGroundStation.get().getId().equals(modelGroundStation.getId())) {
				throw new IllegalArgumentException(logger.log(DatatakeMgrMessage.DUPLICATE_GROUND_STATION,
						restGroundStation.getStationId()));
			}
			groundStationChanged = true;
			modelGroundStation.setStationId(restGroundStation.getStationId());
		}

		// Station name
		if (!Objects.equals(modelGroundStation.getStationName(), restGroundStation.getStationName())) {
			groundStationChanged = true;
			modelGroundStation.setStationName(restGroundStation.getStationName());
		}

		// Save ground station only if anything was actually changed
		if (!groundStationChanged) {
			throw new NotModifiedException(logger.log(DatatakeMgrMessage.GROUND_STATION_NOT_MODIFIED, id));
		}
		modelGroundStation.incrementVersion();
		modelGroundStation = groundStationRepo.save(modelGroundStation);
		logger.log(DatatakeMgrMessage.GROUND_STATION_MODIFIED, id);

		return GroundStationUtil.toRestGroundStation(modelGroundStation);
	}

	/**
	 * Delete the ground station with the given database ID; ground stations still referenced by orbital passes of downlinks
	 * or by data segments cannot be deleted
	 *
	 * @param id the database ID of the ground station
	 * @throws IllegalArgumentException if no database ID was given or if the ground station is still referenced
	 * @throws EntityNotFoundException if no ground station with the given database ID exists
	 */
	@Transactional(isolation = Isolation.REPEATABLE_READ)
	public void deleteGroundStationById(Long id) throws IllegalArgumentException, EntityNotFoundException {
		if (logger.isTraceEnabled()) logger.trace(">>> deleteGroundStationById({})", id);

		GroundStation modelGroundStation = findGroundStation(id);

		// Make sure the ground station is not referenced any more
		CriteriaBuilder cb = em.getCriteriaBuilder();

		CriteriaQuery<Long> downlinkQuery = cb.createQuery(Long.class);
		Root<Downlink> downlink = downlinkQuery.from(Downlink.class);
		Join<Downlink, OrbitalPass> pass = downlink.join("passes");
		downlinkQuery.select(cb.countDistinct(downlink)).where(cb.equal(pass.get("groundStation"), modelGroundStation));
		Long downlinkCount = em.createQuery(downlinkQuery).getSingleResult();

		CriteriaQuery<Long> segmentQuery = cb.createQuery(Long.class);
		Root<DataSegment> dataSegment = segmentQuery.from(DataSegment.class);
		Join<DataSegment, GroundStation> segmentGroundStation = dataSegment.join("groundStations");
		segmentQuery.select(cb.countDistinct(dataSegment)).where(cb.equal(segmentGroundStation, modelGroundStation));
		Long segmentCount = em.createQuery(segmentQuery).getSingleResult();

		if (0 < downlinkCount || 0 < segmentCount) {
			throw new IllegalArgumentException(logger.log(DatatakeMgrMessage.GROUND_STATION_IN_USE,
					modelGroundStation.getStationId(), downlinkCount, segmentCount));
		}

		groundStationRepo.delete(modelGroundStation);

		logger.log(DatatakeMgrMessage.GROUND_STATION_DELETED, id);
	}

	/**
	 * Select ground stations by the given criteria
	 *
	 * @param stationId the ground station ID (optional)
	 * @param stationName the ground station name, may contain '*' as a wildcard (optional)
	 * @param recordFrom first record of filtered and ordered result to return (inclusive, numbered from 0)
	 * @param recordTo last record of filtered and ordered result to return (inclusive, optional)
	 * @param orderBy array of strings containing a column name and an optional sort direction (ASC/DESC), may be null or empty
	 * @return a list of ground stations ordered as requested, reduced to the record range requested
	 * @throws IllegalArgumentException if any of the sort criteria is invalid
	 */
	private List<GroundStation> selectGroundStations(String stationId, String stationName, Long recordFrom, Long recordTo,
			String[] orderBy) throws IllegalArgumentException {
		if (logger.isTraceEnabled()) logger.trace(">>> selectGroundStations({}, {}, {}, {}, {})", stationId, stationName,
				recordFrom, recordTo, orderBy);

		CriteriaBuilder cb = em.getCriteriaBuilder();
		CriteriaQuery<GroundStation> query = cb.createQuery(GroundStation.class);
		Root<GroundStation> root = query.from(GroundStation.class);

		// Selection criteria (all values are passed as bind parameters by the JPA provider)
		query.select(root).where(createGroundStationPredicates(cb, root, stationId, stationName));

		// Sort criteria (validated against whitelist)
		query.orderBy(createGroundStationOrders(cb, root, orderBy));

		TypedQuery<GroundStation> typedQuery = em.createQuery(query);

		// Record range (records are numbered from 0, and both limits are inclusive as in the Order Manager,
		// e. g. recordFrom == recordTo == 10 returns exactly record number 10)
		long firstRecord = (null == recordFrom || recordFrom < 0 ? 0L : recordFrom);
		typedQuery.setFirstResult((int) Math.min(firstRecord, Integer.MAX_VALUE));
		if (null != recordTo && 0 <= recordTo) {
			typedQuery.setMaxResults((int) Math.min(recordTo - firstRecord + 1, Integer.MAX_VALUE));
		}

		return typedQuery.getResultList();
	}

	/**
	 * Create the selection predicates for ground station queries (no mission restriction, since ground stations are
	 * mission-independent); a '*' in the station name is a wildcard for any sequence of characters, all other characters
	 * (including the SQL wildcards '%' and '_') are matched literally
	 *
	 * @param cb the criteria builder to use
	 * @param root the query root (ground station)
	 * @param stationId the ground station ID (optional)
	 * @param stationName the ground station name, may contain '*' as a wildcard (optional)
	 * @return an array of predicates to be combined by conjunction
	 */
	private Predicate[] createGroundStationPredicates(CriteriaBuilder cb, Root<GroundStation> root, String stationId,
			String stationName) {
		if (logger.isTraceEnabled()) logger.trace(">>> createGroundStationPredicates({}, {})", stationId, stationName);

		List<Predicate> predicates = new ArrayList<>();

		if (null != stationId) {
			predicates.add(cb.equal(root.get("stationId"), stationId));
		}
		if (null != stationName) {
			if (stationName.contains("*")) {
				String likePattern = stationName
						.replace(String.valueOf(LIKE_ESCAPE), String.valueOf(LIKE_ESCAPE) + LIKE_ESCAPE)
						.replace("%", LIKE_ESCAPE + "%")
						.replace("_", LIKE_ESCAPE + "_")
						.replace('*', '%');
				predicates.add(cb.like(root.get("stationName"), likePattern, LIKE_ESCAPE));
			} else {
				predicates.add(cb.equal(root.get("stationName"), stationName));
			}
		}

		return predicates.toArray(new Predicate[0]);
	}

	/**
	 * Create the sort orders for ground station queries from the "orderBy" request parameter; each entry must consist of an
	 * attribute name from the list of sortable attributes, optionally followed by white space and a sort direction (ASC/DESC,
	 * case-insensitive)
	 *
	 * @param cb the criteria builder to use
	 * @param root the query root (ground station)
	 * @param orderBy array of strings containing a column name and an optional sort direction (ASC/DESC), may be null or empty
	 * @return a list of sort orders (empty, if no sort criteria were given)
	 * @throws IllegalArgumentException if any of the sort criteria is invalid
	 */
	private List<Order> createGroundStationOrders(CriteriaBuilder cb, Root<GroundStation> root, String[] orderBy)
			throws IllegalArgumentException {
		if (logger.isTraceEnabled()) logger.trace(">>> createGroundStationOrders({})", (Object) orderBy);

		List<Order> orders = new ArrayList<>();

		if (null == orderBy) {
			return orders;
		}

		for (String sortCriterion: orderBy) {
			if (null == sortCriterion || sortCriterion.isBlank()) {
				continue;
			}

			String[] tokens = sortCriterion.trim().split("\\s+");
			Function<Root<GroundStation>, Path<?>> pathFunction = SORTABLE_ATTRIBUTES.get(tokens[0]);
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
	 * Find the ground station with the given database ID
	 *
	 * @param id the database ID of the ground station
	 * @return the ground station
	 * @throws IllegalArgumentException if no database ID was given
	 * @throws EntityNotFoundException if no ground station with the given database ID exists
	 */
	private GroundStation findGroundStation(Long id) throws IllegalArgumentException, EntityNotFoundException {
		if (logger.isTraceEnabled()) logger.trace(">>> findGroundStation({})", id);

		if (null == id || 0 == id) {
			throw new IllegalArgumentException(logger.log(DatatakeMgrMessage.GROUND_STATION_ID_MISSING));
		}

		Optional<GroundStation> groundStation = groundStationRepo.findById(id);
		if (groundStation.isEmpty()) {
			throw new EntityNotFoundException(logger.log(DatatakeMgrMessage.GROUND_STATION_NOT_FOUND_BY_ID, id));
		}

		return groundStation.get();
	}

	/**
	 * Check that all mandatory attributes of the REST ground station are set
	 *
	 * @param restGroundStation the REST ground station to check
	 * @throws IllegalArgumentException if any mandatory attribute is missing
	 */
	private void checkMandatoryAttributes(RestGroundStation restGroundStation) throws IllegalArgumentException {
		if (logger.isTraceEnabled()) logger.trace(">>> checkMandatoryAttributes({})",
				(null == restGroundStation ? "null" : restGroundStation.getStationId()));

		helper.checkFieldSet(restGroundStation.getStationId(), "stationId", "ground station");
		helper.checkFieldSet(restGroundStation.getStationName(), "stationName", "ground station");
	}
}
