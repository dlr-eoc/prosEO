/**
 * DtgroupControllerImpl.java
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

import de.dlr.proseo.dtmgr.rest.model.RestDatatakeGroup;
import de.dlr.proseo.logging.http.HttpPrefix;
import de.dlr.proseo.logging.http.ProseoHttp;
import de.dlr.proseo.logging.logger.ProseoLogger;
import de.dlr.proseo.logging.messages.DatatakeMgrMessage;
import jakarta.persistence.EntityNotFoundException;

/**
 * Spring MVC controller for the prosEO Datatake Manager; implements the services required to handle datatake groups
 * 
 * @author Dr. Thomas Bassler
 */
@Component
public class DtgroupControllerImpl implements DtgroupController {

	/** The datatake group manager */
	@Autowired
	DatatakeGroupManager datatakeGroupManager;

	/** A logger for this class */
	private static ProseoLogger logger = new ProseoLogger(DtgroupControllerImpl.class);
	private static ProseoHttp http = new ProseoHttp(logger, HttpPrefix.DATATAKE_MGR);
	
	/**
	 * Get the datatake groups in the database (optionally using a lower and/or upper bound of the datatake group identifier)
	 * 
	 * @param dtGroupIdentifier the (external) datatake group identifier (optional)
	 * @param startTimeFrom earliest sensing start time (optional)
	 * @param startTimeTo latest sensing start time (optional)
	 * @param recordFrom first record of filtered and ordered result to return (optional, default first)
	 * @param recordTo last record of filtered and ordered result to return (optional, default last)
	 * @param orderBy array of strings containing a column name and an optional sort direction (ASC/DESC), may be empty
     * @return HTTP status "OK" and the Json representation of a datatake group list, or
	 *         HTTP status "BAD_REQUEST" and an error message, if the last record number is below the first record number,
	 *         if the start times are invalid or if any of the sort criteria is invalid, or
	 *         HTTP status "NOT_FOUND" and an error message, if no datatake groups with the given search criteria can be found
	 */
	@Override
	public ResponseEntity<List<RestDatatakeGroup>> getDatatakeGroups(String dtGroupIdentifier, String startTimeFrom,
			String startTimeTo, Long recordFrom, Long recordTo, String[] orderBy) {
		if (logger.isTraceEnabled())
			logger.trace(">>> getDatatakeGroups({}, {}, {})", dtGroupIdentifier, startTimeFrom, startTimeTo);
		
		try {
			return new ResponseEntity<>(
					datatakeGroupManager.getDatatakeGroups(dtGroupIdentifier, startTimeFrom, startTimeTo, recordFrom, recordTo, orderBy),
					HttpStatus.OK);
		} catch (IllegalArgumentException e) {
			return new ResponseEntity<>(http.errorHeaders(e.getMessage()), HttpStatus.BAD_REQUEST);
		} catch (EntityNotFoundException e) {
			return new ResponseEntity<>(http.errorHeaders(e.getMessage()), HttpStatus.NOT_FOUND);
		}
	}

	/**
	 * Create a datatake group from the given JSON object
	 * 
	 * @param restDatatakeGroup a JSON representation of a datatake group
	 * @return HTTP status "CREATED" and the JSON representation of the new datatake group, or
	 *         HTTP status "BAD_REQUEST" and an error message, if the request is not processable, or
	 *         HTTP status "FORBIDDEN" and an error message, if a cross-mission data access was attempted
	 */
	@Override
	public ResponseEntity<RestDatatakeGroup> createDatatakeGroup(RestDatatakeGroup restDatatakeGroup) {
		if (logger.isTraceEnabled()) logger.trace(">>> createDatatakeGroup({})", 
				null == restDatatakeGroup ? null : restDatatakeGroup.getDtGroupIdentifier());
		
		try {
			return new ResponseEntity<>(
					datatakeGroupManager.createDatatakeGroup(restDatatakeGroup), HttpStatus.CREATED);
		} catch (IllegalArgumentException e) {
			return new ResponseEntity<>(http.errorHeaders(e.getMessage()), HttpStatus.BAD_REQUEST);
		} catch (SecurityException e) {
			return new ResponseEntity<>(http.errorHeaders(e.getMessage()), HttpStatus.FORBIDDEN);
		}
	}

