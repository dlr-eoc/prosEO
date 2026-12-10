/**
 * DownlinkManager.java
 *
 * (C) 2026 Dr. Bassler & Co. Managementberatung GmbH
 */
package de.dlr.proseo.dtmgr.rest;

import java.time.DateTimeException;
import java.time.Instant;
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
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import de.dlr.proseo.dtmgr.rest.model.DownlinkUtil;
import de.dlr.proseo.dtmgr.rest.model.RestDataSegment;
import de.dlr.proseo.dtmgr.rest.model.RestDownlink;
import de.dlr.proseo.dtmgr.rest.model.RestOrbitalPass;
import de.dlr.proseo.logging.logger.ProseoLogger;
import de.dlr.proseo.logging.messages.DatatakeMgrMessage;
import de.dlr.proseo.model.DataSegment;
import de.dlr.proseo.model.Datatake;
import de.dlr.proseo.model.Downlink;
import de.dlr.proseo.model.OrbitalPass;
import de.dlr.proseo.model.Spacecraft;
import de.dlr.proseo.model.dao.DatatakeRepository;
import de.dlr.proseo.model.dao.DownlinkRepository;
import de.dlr.proseo.model.service.SecurityService;
import de.dlr.proseo.model.util.NotModifiedException;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityNotFoundException;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.TypedQuery;
import jakarta.persistence.criteria.CommonAbstractCriteria;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.Order;
import jakarta.persistence.criteria.Path;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;

/**
 * Service methods to query, create, modify and delete downlinks and to manage the data segments contained in them
 *
 * @author Dr. Thomas Bassler supported by Claude
 */
@Component
public class DownlinkManager {

	/** Repository for downlinks */
	@Autowired
	private DownlinkRepository downlinkRepo;

	/** Repository for datatakes */
	@Autowired
	private DatatakeRepository datatakeRepo;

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
	private static ProseoLogger logger = new ProseoLogger(DownlinkManager.class);

	/**
	 * Attributes allowed as sort criteria in "orderBy" (whitelist), mapped to the corresponding path in the query;
	 * no other sort criteria will be accepted, so no client input ever becomes part of the query structure
	 */
	private static final Map<String, Function<Root<Downlink>, Path<?>>> SORTABLE_ATTRIBUTES;
	static {
		Map<String, Function<Root<Downlink>, Path<?>>> sortableAttributes = new HashMap<>();
		sortableAttributes.put("id", root -> root.get("id"));
		sortableAttributes.put("downlinkId", root -> root.get("downlinkId"));
		sortableAttributes.put("spacecraft.code", root -> root.get("spacecraft").get("code"));
		sortableAttributes.put("isReceived", root -> root.get("isReceived"));
		sortableAttributes.put("receivedSize", root -> root.get("receivedSize"));
		sortableAttributes.put("receptionTime", root -> root.get("receptionTime"));
		SORTABLE_ATTRIBUTES = Collections.unmodifiableMap(sortableAttributes);
	}

	/**
	 * Get the downlinks of the mission the user is logged in to, filtered by spacecraft, ground station, downlink ID and
	 * acquisition start time range of the orbital passes
	 *
	 * @param spacecraftCode the spacecraft code (optional)
	 * @param stationId the ground station ID (optional)
	 * @param downlinkId the (external) downlink ID (optional)
	 * @param startTimeFrom earliest acquisition start time (optional)
	 * @param startTimeTo latest acquisition start time (optional)
	 * @param recordFrom first record of filtered and ordered result to return (optional, default first)
	 * @param recordTo last record of filtered and ordered result to return (optional, default last)
	 * @param orderBy array of strings containing a column name and an optional sort direction (ASC/DESC), may be empty
	 * @return a list of downlinks
	 * @throws IllegalArgumentException if the last record number is below the first record number, if the start times
	 *         are invalid or if any of the sort criteria is invalid
	 * @throws EntityNotFoundException if no downlinks with the given search criteria can be found
	 */
	@Transactional(isolation = Isolation.REPEATABLE_READ, readOnly = true)
	public List<RestDownlink> getDownlinks(String spacecraftCode, String stationId, String downlinkId, String startTimeFrom,
			String startTimeTo, Long recordFrom, Long recordTo, String[] orderBy)
			throws IllegalArgumentException, EntityNotFoundException {
		if (logger.isTraceEnabled()) logger.trace(">>> getDownlinks({}, {}, {}, {}, {}, {}, {}, {})", spacecraftCode, stationId,
				downlinkId, startTimeFrom, startTimeTo, recordFrom, recordTo, orderBy);

		// Check arguments
		if (null == recordFrom)
			recordFrom = 0L;
		if (null != recordTo && recordTo < recordFrom) {
			throw new IllegalArgumentException(logger.log(DatatakeMgrMessage.BOUNDS_MISMATCH, recordFrom, recordTo));
		}
		Instant[] acquisitionStartTimes = helper.parseSensingStartTimes(startTimeFrom, startTimeTo, "downlinks");

		// Get the downlink list
		List<Downlink> downlinks = selectDownlinks(spacecraftCode, stationId, downlinkId, acquisitionStartTimes[0],
				acquisitionStartTimes[1], recordFrom, recordTo, orderBy);

		if (downlinks.isEmpty()) {
			throw new EntityNotFoundException(logger.log(DatatakeMgrMessage.NO_DOWNLINKS_FOUND, securityService.getMission()));
		}

		// Convert the list to REST downlinks
		List<RestDownlink> result = new ArrayList<>();
		for (Downlink modelDownlink: downlinks) {
			result.add(DownlinkUtil.toRestDownlink(modelDownlink));
		}

		logger.log(DatatakeMgrMessage.DOWNLINKS_RETRIEVED, result.size(), securityService.getMission());

		return result;
	}

