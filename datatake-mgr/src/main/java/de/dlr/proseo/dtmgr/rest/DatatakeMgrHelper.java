/**
 * DatatakeMgrHelper.java
 *
 * (C) 2026 Dr. Bassler & Co. Managementberatung GmbH
 */
package de.dlr.proseo.dtmgr.rest;

import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import de.dlr.proseo.dtmgr.rest.model.RestGroundStation;
import de.dlr.proseo.logging.logger.ProseoLogger;
import de.dlr.proseo.logging.messages.DatatakeMgrMessage;
import de.dlr.proseo.logging.messages.GeneralMessage;
import de.dlr.proseo.model.DataSegment;
import de.dlr.proseo.model.DatatakeGroup;
import de.dlr.proseo.model.Downlink;
import de.dlr.proseo.model.GroundStation;
import de.dlr.proseo.model.Orbit;
import de.dlr.proseo.model.Payload;
import de.dlr.proseo.model.Spacecraft;
import de.dlr.proseo.model.dao.DatatakeGroupRepository;
import de.dlr.proseo.model.dao.DownlinkRepository;
import de.dlr.proseo.model.dao.GroundStationRepository;
import de.dlr.proseo.model.dao.OrbitRepository;
import de.dlr.proseo.model.dao.SpacecraftRepository;
import de.dlr.proseo.model.service.SecurityService;
import de.dlr.proseo.model.util.OrbitTimeFormatter;

/**
 * Common helper methods for the service classes of the Datatake Manager (authorization and input checks, lookup of referenced
 * objects); the methods are not transactional themselves, but run within the transaction of the calling service method
 *
 * @author Dr. Thomas Bassler supported by Claude
 */
@Component
public class DatatakeMgrHelper {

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

	/** A logger for this class */
	private static ProseoLogger logger = new ProseoLogger(DatatakeMgrHelper.class);

	/**
	 * Make sure the user is authorized for the given mission
	 *
	 * @param missionCode the mission code to check
	 * @throws IllegalArgumentException if no mission code was given
	 * @throws SecurityException if the user is not logged in to the given mission
	 */
	public void checkMissionAuthorization(String missionCode) throws IllegalArgumentException, SecurityException {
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
	 * Make sure a mandatory field is set
	 *
	 * @param value the field value
	 * @param fieldName the name of the field
	 * @param context the object the field belongs to
	 * @throws IllegalArgumentException if the field value is null or a blank string
	 */
	public void checkFieldSet(Object value, String fieldName, String context) throws IllegalArgumentException {
		if (null == value || (value instanceof String && ((String) value).isBlank())) {
			throw new IllegalArgumentException(logger.log(GeneralMessage.FIELD_NOT_SET, fieldName, context));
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
	public Spacecraft findSpacecraft(String missionCode, String spacecraftCode) throws IllegalArgumentException {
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
	public Payload findPayload(Spacecraft spacecraft, String payloadName) throws IllegalArgumentException {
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
	public Orbit findOrbit(String missionCode, String spacecraftCode, Long orbitNumber) throws IllegalArgumentException {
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
	public DatatakeGroup findDatatakeGroup(String missionCode, String dtGroupIdentifier) throws IllegalArgumentException {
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
	public Downlink findDownlink(String missionCode, String spacecraftCode, String downlinkId) throws IllegalArgumentException {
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
	public List<GroundStation> findGroundStations(List<RestGroundStation> restGroundStations) throws IllegalArgumentException {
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
	 * Apply the attribute changes of the changed data segment to the persistent data segment (segment number and datatake
	 * are not changed)
	 *
	 * @param modelSegment the persistent data segment
	 * @param changedSegment the data segment converted from the REST input (not persistent)
	 * @param downlink the downlink resolved from the REST input (may be null)
	 * @param groundStations the ground stations resolved from the REST input
	 * @return true, if any attribute was changed, false otherwise
	 */
	public boolean applyDataSegmentChanges(DataSegment modelSegment, DataSegment changedSegment, Downlink downlink,
			List<GroundStation> groundStations) {
		if (logger.isTraceEnabled()) logger.trace(">>> applyDataSegmentChanges({}, {}, {}, {})",
				(null == modelSegment ? "null" : modelSegment.getId()),
				(null == changedSegment ? "null" : changedSegment.getSegmentNumber()),
				(null == downlink ? "null" : downlink.getDownlinkId()),
				(null == groundStations ? "null" : groundStations.size()));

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

		return segmentChanged;
	}

	/**
	 * Parse the given sensing start time limits of a selection request
	 *
	 * @param startTimeFrom earliest sensing start time (optional)
	 * @param startTimeTo latest sensing start time (optional)
	 * @param selectionContext a short description of the objects to select (e. g. "datatakes", "datatake groups"),
	 *        used in the error message only
	 * @return an array of two instants (lower and upper limit, either may be null)
	 * @throws IllegalArgumentException if any of the time limits is invalid or the lower limit is after the upper limit
	 */
	public Instant[] parseSensingStartTimes(String startTimeFrom, String startTimeTo, String selectionContext)
			throws IllegalArgumentException {
		if (logger.isTraceEnabled()) logger.trace(">>> parseSensingStartTimes({}, {}, {})", startTimeFrom, startTimeTo,
				selectionContext);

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
					logger.log(DatatakeMgrMessage.INVALID_START_TIMES, startTimeFrom, startTimeTo, selectionContext));
		}
		if (null != sensingStartTimeFrom && null != sensingStartTimeTo && sensingStartTimeFrom.isAfter(sensingStartTimeTo)) {
			throw new IllegalArgumentException(
					logger.log(DatatakeMgrMessage.INVALID_START_TIMES, startTimeFrom, startTimeTo, selectionContext));
		}

		return new Instant[] { sensingStartTimeFrom, sensingStartTimeTo };
	}
}