	/**
	 * Count datatake groups filtered by datatake group identifier, start time range;
	 * only datatake groups belonging to the mission the user is logged in to will be counted
	 * 
	 * @param dtGroupIdentifier the (external) datatake group identifier (optional)
	 * @param startTimeFrom earliest sensing start time (optional)
	 * @param startTimeTo latest sensing start time (optional)
	 * @return HTTP status "OK" and the number of datatake groups as plain text, or
	 *         HTTP status "BAD_REQUEST" and an error message, if the start times are invalid, or
	 *         HTTP status "NOT_FOUND" and an error message, if no datatake groups with the given search criteria can be found
	 */
	@Override
	public ResponseEntity<?> countDatatakeGroups(String dtGroupIdentifier, String startTimeFrom, String startTimeTo) {
		if (logger.isTraceEnabled()) logger.trace(">>> countDatatakeGroups({}, {}, {})",
				dtGroupIdentifier, startTimeFrom, startTimeTo);
		
		try {
			return new ResponseEntity<>(
					datatakeGroupManager.countDatatakeGroups(dtGroupIdentifier, startTimeFrom, startTimeTo), HttpStatus.OK);
		} catch (IllegalArgumentException e) {
			return new ResponseEntity<>(http.errorHeaders(e.getMessage()), HttpStatus.BAD_REQUEST);
		} catch (EntityNotFoundException e) {
			return new ResponseEntity<>(http.errorHeaders(e.getMessage()), HttpStatus.NOT_FOUND);
		}
	}

	/**
	 * Find the datatake group with the given database ID
	 * 
	 * @param id the database ID of the datatake group
     * @return HTTP status "OK" and the JSON representation of the requested datatake group, or
	 *         HTTP status "BAD_REQUEST" and an error message, if no valid database ID was given, or
	 *         HTTP status "NOT_FOUND" and an error message, if no datatake group with the given database ID can be found, or
	 *         HTTP status "FORBIDDEN" and an error message, if a cross-mission data access was attempted
	 */
	@Override
	public ResponseEntity<RestDatatakeGroup> getDatatakeGroupById(Long id) {
		if (logger.isTraceEnabled()) logger.trace(">>> getDatatakeGroupById({})", id);
		
		try {
			return new ResponseEntity<>(
					datatakeGroupManager.getDatatakeGroupById(id), HttpStatus.OK);
		} catch (IllegalArgumentException e) {
			return new ResponseEntity<>(http.errorHeaders(e.getMessage()), HttpStatus.BAD_REQUEST);
		} catch (EntityNotFoundException e) {
			return new ResponseEntity<>(http.errorHeaders(e.getMessage()), HttpStatus.NOT_FOUND);
		} catch (SecurityException e) {
			return new ResponseEntity<>(http.errorHeaders(e.getMessage()), HttpStatus.FORBIDDEN);
		}
	}