	/**
	 * Count the downlinks of the mission the user is logged in to, filtered by spacecraft, ground station, downlink ID and
	 * acquisition start time range of the orbital passes
	 *
	 * @param spacecraftCode the spacecraft code (optional)
	 * @param stationId the ground station ID (optional)
	 * @param downlinkId the (external) downlink ID (optional)
	 * @param startTimeFrom earliest acquisition start time (optional)
	 * @param startTimeTo latest acquisition start time (optional)
	 * @return the number of downlinks found as string
	 * @throws IllegalArgumentException if the start times are invalid
	 * @throws EntityNotFoundException if no downlinks with the given search criteria can be found
	 */
	@Transactional(isolation = Isolation.REPEATABLE_READ, readOnly = true)
	public String countDownlinks(String spacecraftCode, String stationId, String downlinkId, String startTimeFrom,
			String startTimeTo) throws IllegalArgumentException, EntityNotFoundException {
		if (logger.isTraceEnabled()) logger.trace(">>> countDownlinks({}, {}, {}, {}, {})", spacecraftCode, stationId,
				downlinkId, startTimeFrom, startTimeTo);

		Instant[] acquisitionStartTimes = helper.parseSensingStartTimes(startTimeFrom, startTimeTo, "downlinks");

		CriteriaBuilder cb = em.getCriteriaBuilder();
		CriteriaQuery<Long> query = cb.createQuery(Long.class);
		Root<Downlink> root = query.from(Downlink.class);
		query.select(cb.count(root)).where(createDownlinkPredicates(cb, query, root, spacecraftCode, stationId, downlinkId,
				acquisitionStartTimes[0], acquisitionStartTimes[1]));

		Long count = em.createQuery(query).getSingleResult();

		if (null == count || 0 == count) {
			throw new EntityNotFoundException(logger.log(DatatakeMgrMessage.NO_DOWNLINKS_FOUND, securityService.getMission()));
		}

		logger.log(DatatakeMgrMessage.DOWNLINKS_COUNTED, count, securityService.getMission());

		return count.toString();
	}

	/**
	 * Find the downlink with the given database ID
	 *
	 * @param id the database ID of the downlink
	 * @return the requested downlink
	 * @throws IllegalArgumentException if no database ID was given
	 * @throws EntityNotFoundException if no downlink with the given database ID exists
	 * @throws SecurityException if the downlink does not belong to the mission the user is logged in to
	 */
	@Transactional(isolation = Isolation.REPEATABLE_READ, readOnly = true)
	public RestDownlink getDownlinkById(Long id) throws IllegalArgumentException, EntityNotFoundException, SecurityException {
		if (logger.isTraceEnabled()) logger.trace(">>> getDownlinkById({})", id);

		Downlink modelDownlink = findDownlinkForMission(id);

		logger.log(DatatakeMgrMessage.DOWNLINK_RETRIEVED, id);

		return DownlinkUtil.toRestDownlink(modelDownlink);
	}

