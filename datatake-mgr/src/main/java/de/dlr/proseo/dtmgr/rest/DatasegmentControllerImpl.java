/**
 * DatasegmentControllerImpl.java
 */
package de.dlr.proseo.dtmgr.rest;

import java.util.ConcurrentModificationException;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;

import de.dlr.proseo.dtmgr.rest.model.RestDataSegment;
import de.dlr.proseo.dtmgr.rest.model.RestDatatake;
import de.dlr.proseo.logging.http.HttpPrefix;
import de.dlr.proseo.logging.http.ProseoHttp;
import de.dlr.proseo.logging.logger.ProseoLogger;
import de.dlr.proseo.logging.messages.DatatakeMgrMessage;
import jakarta.persistence.EntityNotFoundException;

/**
 * 
 */
@Component
public class DatasegmentControllerImpl implements DatasegmentController {

	/** The data segment manager */
	@Autowired
	DatasegmentManager datasegmentManager;

	/** A logger for this class */
	private static ProseoLogger logger = new ProseoLogger(DatasegmentControllerImpl.class);
	private static ProseoHttp http = new ProseoHttp(logger, HttpPrefix.DATATAKE_MGR);
	
	/**
	 * Add a data segment to an existing datatake
	 * 
	 * @param restDataSegment the data segment to add (including key information on the datatake)
	 * @return HTTP status "CREATED" and the JSON representation of the changed datatake, or
	 *         HTTP status "BAD_REQUEST" and an error message, if the request is not processable, or
	 *         HTTP status "FORBIDDEN" and an error message, if a cross-mission data access was attempted
	 */
	@Override
	public ResponseEntity<RestDatatake> addDataSegment(RestDataSegment restDataSegment) {
		if (logger.isTraceEnabled()) logger.trace(">>> addDataSegment({})", 
				null == restDataSegment ? null : restDataSegment.getDatatakeId() + "/" + restDataSegment.getSegmentNumber());
		
		try {
			return new ResponseEntity<>(
					datasegmentManager.addDataSegment(restDataSegment), HttpStatus.CREATED);
		} catch (IllegalArgumentException e) {
			return new ResponseEntity<>(http.errorHeaders(e.getMessage()), HttpStatus.BAD_REQUEST);
		} catch (SecurityException e) {
			return new ResponseEntity<>(http.errorHeaders(e.getMessage()), HttpStatus.FORBIDDEN);
		}
	}

	/**
	 * Delete a data segment by database ID
	 * 
	 * @param id the database ID of the data segment
     * @return HTTP status "NO_CONTENT" and an empty body on success, or
	 *         HTTP status "BAD_REQUEST" and an error message, if no valid database ID was given, or
	 *         HTTP status "NOT_FOUND" and an error message, if no data segment with the given database ID can be found, or
	 *         HTTP status "FORBIDDEN" and an error message, if a cross-mission data access was attempted
	 */
	@Override
	public ResponseEntity<?> deleteDataSegmentById(Long id) {
		if (logger.isTraceEnabled()) logger.trace(">>> deleteDataSegmentById({})", id);
		
		try {
			datasegmentManager.deleteDataSegmentById(id);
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
	 * Update the data segment with the given database ID from the given JSON object
	 * 
	 * @param id the database ID of the data segment
	 * @param restDatatake a JSON object containing the modified (and unmodified) attributes
     * @return HTTP status "OK" and the JSON representation of the updated datatake, or
	 *         HTTP status "NOT_MODIFIED" and an informational message, if the update did not result in a data change, or
	 *         HTTP status "NOT_FOUND" and an error message, if no data segment with the given database ID can be found, or
	 *         HTTP status "BAD_REQUEST" and an error message, if the request is not processable, or
	 *         HTTP status "FORBIDDEN" and an error message, if a cross-mission data access was attempted
	 */
	@Override
	public ResponseEntity<RestDatatake> modifyDataSegment(Long id, RestDataSegment restDataSegment) {
		if (logger.isTraceEnabled()) logger.trace(">>> modifyDataSegment({}, {})", id,
				null == restDataSegment ? null : restDataSegment.getDatatakeId() + "/" + restDataSegment.getSegmentNumber());
		
		try {
			RestDatatake changedDatatake = datasegmentManager.modifyDataSegment(id, restDataSegment);
			boolean segmentChanged = false;
			for (RestDataSegment changedSegment: changedDatatake.getDataSegments()) {
				if (id.equals(changedSegment.getId())) {
					segmentChanged = !changedSegment.getVersion().equals(restDataSegment.getVersion());
					break;
				}
			}
			if (!segmentChanged) {
				return new ResponseEntity<>(http.errorHeaders(logger.log(DatatakeMgrMessage.DATA_SEGMENT_NOT_MODIFIED, id)),
						HttpStatus.NOT_MODIFIED);
			}
			return new ResponseEntity<>(changedDatatake, HttpStatus.OK);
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

}
