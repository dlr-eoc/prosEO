/**
 * DatasegmentManager.java
 *
 * (C) 2026 Dr. Bassler & Co. Managementberatung GmbH
 */
package de.dlr.proseo.dtmgr.rest;

import java.time.DateTimeException;
import java.util.ConcurrentModificationException;
import java.util.List;
import java.util.Optional;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import de.dlr.proseo.dtmgr.rest.model.DataSegmentUtil;
import de.dlr.proseo.dtmgr.rest.model.DatatakeUtil;
import de.dlr.proseo.dtmgr.rest.model.RestDataSegment;
import de.dlr.proseo.dtmgr.rest.model.RestDatatake;
import de.dlr.proseo.logging.logger.ProseoLogger;
import de.dlr.proseo.logging.messages.DatatakeMgrMessage;
import de.dlr.proseo.logging.messages.GeneralMessage;
import de.dlr.proseo.model.DataSegment;
import de.dlr.proseo.model.Datatake;
import de.dlr.proseo.model.Downlink;
import de.dlr.proseo.model.GroundStation;
import de.dlr.proseo.model.dao.DatatakeRepository;
import de.dlr.proseo.model.util.NotModifiedException;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityNotFoundException;
import jakarta.persistence.PersistenceContext;

/**
 * Service methods to add, modify and delete data segments of datatakes; all methods return the datatake the data segment
 * belongs to, and any change to a data segment also increments the version of its datatake
 *
 * @author Dr. Thomas Bassler with support from Claude
 */
@Component
public class DatasegmentManager {

	/** Repository for datatakes */
	@Autowired
	private DatatakeRepository datatakeRepo;

	/** Common helper methods for the Datatake Manager */
	@Autowired
	private DatatakeMgrHelper helper;

	/** JPA entity manager */
	@PersistenceContext
	private EntityManager em;

	/** A logger for this class */
	private static ProseoLogger logger = new ProseoLogger(DatasegmentManager.class);

	/**
	 * Add a data segment to an existing datatake
	 *
	 * @param restDataSegment the data segment to add, including the identification of the datatake (database ID must not be set)
	 * @return the datatake after adding the data segment
	 * @throws IllegalArgumentException if mandatory attributes are missing or invalid, if the datatake or any referenced object
	 *         cannot be found or if the datatake already has a data segment with the same segment number
	 * @throws SecurityException if the datatake does not belong to the mission the user is logged in to
	 */
	@Transactional(isolation = Isolation.REPEATABLE_READ)
	public RestDatatake addDataSegment(RestDataSegment restDataSegment) throws IllegalArgumentException, SecurityException {
		if (logger.isTraceEnabled()) logger.trace(">>> addDataSegment({})", (null == restDataSegment ? "null"
				: restDataSegment.getDatatakeId() + "/" + restDataSegment.getSegmentNumber()));

		// Check input data (mission authorization first)
		if (null == restDataSegment) {
			throw new IllegalArgumentException(logger.log(DatatakeMgrMessage.DATA_SEGMENT_DATA_MISSING));
		}
		helper.checkMissionAuthorization(restDataSegment.getMissionCode());

		if (null != restDataSegment.getId() && 0 != restDataSegment.getId()) {
			throw new IllegalArgumentException(logger.log(DatatakeMgrMessage.DATABASE_ID_NOT_ALLOWED, "data segment"));
		}
		checkMandatoryAttributes(restDataSegment);

		// Find the datatake
		Optional<Datatake> optDatatake = datatakeRepo.findByMissionAndPayloadAndId(restDataSegment.getMissionCode(),
				restDataSegment.getSpacecraftCode(), restDataSegment.getPayloadName(), restDataSegment.getDatatakeId());
		if (optDatatake.isEmpty()) {
			throw new IllegalArgumentException(logger.log(DatatakeMgrMessage.DATATAKE_NOT_FOUND_FOR_SEGMENT,
					restDataSegment.getSpacecraftCode(), restDataSegment.getPayloadName(), restDataSegment.getDatatakeId()));
		}
		Datatake modelDatatake = optDatatake.get();

		// Make sure the segment number is not in use yet
		for (DataSegment modelSegment: modelDatatake.getDataSegments()) {
			if (modelSegment.getSegmentNumber().longValue() == restDataSegment.getSegmentNumber().longValue()) {
				throw new IllegalArgumentException(logger.log(DatatakeMgrMessage.DUPLICATE_SEGMENT_NUMBER,
						restDataSegment.getSegmentNumber(), restDataSegment.getDatatakeId()));
			}
		}

		// Create the data segment
		DataSegment modelSegment = toModelDataSegment(restDataSegment);
		modelSegment.setDatatake(modelDatatake);
		modelSegment.setDownlink(helper.findDownlink(restDataSegment.getMissionCode(), restDataSegment.getSpacecraftCode(),
				restDataSegment.getDownlinkId()));
		modelSegment.getGroundStations().addAll(
				helper.findGroundStations(restDataSegment.getGroundStations().stream().map(gs -> gs.getStationId()).toList()));
		em.persist(modelSegment);

		modelDatatake.getDataSegments().add(modelSegment);
		modelDatatake.incrementVersion();
		modelDatatake = datatakeRepo.save(modelDatatake);

		logger.log(DatatakeMgrMessage.DATA_SEGMENT_ADDED, modelSegment.getSegmentNumber(), modelDatatake.getDatatakeId(),
				modelSegment.getId());

		return DatatakeUtil.toRestDatatake(modelDatatake);
	}

