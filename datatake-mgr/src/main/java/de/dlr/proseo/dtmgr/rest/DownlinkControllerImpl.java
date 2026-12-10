/**
 * DownlinkControllerImpl.java
 * 
 * (C) 2026 Dr. Bassler & Co. Managementberatung GmbH
 */
package de.dlr.proseo.dtmgr.rest;

import java.util.ConcurrentModificationException;
import java.util.List;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;

import de.dlr.proseo.dtmgr.rest.model.RestDownlink;
import de.dlr.proseo.logging.http.HttpPrefix;
import de.dlr.proseo.logging.http.ProseoHttp;
import de.dlr.proseo.logging.logger.ProseoLogger;
import de.dlr.proseo.model.util.NotModifiedException;
import jakarta.persistence.EntityNotFoundException;

/**
 * Spring MVC controller for the prosEO Datatake Manager; implements the services required to handle downlinks
 * 
 * @author Dr. Thomas Bassler
 */
@Component
public class DownlinkControllerImpl implements DownlinkController {

	/** The downlink manager */
	@Autowired
	DownlinkManager downlinkManager;

	/** A logger for this class */
	private static ProseoLogger logger = new ProseoLogger(DownlinkControllerImpl.class);
	private static ProseoHttp http = new ProseoHttp(logger, HttpPrefix.DATATAKE_MGR);
	
	/**
	 * Get the downlinks in the database (optionally filtered by spacecraft code, ground station ID, downlink ID
	 * and acquisition start time range)
	 * 
	 * @param spacecraftCode the spacecraft code (optional)
	 * @param stationId the ground station ID (optional)
	 * @param downlinkId the (external) downlink ID (optional)
	 * @param startTimeFrom earliest acquisition start time (optional)
	 * @param startTimeTo latest acquisition start time (optional)
	 * @param recordFrom first record of filtered and ordered result to return (optional, default first)
	 * @param recordTo last record of filtered and ordered result to return (optional, default last)
	 * @param orderBy array of strings containing a column name and an optional sort direction (ASC/DESC), may be empty
     * @return HTTP status "OK" and the Json representation of a downlink list, or
	 *         HTTP status "BAD_REQUEST" and an error message, if the last record number is below the first record number,
	 *         if the start times are invalid or if any of the sort criteria is invalid, or
	 *         HTTP status "NOT_FOUND" and an error message, if no downlinks with the given search criteria can be found
	 */
	@Override
	public ResponseEntity<List<RestDownlink>> getDownlinks(String spacecraftCode, String stationId, String downlinkId,
			String startTimeFrom, String startTimeTo, Long recordFrom, Long recordTo, String[] orderBy) {
		if (logger.isTraceEnabled())
			logger.trace(">>> getDownlinks({}, {}, {}, {}, {})", spacecraftCode, stationId, downlinkId, startTimeFrom, startTimeTo);
		
		try {
			return new ResponseEntity<>(
					downlinkManager.getDownlinks(spacecraftCode, stationId, downlinkId, startTimeFrom, startTimeTo, recordFrom,
							recordTo, orderBy),
					HttpStatus.OK);
		} catch (IllegalArgumentException e) {
			return new ResponseEntity<>(http.errorHeaders(e.getMessage()), HttpStatus.BAD_REQUEST);
		} catch (EntityNotFoundException e) {
			return new ResponseEntity<>(http.errorHeaders(e.getMessage()), HttpStatus.NOT_FOUND);
		}
	}

	/**
	 * Create a downlink from the given JSON object
	 * 
	 * @param restDownlink a JSON representation of a downlink
	 * @return HTTP status "CREATED" and the JSON representation of the new downlink, or
	 *         HTTP status "BAD_REQUEST" and an error message, if the request is not processable, or
	 *         HTTP status "FORBIDDEN" and an error message, if a cross-mission data access was attempted
	 */
	@Override
	public ResponseEntity<RestDownlink> createDownlink(RestDownlink restDownlink) {
		if (logger.isTraceEnabled()) logger.trace(">>> createDownlink({})", 
				null == restDownlink ? null : restDownlink.getDownlinkId());
		
		try {
			return new ResponseEntity<>(
					downlinkManager.createDownlink(restDownlink), HttpStatus.CREATED);
		} catch (IllegalArgumentException e) {
			return new ResponseEntity<>(http.errorHeaders(e.getMessage()), HttpStatus.BAD_REQUEST);
		} catch (SecurityException e) {
			return new ResponseEntity<>(http.errorHeaders(e.getMessage()), HttpStatus.FORBIDDEN);
		}
	}