	/**
	 * Create a downlink from the given REST downlink; existing data segments given with their database ID are linked to the
	 * new downlink
	 *
	 * @param restDownlink the downlink to create (database ID must not be set)
	 * @return the downlink after persisting, including database ID and version
	 * @throws IllegalArgumentException if mandatory attributes are missing or invalid, if a downlink with the same downlink ID
	 *         already exists for the spacecraft, if any referenced object cannot be found or if any data segment cannot be linked
	 * @throws SecurityException if the downlink does not belong to the mission the user is logged in to
	 */
	@Transactional(isolation = Isolation.REPEATABLE_READ)
	public RestDownlink createDownlink(RestDownlink restDownlink) throws IllegalArgumentException, SecurityException {
		if (logger.isTraceEnabled()) logger.trace(">>> createDownlink({})",
				(null == restDownlink ? "null" : restDownlink.getSpacecraftCode() + "/" + restDownlink.getDownlinkId()));

		// Check input data (mission authorization first)
		if (null == restDownlink) {
			throw new IllegalArgumentException(logger.log(DatatakeMgrMessage.DOWNLINK_DATA_MISSING));
		}
		helper.checkMissionAuthorization(restDownlink.getMissionCode());

		if (null != restDownlink.getId() && 0 != restDownlink.getId()) {
			throw new IllegalArgumentException(logger.log(DatatakeMgrMessage.DATABASE_ID_NOT_ALLOWED, "downlink"));
		}
		checkMandatoryAttributes(restDownlink);

		// Make sure the downlink does not exist yet
		if (downlinkRepo.findByMissionAndSpacecraftAndId(restDownlink.getMissionCode(), restDownlink.getSpacecraftCode(),
				restDownlink.getDownlinkId()).isPresent()) {
			throw new IllegalArgumentException(logger.log(DatatakeMgrMessage.DUPLICATE_DOWNLINK,
					restDownlink.getDownlinkId(), restDownlink.getSpacecraftCode()));
		}

		// Convert to model downlink and set object references
		Spacecraft spacecraft = helper.findSpacecraft(restDownlink.getMissionCode(), restDownlink.getSpacecraftCode());
		Downlink modelDownlink = toModelDownlink(restDownlink);
		modelDownlink.setSpacecraft(spacecraft);
		if (null == modelDownlink.getIsReceived()) {
			modelDownlink.setIsReceived(false);
		}
		List<OrbitalPass> passes = toModelPasses(restDownlink);
		modelDownlink.getPasses().clear();
		modelDownlink.getPasses().addAll(passes);

		// Resolve the data segments to link before persisting anything
		List<DataSegment> dataSegments = findDataSegments(spacecraft, null, restDownlink.getDataSegments());

		// Persist downlink first, then link the data segments (owning side of the association)
		modelDownlink.getDataSegments().clear();
		modelDownlink = downlinkRepo.save(modelDownlink);

		applyDataSegments(modelDownlink, dataSegments);

		logger.log(DatatakeMgrMessage.DOWNLINK_CREATED, modelDownlink.getDownlinkId(), spacecraft.getCode(),
				modelDownlink.getId());

		return DownlinkUtil.toRestDownlink(modelDownlink);
	}

	/**
	 * Update the downlink with the given database ID from the given REST downlink; the REST downlink represents the complete
	 * new state, i. e. data segments not contained in the REST downlink will be removed from the downlink (but not deleted),
	 * existing data segments given with their database ID will be linked to the downlink
	 *
	 * @param id the database ID of the downlink
	 * @param restDownlink the new state of the downlink
	 * @return the downlink after modification (with incremented version)
	 * @throws IllegalArgumentException if no database ID was given, if mandatory attributes are missing or invalid, if the
	 *         spacecraft was changed, if the changed downlink ID is already used by another downlink of the spacecraft, if any
	 *         referenced object cannot be found or if any data segment cannot be linked
	 * @throws EntityNotFoundException if no downlink with the given database ID exists
	 * @throws SecurityException if the downlink does not belong to the mission the user is logged in to
	 * @throws ConcurrentModificationException if the downlink was modified since retrieval by the client
	 * @throws NotModifiedException if applying the REST downlink would not change any data
	 */
	@Transactional(isolation = Isolation.REPEATABLE_READ)
	public RestDownlink modifyDownlink(Long id, RestDownlink restDownlink) throws IllegalArgumentException,
			EntityNotFoundException, SecurityException, ConcurrentModificationException, NotModifiedException {
		if (logger.isTraceEnabled()) logger.trace(">>> modifyDownlink({}, {})", id,
				(null == restDownlink ? "null" : restDownlink.getSpacecraftCode() + "/" + restDownlink.getDownlinkId()));

		// Check input data (mission authorization of existing downlink first)
		if (null == restDownlink) {
			throw new IllegalArgumentException(logger.log(DatatakeMgrMessage.DOWNLINK_DATA_MISSING));
		}
		Downlink modelDownlink = findDownlinkForMission(id);
		helper.checkMissionAuthorization(restDownlink.getMissionCode());

		// Make sure we are allowed to change the downlink (no intermediate update)
		if (null == restDownlink.getVersion() || modelDownlink.getVersion() != restDownlink.getVersion().intValue()) {
			throw new ConcurrentModificationException(logger.log(DatatakeMgrMessage.CONCURRENT_DOWNLINK_UPDATE, id));
		}
		checkMandatoryAttributes(restDownlink);

		// Spacecraft must not be changed
		if (!modelDownlink.getSpacecraft().getCode().equals(restDownlink.getSpacecraftCode())) {
			throw new IllegalArgumentException(logger.log(DatatakeMgrMessage.DOWNLINK_SPACECRAFT_CHANGED, id,
					modelDownlink.getSpacecraft().getCode()));
		}

		Downlink changedDownlink = toModelDownlink(restDownlink);
		boolean downlinkChanged = false;

		// Downlink ID (must remain unique within the spacecraft)
		if (!modelDownlink.getDownlinkId().equals(changedDownlink.getDownlinkId())) {
			Optional<Downlink> otherDownlink = downlinkRepo.findByMissionAndSpacecraftAndId(restDownlink.getMissionCode(),
					restDownlink.getSpacecraftCode(), restDownlink.getDownlinkId());
			if (otherDownlink.isPresent() && !otherDownlink.get().getId().equals(modelDownlink.getId())) {
				throw new IllegalArgumentException(logger.log(DatatakeMgrMessage.DUPLICATE_DOWNLINK,
						restDownlink.getDownlinkId(), restDownlink.getSpacecraftCode()));
			}
			downlinkChanged = true;
			modelDownlink.setDownlinkId(changedDownlink.getDownlinkId());
		}

		// Scalar and embedded attributes (compare as plain lists, since Hibernate's PersistentBag compares by object identity)
		if (!new ArrayList<>(modelDownlink.getChannels()).equals(changedDownlink.getChannels())) {
			downlinkChanged = true;
			modelDownlink.getChannels().clear();
			modelDownlink.getChannels().addAll(changedDownlink.getChannels());
		}
		List<OrbitalPass> passes = toModelPasses(restDownlink);
		if (!new ArrayList<>(modelDownlink.getPasses()).equals(passes)) {
			downlinkChanged = true;
			modelDownlink.getPasses().clear();
			modelDownlink.getPasses().addAll(passes);
		}
		Boolean isReceived = (null == changedDownlink.getIsReceived() ? Boolean.FALSE : changedDownlink.getIsReceived());
		if (!Objects.equals(modelDownlink.getIsReceived(), isReceived)) {
			downlinkChanged = true;
			modelDownlink.setIsReceived(isReceived);
		}
		if (!Objects.equals(modelDownlink.getReceivedSize(), changedDownlink.getReceivedSize())) {
			downlinkChanged = true;
			modelDownlink.setReceivedSize(changedDownlink.getReceivedSize());
		}
		if (!Objects.equals(modelDownlink.getReceptionTime(), changedDownlink.getReceptionTime())) {
			downlinkChanged = true;
			modelDownlink.setReceptionTime(changedDownlink.getReceptionTime());
		}

		// Data segments
		List<DataSegment> dataSegments = findDataSegments(modelDownlink.getSpacecraft(), modelDownlink,
				restDownlink.getDataSegments());
		if (applyDataSegments(modelDownlink, dataSegments)) {
			downlinkChanged = true;
		}

		// Save downlink only if anything was actually changed
		if (!downlinkChanged) {
			throw new NotModifiedException(logger.log(DatatakeMgrMessage.DOWNLINK_NOT_MODIFIED, id));
		}
		modelDownlink.incrementVersion();
		modelDownlink = downlinkRepo.save(modelDownlink);
		logger.log(DatatakeMgrMessage.DOWNLINK_MODIFIED, id);

		return DownlinkUtil.toRestDownlink(modelDownlink);
	}