	/**
	 * Update the data segment with the given database ID from the given REST data segment (the identification of the data
	 * segment, i. e. datatake and segment number, cannot be changed)
	 *
	 * @param id the database ID of the data segment
	 * @param restDataSegment the new state of the data segment
	 * @return the datatake after modification of the data segment (data segment and datatake with incremented version)
	 * @throws IllegalArgumentException if no database ID was given, if mandatory attributes are missing or invalid, if referenced
	 *         objects cannot be found or if the identification of the data segment was changed
	 * @throws EntityNotFoundException if no data segment with the given database ID exists
	 * @throws SecurityException if the data segment does not belong to the mission the user is logged in to
	 * @throws ConcurrentModificationException if the data segment was modified since retrieval by the client
	 * @throws NotModifiedException if applying the REST data segment would not change any data
	 */
	@Transactional(isolation = Isolation.REPEATABLE_READ)
	public RestDatatake modifyDataSegment(Long id, RestDataSegment restDataSegment) throws IllegalArgumentException,
			EntityNotFoundException, SecurityException, ConcurrentModificationException, NotModifiedException {
		if (logger.isTraceEnabled()) logger.trace(">>> modifyDataSegment({}, {})", id, (null == restDataSegment ? "null"
				: restDataSegment.getDatatakeId() + "/" + restDataSegment.getSegmentNumber()));

		// Check input data (mission authorization first)
		if (null == restDataSegment) {
			throw new IllegalArgumentException(logger.log(DatatakeMgrMessage.DATA_SEGMENT_DATA_MISSING));
		}
		helper.checkMissionAuthorization(restDataSegment.getMissionCode());

		DataSegment modelSegment = findDataSegmentForMission(id);
		Datatake modelDatatake = modelSegment.getDatatake();

		// Make sure we are allowed to change the data segment (no intermediate update)
		if (null == restDataSegment.getVersion() || modelSegment.getVersion() != restDataSegment.getVersion().intValue()) {
			throw new ConcurrentModificationException(logger.log(DatatakeMgrMessage.CONCURRENT_SEGMENT_UPDATE,
					modelSegment.getSegmentNumber(), modelDatatake.getId()));
		}
		checkMandatoryAttributes(restDataSegment);

		// Data segment identification must not be changed
		if (!modelDatatake.getSpacecraft().getCode().equals(restDataSegment.getSpacecraftCode())
				|| !modelDatatake.getPayload().getName().equals(restDataSegment.getPayloadName())
				|| !modelDatatake.getDatatakeId().equals(restDataSegment.getDatatakeId())
				|| modelSegment.getSegmentNumber().longValue() != restDataSegment.getSegmentNumber().longValue()) {
			throw new IllegalArgumentException(logger.log(DatatakeMgrMessage.DATA_SEGMENT_IDENTIFICATION_CHANGED, id,
					modelDatatake.getSpacecraft().getCode(), modelDatatake.getPayload().getName(), modelDatatake.getDatatakeId(),
					modelSegment.getSegmentNumber()));
		}

		// Apply changes
		DataSegment changedSegment = toModelDataSegment(restDataSegment);
		Downlink downlink = helper.findDownlink(restDataSegment.getMissionCode(), restDataSegment.getSpacecraftCode(),
				restDataSegment.getDownlinkId());
		List<GroundStation> groundStations = 
				helper.findGroundStations(restDataSegment.getGroundStations().stream().map(gs -> gs.getStationId()).toList());

		if (!helper.applyDataSegmentChanges(modelSegment, changedSegment, downlink, groundStations)) {
			throw new NotModifiedException(logger.log(DatatakeMgrMessage.DATA_SEGMENT_NOT_MODIFIED, id));
		}
		modelSegment.incrementVersion();
		modelDatatake.incrementVersion();
		modelDatatake = datatakeRepo.save(modelDatatake);
		logger.log(DatatakeMgrMessage.DATA_SEGMENT_MODIFIED, id);

		return DatatakeUtil.toRestDatatake(modelDatatake);
	}