	/**
	 * Count downlinks in the database (optionally filtered by spacecraft code, ground station ID, downlink ID
	 * and acquisition start time range);
	 * only downlinks belonging to the mission the user is logged in to will be counted
	 * 
	 * @param spacecraftCode the spacecraft code (optional)
	 * @param stationId the ground station ID (optional)
	 * @param downlinkId the (external) downlink ID (optional)
	 * @param startTimeFrom earliest acquisition start time (optional)
	 * @param startTimeTo latest acquisition start time (optional)
	 * @return HTTP status "OK" and the number of downlinks as plain text, or
	 *         HTTP status "BAD_REQUEST" and an error message, if the start times are invalid, or
	 *         HTTP status "NOT_FOUND" and an error message, if no downlinks with the given search criteria can be found
	 */
	@Override
	public ResponseEntity<?> countDownlinks(String spacecraftCode, String stationId, String downlinkId, String startTimeFrom,
			String startTimeTo) {
		if (logger.isTraceEnabled()) logger.trace(">>> countDownlinks({}, {}, {}, {}, {})",
				spacecraftCode, stationId, downlinkId, startTimeFrom, startTimeTo);
		
		try {
			return new ResponseEntity<>(
					downlinkManager.countDownlinks(spacecraftCode, stationId, downlinkId, startTimeFrom, startTimeTo),
					HttpStatus.OK);
		} catch (IllegalArgumentException e) {
			return new ResponseEntity<>(http.errorHeaders(e.getMessage()), HttpStatus.BAD_REQUEST);
		} catch (EntityNotFoundException e) {
			return new ResponseEntity<>(http.errorHeaders(e.getMessage()), HttpStatus.NOT_FOUND);
		}
	}

	/**
	 * Find the downlink with the given database ID
	 * 
	 * @param id the database ID of the downlink
     * @return HTTP status "OK" and the JSON representation of the requested downlink, or
	 *         HTTP status "BAD_REQUEST" and an error message, if no valid database ID was given, or
	 *         HTTP status "NOT_FOUND" and an error message, if no downlink with the given database ID can be found, or
	 *         HTTP status "FORBIDDEN" and an error message, if a cross-mission data access was attempted
	 */
	@Override
	public ResponseEntity<RestDownlink> getDownlinkById(Long id) {
		if (logger.isTraceEnabled()) logger.trace(">>> getDownlinkById({})", id);
		
		try {
			return new ResponseEntity<>(
					downlinkManager.getDownlinkById(id), HttpStatus.OK);
		} catch (IllegalArgumentException e) {
			return new ResponseEntity<>(http.errorHeaders(e.getMessage()), HttpStatus.BAD_REQUEST);
		} catch (EntityNotFoundException e) {
			return new ResponseEntity<>(http.errorHeaders(e.getMessage()), HttpStatus.NOT_FOUND);
		} catch (SecurityException e) {
			return new ResponseEntity<>(http.errorHeaders(e.getMessage()), HttpStatus.FORBIDDEN);
		}
	}

	/**
	 * Delete a downlink by database ID
	 * 
	 * @param id the database ID of the downlink
     * @return HTTP status "NO_CONTENT" and an empty body on success, or
	 *         HTTP status "BAD_REQUEST" and an error message, if no valid database ID was given, or
	 *         HTTP status "NOT_FOUND" and an error message, if no downlink with the given database ID can be found, or
	 *         HTTP status "FORBIDDEN" and an error message, if a cross-mission data access was attempted
	 */
	@Override
	public ResponseEntity<?> deleteDownlinkById(Long id) {
		if (logger.isTraceEnabled()) logger.trace(">>> deleteDownlinkById({})", id);
		
		try {
			downlinkManager.deleteDownlinkById(id);
			return new ResponseEntity<>(HttpStatus.NO_CONTENT);
		} catch (IllegalArgumentException e) {
			return new ResponseEntity<>(http.errorHeaders(e.getMessage()), HttpStatus.BAD_REQUEST);
		} catch (EntityNotFoundException e) {
			return new ResponseEntity<>(http.errorHeaders(e.getMessage()), HttpStatus.NOT_FOUND);
		} catch (SecurityException e) {
			return new ResponseEntity<>(http.errorHeaders(e.getMessage()), HttpStatus.FORBIDDEN);
		}
	}