	/**
	 * Delete the downlink with the given database ID; the data segments of the downlink are not deleted, but only removed
	 * from the downlink
	 *
	 * @param id the database ID of the downlink
	 * @throws IllegalArgumentException if no database ID was given
	 * @throws EntityNotFoundException if no downlink with the given database ID exists
	 * @throws SecurityException if the downlink does not belong to the mission the user is logged in to
	 */
	@Transactional(isolation = Isolation.REPEATABLE_READ)
	public void deleteDownlinkById(Long id) throws IllegalArgumentException, EntityNotFoundException, SecurityException {
		if (logger.isTraceEnabled()) logger.trace(">>> deleteDownlinkById({})", id);

		Downlink modelDownlink = findDownlinkForMission(id);

		// Remove the data segments from the downlink (data segments are the owning side of the association)
		applyDataSegments(modelDownlink, new ArrayList<>());

		downlinkRepo.delete(modelDownlink);

		logger.log(DatatakeMgrMessage.DOWNLINK_DELETED, id);
	}

	/**
	 * Add a data segment to the downlink with the given database ID
	 *
	 * @param id the database ID of the downlink
	 * @param spacecraftCode the spacecraft code
	 * @param payload the spacecraft payload name
	 * @param datatakeId the (external) datatake ID
	 * @param segmentNumber the sequence number of the segment within its datatake
	 * @return the downlink after adding the data segment
	 * @throws IllegalArgumentException if no database ID or incomplete data segment identification was given, if the data
	 *         segment belongs to another spacecraft or if it already belongs to another downlink
	 * @throws EntityNotFoundException if no downlink with the given database ID or no such data segment exists
	 * @throws SecurityException if the downlink does not belong to the mission the user is logged in to
	 * @throws NotModifiedException if the downlink already contains the data segment
	 */
	@Transactional(isolation = Isolation.REPEATABLE_READ)
	public RestDownlink addDataSegment(Long id, String spacecraftCode, String payload, String datatakeId, Long segmentNumber)
			throws IllegalArgumentException, EntityNotFoundException, SecurityException, NotModifiedException {
		if (logger.isTraceEnabled()) logger.trace(">>> addDataSegment({}, {}, {}, {}, {})", id, spacecraftCode, payload,
				datatakeId, segmentNumber);

		Downlink modelDownlink = findDownlinkForMission(id);

		helper.checkFieldSet(spacecraftCode, "spacecraftCode", "data segment");
		helper.checkFieldSet(payload, "payload", "data segment");
		helper.checkFieldSet(datatakeId, "datatakeId", "data segment");
		helper.checkFieldSet(segmentNumber, "segmentNumber", "data segment");

		// Find the data segment
		Optional<Datatake> modelDatatake = datatakeRepo.findByMissionAndPayloadAndId(
				modelDownlink.getSpacecraft().getMission().getCode(), spacecraftCode, payload, datatakeId);
		DataSegment modelSegment = null;
		if (modelDatatake.isPresent()) {
			for (DataSegment dataSegment: modelDatatake.get().getDataSegments()) {
				if (dataSegment.getSegmentNumber().longValue() == segmentNumber.longValue()) {
					modelSegment = dataSegment;
					break;
				}
			}
		}
		if (null == modelSegment) {
			throw new EntityNotFoundException(logger.log(DatatakeMgrMessage.SEGMENT_NOT_FOUND_FOR_DOWNLINK, spacecraftCode,
					payload, datatakeId, segmentNumber));
		}

		// Nothing to do, if the downlink already contains the data segment
		if (modelDownlink.equals(modelSegment.getDownlink())) {
			throw new NotModifiedException(logger.log(DatatakeMgrMessage.SEGMENT_ALREADY_IN_DOWNLINK, datatakeId, segmentNumber,
					id));
		}

		List<DataSegment> dataSegments = new ArrayList<>(modelDownlink.getDataSegments());
		dataSegments.add(checkDataSegment(modelSegment, modelDownlink.getSpacecraft(), modelDownlink));
		applyDataSegments(modelDownlink, dataSegments);

		modelDownlink.incrementVersion();
		modelDownlink = downlinkRepo.save(modelDownlink);

		logger.log(DatatakeMgrMessage.SEGMENT_ADDED_TO_DOWNLINK, datatakeId, segmentNumber, id);

		return DownlinkUtil.toRestDownlink(modelDownlink);
	}