	/**
	 * Delete a datatake group by database ID
	 * 
	 * @param id the database ID of the datatake group
     * @return HTTP status "NO_CONTENT" and an empty body on success, or
	 *         HTTP status "BAD_REQUEST" and an error message, if no valid database ID was given, or
	 *         HTTP status "NOT_FOUND" and an error message, if no datatake group with the given database ID can be found, or
	 *         HTTP status "FORBIDDEN" and an error message, if a cross-mission data access was attempted
	 */
	@Override
	public ResponseEntity<?> deleteDatatakeGroupById(Long id) {
		if (logger.isTraceEnabled()) logger.trace(">>> deleteDatatakeGroupById({})", id);
		
		try {
			datatakeGroupManager.deleteDatatakeGroupById(id);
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
	 * Update the datatake group with the given database ID from the given JSON object
	 * 
	 * @param id the database ID of the datatake group
	 * @param restDatatakeGroup a JSON object containing the modified (and unmodified) attributes
     * @return HTTP status "OK" and the JSON representation of the updated datatake group, or
	 *         HTTP status "NOT_MODIFIED" and an informational message, if the update did not result in a data change, or
	 *         HTTP status "NOT_FOUND" and an error message, if no datatake group with the given database ID can be found, or
	 *         HTTP status "BAD_REQUEST" and an error message, if the request is not processable, or
	 *         HTTP status "FORBIDDEN" and an error message, if a cross-mission data access was attempted, or 
	 *         HTTP status "CONFLICT" and an error message, if the datatake group has been modified since retrieval by the client
	 */
	@Override
	public ResponseEntity<RestDatatakeGroup> modifyDatatakeGroup(Long id, RestDatatakeGroup restDatatakeGroup) {
		if (logger.isTraceEnabled()) logger.trace(">>> modifyDatatakeGroup({}, {})", id,
				null == restDatatakeGroup ? null : restDatatakeGroup.getDtGroupIdentifier());
		
		try {
			RestDatatakeGroup changedDatatakeGroup = datatakeGroupManager.modifyDatatakeGroup(id, restDatatakeGroup);
			if (changedDatatakeGroup.getVersion().equals(restDatatakeGroup.getVersion())) {
				return new ResponseEntity<>(http.errorHeaders(logger.log(DatatakeMgrMessage.DATATAKE_GROUP_NOT_MODIFIED, id)),
						HttpStatus.NOT_MODIFIED);
			}
			return new ResponseEntity<>(changedDatatakeGroup, HttpStatus.OK);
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
	 * Add a datatake to an existing datatake group
	 * 
	 * @param id the database ID of the datatake group
	 * @param spacecraftCode the spacecraft code
	 * @param payload the spacecraft payload name
	 * @param datatakeId the (external) datatake ID
	 * @return HTTP status "OK" and the JSON representation of the changed datatake group, or
	 *         HTTP status "NOT_MODIFIED" and an informational message, if the datatake group already contains a datatake
	 *         with the given datatake ID, or
	 *         HTTP status "BAD_REQUEST" and an error message, if the request is not processable (e. g. the datatake already
	 *         belongs to another datatake group), or
	 *         HTTP status "NOT_FOUND" and an error message, if no datatake group with the given database ID or no datatake
	 *         with the given identification can be found, or
	 *         HTTP status "FORBIDDEN" and an error message, if a cross-mission data access was attempted
	 */
	@Override
	public ResponseEntity<RestDatatakeGroup> addDatatake(Long id, String spacecraftCode, String payload, String datatakeId) {
		if (logger.isTraceEnabled()) logger.trace(">>> addDatatake({}, {}, {}, {})", id, spacecraftCode, payload, datatakeId);
		
		try {
			return new ResponseEntity<>(
					datatakeGroupManager.addDatatake(id, spacecraftCode, payload, datatakeId), HttpStatus.OK);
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
	 * Remove a datatake by database ID
	 * 
	 * @param dtid the database ID of the datatake to remove
	 * @param id the database ID of the datatake group
	 * @return HTTP status "OK" and the JSON representation of the changed datatake group, or
	 *         HTTP status "BAD_REQUEST" and an error message, if no valid database ID was given, or
	 *         HTTP status "NOT_FOUND" and an error message, if no datatake group with the given database ID can be found or
	 *         the datatake does not belong to the datatake group, or
	 *         HTTP status "FORBIDDEN" and an error message, if a cross-mission data access was attempted
	 */
	@Override
	public ResponseEntity<RestDatatakeGroup> removeDatatake(Long dtid, Long id) {
		if (logger.isTraceEnabled()) logger.trace(">>> removeDatatake({}, {})", dtid, id);
		
		try {
			return new ResponseEntity<>(
					datatakeGroupManager.removeDatatake(dtid, id), HttpStatus.OK);
		} catch (IllegalArgumentException e) {
			return new ResponseEntity<>(http.errorHeaders(e.getMessage()), HttpStatus.BAD_REQUEST);
		} catch (EntityNotFoundException e) {
			return new ResponseEntity<>(http.errorHeaders(e.getMessage()), HttpStatus.NOT_FOUND);
		} catch (SecurityException e) {
			return new ResponseEntity<>(http.errorHeaders(e.getMessage()), HttpStatus.FORBIDDEN);
		}
	}

}