	/**
	 * Update the downlink with the given database ID from the given JSON object
	 * 
	 * @param id the database ID of the downlink
	 * @param restDownlink a JSON object containing the modified (and unmodified) attributes
     * @return HTTP status "OK" and the JSON representation of the updated downlink, or
	 *         HTTP status "NOT_MODIFIED" and an informational message, if the update did not result in a data change, or
	 *         HTTP status "NOT_FOUND" and an error message, if no downlink with the given database ID can be found, or
	 *         HTTP status "BAD_REQUEST" and an error message, if the request is not processable, or
	 *         HTTP status "FORBIDDEN" and an error message, if a cross-mission data access was attempted, or 
	 *         HTTP status "CONFLICT" and an error message, if the downlink has been modified since retrieval by the client
	 */
	@Override
	public ResponseEntity<RestDownlink> modifyDownlink(Long id, RestDownlink restDownlink) {
		if (logger.isTraceEnabled()) logger.trace(">>> modifyDownlink({}, {})", id,
				null == restDownlink ? null : restDownlink.getDownlinkId());
		
		try {
			return new ResponseEntity<>(downlinkManager.modifyDownlink(id, restDownlink), HttpStatus.OK);
		} catch (NotModifiedException e) {
			return new ResponseEntity<>(http.errorHeaders(e.getMessage()), HttpStatus.NOT_MODIFIED);
		} catch (EntityNotFoundException e) {
			return new ResponseEntity<>(http.errorHeaders(e.getMessage()), HttpStatus.NOT_FOUND);
		} catch (IllegalArgumentException e) {
			return new ResponseEntity<>(http.errorHeaders(e.getMessage()), HttpStatus.BAD_REQUEST);
		} catch (SecurityException e) {
			return new ResponseEntity<>(http.errorHeaders(e.getMessage()), HttpStatus.FORBIDDEN);
		} catch (ConcurrentModificationException e) {
			return new ResponseEntity<>(http.errorHeaders(e.getMessage()), HttpStatus.CONFLICT);
		}
	}

	/**
	 * Add a data segment to an existing downlink
	 * 
	 * @param id the database ID of the downlink
	 * @param spacecraftCode the spacecraft code
	 * @param payload the spacecraft payload name
	 * @param datatakeId the (external) datatake ID
	 * @param segmentNumber the data segment number
	 * @return HTTP status "OK" and the JSON representation of the changed downlink, or
	 *         HTTP status "NOT_MODIFIED" and an informational message, if the downlink already contains the data segment, or
	 *         HTTP status "BAD_REQUEST" and an error message, if the request is not processable (e. g. the data segment
	 *         already belongs to another downlink), or
	 *         HTTP status "NOT_FOUND" and an error message, if no downlink with the given database ID or no data segment
	 *         with the given identification can be found, or
	 *         HTTP status "FORBIDDEN" and an error message, if a cross-mission data access was attempted
	 */
	@Override
	public ResponseEntity<RestDownlink> addDataSegment(Long id, String spacecraftCode, String payload, String datatakeId,
			Long segmentNumber) {
		if (logger.isTraceEnabled())
			logger.trace(">>> addDataSegment({}, {}, {}, {}, {})", id, spacecraftCode, payload, datatakeId, segmentNumber);
		
		try {
			return new ResponseEntity<>(
					downlinkManager.addDataSegment(id, spacecraftCode, payload, datatakeId, segmentNumber), HttpStatus.OK);
		} catch (NotModifiedException e) {
			return new ResponseEntity<>(http.errorHeaders(e.getMessage()), HttpStatus.NOT_MODIFIED);
		} catch (IllegalArgumentException e) {
			return new ResponseEntity<>(http.errorHeaders(e.getMessage()), HttpStatus.BAD_REQUEST);
		} catch (EntityNotFoundException e) {
			return new ResponseEntity<>(http.errorHeaders(e.getMessage()), HttpStatus.NOT_FOUND);
		} catch (SecurityException e) {
			return new ResponseEntity<>(http.errorHeaders(e.getMessage()), HttpStatus.FORBIDDEN);
		}
	}

	/**
	 * Remove a data segment by database ID
	 * 
	 * @param dsid the database ID of the data segment to remove
	 * @param id the database ID of the downlink
	 * @return HTTP status "OK" and the JSON representation of the changed downlink, or
	 *         HTTP status "BAD_REQUEST" and an error message, if no valid database ID was given, or
	 *         HTTP status "NOT_FOUND" and an error message, if no downlink with the given database ID can be found or
	 *         the data segment does not belong to the downlink, or
	 *         HTTP status "FORBIDDEN" and an error message, if a cross-mission data access was attempted
	 */
	@Override
	public ResponseEntity<RestDownlink> removeDataSegment(Long dsid, Long id) {
		if (logger.isTraceEnabled()) logger.trace(">>> removeDataSegment({}, {})", dsid, id);
		
		try {
			return new ResponseEntity<>(
					downlinkManager.removeDataSegment(dsid, id), HttpStatus.OK);
		} catch (IllegalArgumentException e) {
			return new ResponseEntity<>(http.errorHeaders(e.getMessage()), HttpStatus.BAD_REQUEST);
		} catch (EntityNotFoundException e) {
			return new ResponseEntity<>(http.errorHeaders(e.getMessage()), HttpStatus.NOT_FOUND);
		} catch (SecurityException e) {
			return new ResponseEntity<>(http.errorHeaders(e.getMessage()), HttpStatus.FORBIDDEN);
		}
	}

}