	/**
	 * Remove a data segment from the downlink with the given database ID (the data segment itself is not deleted)
	 *
	 * @param dsid the database ID of the data segment to remove
	 * @param id the database ID of the downlink
	 * @return the downlink after removal of the data segment
	 * @throws IllegalArgumentException if no database ID of the downlink or the data segment was given
	 * @throws EntityNotFoundException if no downlink with the given database ID exists or if the data segment does not
	 *         belong to the downlink
	 * @throws SecurityException if the downlink does not belong to the mission the user is logged in to
	 */
	@Transactional(isolation = Isolation.REPEATABLE_READ)
	public RestDownlink removeDataSegment(Long dsid, Long id) throws IllegalArgumentException, EntityNotFoundException,
			SecurityException {
		if (logger.isTraceEnabled()) logger.trace(">>> removeDataSegment({}, {})", dsid, id);

		Downlink modelDownlink = findDownlinkForMission(id);

		if (null == dsid || 0 == dsid) {
			throw new IllegalArgumentException(logger.log(DatatakeMgrMessage.DATA_SEGMENT_ID_MISSING));
		}

		List<DataSegment> dataSegments = new ArrayList<>();
		boolean dataSegmentFound = false;
		for (DataSegment modelSegment: modelDownlink.getDataSegments()) {
			if (dsid.equals(modelSegment.getId())) {
				dataSegmentFound = true;
			} else {
				dataSegments.add(modelSegment);
			}
		}
		if (!dataSegmentFound) {
			throw new EntityNotFoundException(logger.log(DatatakeMgrMessage.SEGMENT_NOT_IN_DOWNLINK, dsid, id));
		}

		applyDataSegments(modelDownlink, dataSegments);

		modelDownlink.incrementVersion();
		modelDownlink = downlinkRepo.save(modelDownlink);

		logger.log(DatatakeMgrMessage.SEGMENT_REMOVED_FROM_DOWNLINK, dsid, id);

		return DownlinkUtil.toRestDownlink(modelDownlink);
	}

	/**
	 * Select downlinks by the given criteria
	 *
	 * @param spacecraftCode the spacecraft code (optional)
	 * @param stationId the ground station ID (optional)
	 * @param downlinkId the (external) downlink ID (optional)
	 * @param acquisitionStartTimeFrom earliest acquisition start time (optional)
	 * @param acquisitionStartTimeTo latest acquisition start time (optional)
	 * @param recordFrom first record of filtered and ordered result to return (inclusive, numbered from 0)
	 * @param recordTo last record of filtered and ordered result to return (inclusive, optional)
	 * @param orderBy array of strings containing a column name and an optional sort direction (ASC/DESC), may be null or empty
	 * @return a list of downlinks ordered as requested, reduced to the record range requested
	 * @throws IllegalArgumentException if any of the sort criteria is invalid
	 */
	private List<Downlink> selectDownlinks(String spacecraftCode, String stationId, String downlinkId,
			Instant acquisitionStartTimeFrom, Instant acquisitionStartTimeTo, Long recordFrom, Long recordTo, String[] orderBy)
			throws IllegalArgumentException {
		if (logger.isTraceEnabled()) logger.trace(">>> selectDownlinks({}, {}, {}, {}, {}, {}, {}, {})", spacecraftCode,
				stationId, downlinkId, acquisitionStartTimeFrom, acquisitionStartTimeTo, recordFrom, recordTo, orderBy);

		CriteriaBuilder cb = em.getCriteriaBuilder();
		CriteriaQuery<Downlink> query = cb.createQuery(Downlink.class);
		Root<Downlink> root = query.from(Downlink.class);

		// Selection criteria (all values are passed as bind parameters by the JPA provider)
		query.select(root).where(createDownlinkPredicates(cb, query, root, spacecraftCode, stationId, downlinkId,
				acquisitionStartTimeFrom, acquisitionStartTimeTo));

		// Sort criteria (validated against whitelist)
		query.orderBy(createDownlinkOrders(cb, root, orderBy));

		TypedQuery<Downlink> typedQuery = em.createQuery(query);

		// Record range (records are numbered from 0, and both limits are inclusive,
		// e. g. recordFrom == recordTo == 10 returns exactly record number 10)
		long firstRecord = (null == recordFrom || recordFrom < 0 ? 0L : recordFrom);
		typedQuery.setFirstResult((int) Math.min(firstRecord, Integer.MAX_VALUE));
		if (null != recordTo && 0 <= recordTo) {
			typedQuery.setMaxResults((int) Math.min(recordTo - firstRecord + 1, Integer.MAX_VALUE));
		}

		return typedQuery.getResultList();
	}