	/**
	 * Delete the data segment with the given database ID
	 *
	 * @param id the database ID of the data segment
	 * @throws IllegalArgumentException if no database ID was given
	 * @throws EntityNotFoundException if no data segment with the given database ID exists
	 * @throws SecurityException if the data segment does not belong to the mission the user is logged in to
	 */
	@Transactional(isolation = Isolation.REPEATABLE_READ)
	public void deleteDataSegmentById(Long id) throws IllegalArgumentException, EntityNotFoundException, SecurityException {
		if (logger.isTraceEnabled()) logger.trace(">>> deleteDataSegmentById({})", id);

		DataSegment modelSegment = findDataSegmentForMission(id);
		Datatake modelDatatake = modelSegment.getDatatake();

		modelDatatake.getDataSegments().remove(modelSegment);
		em.remove(modelSegment);

		modelDatatake.incrementVersion();
		datatakeRepo.save(modelDatatake);

		logger.log(DatatakeMgrMessage.DATA_SEGMENT_DELETED, id);
	}

	/**
	 * Find the data segment with the given database ID and make sure the user is authorized for the mission of its datatake
	 *
	 * @param id the database ID of the data segment
	 * @return the data segment
	 * @throws IllegalArgumentException if no database ID was given
	 * @throws EntityNotFoundException if no data segment with the given database ID exists
	 * @throws SecurityException if the data segment does not belong to the mission the user is logged in to
	 */
	private DataSegment findDataSegmentForMission(Long id) throws IllegalArgumentException, EntityNotFoundException,
			SecurityException {
		if (logger.isTraceEnabled()) logger.trace(">>> findDataSegmentForMission({})", id);

		if (null == id || 0 == id) {
			throw new IllegalArgumentException(logger.log(DatatakeMgrMessage.DATA_SEGMENT_ID_MISSING));
		}

		DataSegment modelSegment = em.find(DataSegment.class, id);
		if (null == modelSegment) {
			throw new EntityNotFoundException(logger.log(DatatakeMgrMessage.DATA_SEGMENT_NOT_FOUND, id));
		}

		helper.checkMissionAuthorization(modelSegment.getDatatake().getSpacecraft().getMission().getCode());

		return modelSegment;
	}

	/**
	 * Check that all mandatory attributes of the REST data segment are set
	 *
	 * @param restDataSegment the REST data segment to check
	 * @throws IllegalArgumentException if any mandatory attribute is missing
	 */
	private void checkMandatoryAttributes(RestDataSegment restDataSegment) throws IllegalArgumentException {
		if (logger.isTraceEnabled()) logger.trace(">>> checkMandatoryAttributes({})",
				(null == restDataSegment ? "null" : restDataSegment.getDatatakeId() + "/" + restDataSegment.getSegmentNumber()));

		helper.checkFieldSet(restDataSegment.getSpacecraftCode(), "spacecraftCode", "data segment");
		helper.checkFieldSet(restDataSegment.getPayloadName(), "payloadName", "data segment");
		helper.checkFieldSet(restDataSegment.getDatatakeId(), "datatakeId", "data segment");
		helper.checkFieldSet(restDataSegment.getSegmentNumber(), "segmentNumber", "data segment");
		helper.checkFieldSet(restDataSegment.getSensingStartTime(), "sensingStartTime", "data segment");
		helper.checkFieldSet(restDataSegment.getSegmentDuration(), "segmentDuration", "data segment");

		if (null != restDataSegment.getId() && 0 != restDataSegment.getId() && null == restDataSegment.getVersion()) {
			throw new IllegalArgumentException(logger.log(GeneralMessage.FIELD_NOT_SET, "version", "data segment"));
		}
	}

	/**
	 * Convert a REST data segment into a model data segment, mapping timestamp errors to IllegalArgumentException
	 *
	 * @param restDataSegment the REST data segment (mandatory attributes already checked)
	 * @return the model data segment (without object references)
	 * @throws IllegalArgumentException if any timestamp is invalid
	 */
	private DataSegment toModelDataSegment(RestDataSegment restDataSegment) throws IllegalArgumentException {
		if (logger.isTraceEnabled()) logger.trace(">>> toModelDataSegment({})",
				(null == restDataSegment ? "null" : restDataSegment.getDatatakeId() + "/" + restDataSegment.getSegmentNumber()));

		try {
			return DataSegmentUtil.toModelDataSegment(restDataSegment);
		} catch (DateTimeException e) {
			throw new IllegalArgumentException(logger.log(DatatakeMgrMessage.INVALID_TIMESTAMP,
					restDataSegment.getDatatakeId(), e.getMessage()));
		}
	}
}