	/**
	 * Create the selection predicates for downlink queries; the result is restricted to downlinks of the mission the user is
	 * logged in to; if a ground station or an acquisition start time limit is given, only downlinks with at least one orbital
	 * pass fulfilling all these criteria are selected
	 *
	 * @param cb the criteria builder to use
	 * @param query the query to create the predicates for (needed for subqueries)
	 * @param root the query root (downlink)
	 * @param spacecraftCode the spacecraft code (optional)
	 * @param stationId the ground station ID (optional)
	 * @param downlinkId the (external) downlink ID (optional)
	 * @param acquisitionStartTimeFrom earliest acquisition start time (optional)
	 * @param acquisitionStartTimeTo latest acquisition start time (optional)
	 * @return an array of predicates to be combined by conjunction
	 */
	private Predicate[] createDownlinkPredicates(CriteriaBuilder cb, CommonAbstractCriteria query, Root<Downlink> root,
			String spacecraftCode, String stationId, String downlinkId, Instant acquisitionStartTimeFrom,
			Instant acquisitionStartTimeTo) {
		if (logger.isTraceEnabled()) logger.trace(">>> createDownlinkPredicates({}, {}, {}, {}, {})", spacecraftCode, stationId,
				downlinkId, acquisitionStartTimeFrom, acquisitionStartTimeTo);

		List<Predicate> predicates = new ArrayList<>();

		predicates.add(cb.equal(root.get("spacecraft").get("mission").get("code"), securityService.getMission()));

		if (null != spacecraftCode) {
			predicates.add(cb.equal(root.get("spacecraft").get("code"), spacecraftCode));
		}
		if (null != downlinkId) {
			predicates.add(cb.equal(root.get("downlinkId"), downlinkId));
		}

		if (null != stationId || null != acquisitionStartTimeFrom || null != acquisitionStartTimeTo) {
			Subquery<Integer> subquery = query.subquery(Integer.class);
			Root<Downlink> correlatedRoot = subquery.correlate(root);
			Join<Downlink, OrbitalPass> pass = correlatedRoot.join("passes");

			List<Predicate> passPredicates = new ArrayList<>();
			if (null != stationId) {
				passPredicates.add(cb.equal(pass.get("groundStation").get("stationId"), stationId));
			}
			if (null != acquisitionStartTimeFrom) {
				passPredicates.add(cb.greaterThanOrEqualTo(pass.<Instant>get("acquisitionStartTime"), acquisitionStartTimeFrom));
			}
			if (null != acquisitionStartTimeTo) {
				passPredicates.add(cb.lessThanOrEqualTo(pass.<Instant>get("acquisitionStartTime"), acquisitionStartTimeTo));
			}
			subquery.select(cb.literal(1)).where(passPredicates.toArray(new Predicate[0]));

			predicates.add(cb.exists(subquery));
		}

		return predicates.toArray(new Predicate[0]);
	}

	/**
	 * Create the sort orders for downlink queries from the "orderBy" request parameter; each entry must consist of an
	 * attribute name from the list of sortable attributes, optionally followed by white space and a sort direction (ASC/DESC,
	 * case-insensitive)
	 *
	 * @param cb the criteria builder to use
	 * @param root the query root (downlink)
	 * @param orderBy array of strings containing a column name and an optional sort direction (ASC/DESC), may be null or empty
	 * @return a list of sort orders (empty, if no sort criteria were given)
	 * @throws IllegalArgumentException if any of the sort criteria is invalid
	 */
	private List<Order> createDownlinkOrders(CriteriaBuilder cb, Root<Downlink> root, String[] orderBy)
			throws IllegalArgumentException {
		if (logger.isTraceEnabled()) logger.trace(">>> createDownlinkOrders({})", (Object) orderBy);

		List<Order> orders = new ArrayList<>();

		if (null == orderBy) {
			return orders;
		}

		for (String sortCriterion: orderBy) {
			if (null == sortCriterion || sortCriterion.isBlank()) {
				continue;
			}

			String[] tokens = sortCriterion.trim().split("\\s+");
			Function<Root<Downlink>, Path<?>> pathFunction = SORTABLE_ATTRIBUTES.get(tokens[0]);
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
	 * Find the downlink with the given database ID and make sure the user is authorized for the downlink's mission
	 *
	 * @param id the database ID of the downlink
	 * @return the downlink
	 * @throws IllegalArgumentException if no database ID was given
	 * @throws EntityNotFoundException if no downlink with the given database ID exists
	 * @throws SecurityException if the downlink does not belong to the mission the user is logged in to
	 */
	private Downlink findDownlinkForMission(Long id) throws IllegalArgumentException, EntityNotFoundException, SecurityException {
		if (logger.isTraceEnabled()) logger.trace(">>> findDownlinkForMission({})", id);

		if (null == id || 0 == id) {
			throw new IllegalArgumentException(logger.log(DatatakeMgrMessage.DOWNLINK_ID_MISSING));
		}

		Optional<Downlink> downlink = downlinkRepo.findById(id);
		if (downlink.isEmpty()) {
			throw new EntityNotFoundException(logger.log(DatatakeMgrMessage.DOWNLINK_NOT_FOUND_BY_ID, id));
		}

		helper.checkMissionAuthorization(downlink.get().getSpacecraft().getMission().getCode());

		return downlink.get();
	}

	/**
	 * Check that all mandatory attributes of the REST downlink, its orbital passes and its data segments are set (data
	 * segments must be given with their database ID and the attributes required for conversion)
	 *
	 * @param restDownlink the REST downlink to check
	 * @throws IllegalArgumentException if any mandatory attribute is missing
	 */
	private void checkMandatoryAttributes(RestDownlink restDownlink) throws IllegalArgumentException {
		if (logger.isTraceEnabled()) logger.trace(">>> checkMandatoryAttributes({})",
				(null == restDownlink ? "null" : restDownlink.getDownlinkId()));

		helper.checkFieldSet(restDownlink.getSpacecraftCode(), "spacecraftCode", "downlink");
		helper.checkFieldSet(restDownlink.getDownlinkId(), "downlinkId", "downlink");
		helper.checkFieldSet(restDownlink.getPasses(), "passes[]", "downlink");
		helper.checkFieldSet(restDownlink.getDataSegments(), "dataSegments[]", "downlink");

		for (RestOrbitalPass restPass: restDownlink.getPasses()) {
			helper.checkFieldSet(restPass.getGroundStation(), "groundStation", "orbital pass");
			helper.checkFieldSet(restPass.getGroundStation().getStationId(), "stationId", "ground station");
		}

		for (RestDataSegment restDataSegment: restDownlink.getDataSegments()) {
			helper.checkFieldSet(restDataSegment.getId(), "id", "data segment");
			helper.checkFieldSet(restDataSegment.getSegmentNumber(), "segmentNumber", "data segment");
			helper.checkFieldSet(restDataSegment.getSensingStartTime(), "sensingStartTime", "data segment");
			helper.checkFieldSet(restDataSegment.getSegmentDuration(), "segmentDuration", "data segment");
		}
	}

	/**
	 * Convert a REST downlink into a model downlink, mapping timestamp errors to IllegalArgumentException (the data segments
	 * and orbital passes of the result are not used, they are resolved separately)
	 *
	 * @param restDownlink the REST downlink (mandatory attributes already checked)
	 * @return the model downlink (without object references)
	 * @throws IllegalArgumentException if any timestamp is invalid
	 */
	private Downlink toModelDownlink(RestDownlink restDownlink) throws IllegalArgumentException {
		if (logger.isTraceEnabled()) logger.trace(">>> toModelDownlink({})",
				(null == restDownlink ? "null" : restDownlink.getDownlinkId()));

		try {
			return DownlinkUtil.toModelDownlink(restDownlink);
		} catch (DateTimeException e) {
			throw new IllegalArgumentException(logger.log(DatatakeMgrMessage.INVALID_TIMESTAMP,
					restDownlink.getDownlinkId(), e.getMessage()));
		}
	}

	/**
	 * Convert the orbital passes of the REST downlink into model orbital passes referencing the persistent ground stations
	 *
	 * @param restDownlink the REST downlink (mandatory attributes already checked)
	 * @return a list of orbital passes in the order given
	 * @throws IllegalArgumentException if any ground station cannot be found or any timestamp is invalid
	 */
	private List<OrbitalPass> toModelPasses(RestDownlink restDownlink) throws IllegalArgumentException {
		if (logger.isTraceEnabled()) logger.trace(">>> toModelPasses({})",
				(null == restDownlink ? "null" : restDownlink.getDownlinkId()));

		List<OrbitalPass> passes = new ArrayList<>(toModelDownlink(restDownlink).getPasses());
		for (int i = 0; i < passes.size(); ++i) {
			passes.get(i).setGroundStation(
					helper.findGroundStations(List.of(restDownlink.getPasses().get(i).getGroundStation())).get(0));
		}
		return passes;
	}

	/**
	 * Find the data segments for the given REST data segments (by database ID) and make sure they belong to the given
	 * spacecraft and either to no downlink or to the given downlink
	 *
	 * @param spacecraft the spacecraft of the downlink
	 * @param modelDownlink the downlink the data segments may already belong to (may be null for a new downlink)
	 * @param restDataSegments the REST data segments (may be null)
	 * @return the list of data segments found (empty, if no data segments were given)
	 * @throws IllegalArgumentException if any data segment cannot be found, belongs to another spacecraft or to another
	 *         downlink
	 */
	private List<DataSegment> findDataSegments(Spacecraft spacecraft, Downlink modelDownlink,
			List<RestDataSegment> restDataSegments) throws IllegalArgumentException {
		if (logger.isTraceEnabled()) logger.trace(">>> findDataSegments({}, {}, {})",
				(null == spacecraft ? "null" : spacecraft.getCode()),
				(null == modelDownlink ? "null" : modelDownlink.getId()),
				(null == restDataSegments ? "null" : restDataSegments.size()));

		List<DataSegment> dataSegments = new ArrayList<>();
		if (null == restDataSegments) {
			return dataSegments;
		}

		Set<Long> segmentIds = new HashSet<>();
		for (RestDataSegment restDataSegment: restDataSegments) {
			if (!segmentIds.add(restDataSegment.getId())) {
				continue; // ignore duplicates
			}
			DataSegment modelSegment = em.find(DataSegment.class, restDataSegment.getId());
			if (null == modelSegment) {
				throw new IllegalArgumentException(logger.log(DatatakeMgrMessage.DATA_SEGMENT_NOT_FOUND, restDataSegment.getId()));
			}
			dataSegments.add(checkDataSegment(modelSegment, spacecraft, modelDownlink));
		}

		return dataSegments;
	}

	/**
	 * Make sure the given data segment belongs to the given spacecraft and either to no downlink or to the given downlink
	 *
	 * @param modelSegment the data segment to check
	 * @param spacecraft the spacecraft of the downlink
	 * @param modelDownlink the downlink the data segment may belong to (may be null)
	 * @return the data segment
	 * @throws IllegalArgumentException if the data segment belongs to another spacecraft or to another downlink
	 */
	private DataSegment checkDataSegment(DataSegment modelSegment, Spacecraft spacecraft, Downlink modelDownlink)
			throws IllegalArgumentException {
		if (logger.isTraceEnabled()) logger.trace(">>> checkDataSegment({}, {}, {})",
				(null == modelSegment ? "null" : modelSegment.getId()),
				(null == spacecraft ? "null" : spacecraft.getCode()),
				(null == modelDownlink ? "null" : modelDownlink.getId()));

		if (!spacecraft.equals(modelSegment.getDatatake().getSpacecraft())) {
			throw new IllegalArgumentException(logger.log(DatatakeMgrMessage.SEGMENT_SPACECRAFT_MISMATCH,
					modelSegment.getId(), spacecraft.getCode()));
		}
		Downlink currentDownlink = modelSegment.getDownlink();
		if (null != currentDownlink && !currentDownlink.equals(modelDownlink)) {
			throw new IllegalArgumentException(logger.log(DatatakeMgrMessage.SEGMENT_IN_OTHER_DOWNLINK,
					modelSegment.getId(), currentDownlink.getDownlinkId()));
		}
		return modelSegment;
	}

	/**
	 * Make the given list of data segments the data segments of the downlink: data segments not in the list are removed from
	 * the downlink, data segments not yet in the downlink are added; each data segment changed and its datatake get an
	 * incremented version (the version of the downlink is left to the caller)
	 *
	 * @param modelDownlink the persistent downlink
	 * @param dataSegments the new list of data segments (already checked)
	 * @return true, if any data segment was added or removed, false otherwise
	 */
	private boolean applyDataSegments(Downlink modelDownlink, List<DataSegment> dataSegments) {
		if (logger.isTraceEnabled()) logger.trace(">>> applyDataSegments({}, {})",
				(null == modelDownlink ? "null" : modelDownlink.getId()),
				(null == dataSegments ? "null" : dataSegments.size()));

		boolean dataSegmentsChanged = false;

		// Remove data segments no longer in the downlink
		for (DataSegment modelSegment: new ArrayList<>(modelDownlink.getDataSegments())) {
			if (!dataSegments.contains(modelSegment)) {
				dataSegmentsChanged = true;
				modelDownlink.getDataSegments().remove(modelSegment);
				modelSegment.setDownlink(null);
				modelSegment.incrementVersion();
				modelSegment.getDatatake().incrementVersion();
			}
		}

		// Add new data segments
		for (DataSegment modelSegment: dataSegments) {
			if (!modelDownlink.getDataSegments().contains(modelSegment)) {
				dataSegmentsChanged = true;
				modelSegment.setDownlink(modelDownlink);
				modelSegment.incrementVersion();
				modelSegment.getDatatake().incrementVersion();
				modelDownlink.getDataSegments().add(modelSegment);
			}
		}

		return dataSegmentsChanged;
	}
}
