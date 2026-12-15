/**
 * GroundstationControllerImpl.java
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

import de.dlr.proseo.dtmgr.rest.model.RestGroundStation;
import de.dlr.proseo.logging.http.HttpPrefix;
import de.dlr.proseo.logging.http.ProseoHttp;
import de.dlr.proseo.logging.logger.ProseoLogger;
import de.dlr.proseo.model.util.NotModifiedException;
import jakarta.persistence.EntityNotFoundException;

/**
 * Spring MVC controller for the prosEO Datatake Manager; implements the services required to handle ground stations
 * 
 * @author Dr. Thomas Bassler
 */
@Component
public class GroundstationControllerImpl implements GroundstationController {

	/** The ground station manager */
	@Autowired
	GroundStationManager groundStationManager;

	/** A logger for this class */
	private static ProseoLogger logger = new ProseoLogger(GroundstationControllerImpl.class);
	private static ProseoHttp http = new ProseoHttp(logger, HttpPrefix.DATATAKE_MGR);

	/**
	 * Get the ground stations in the database (optionally filtered by ground station ID and ground station name);
	 * ground stations are mission-independent
	 *
	 * @param stationId the ground station ID (optional)
	 * @param stationName the ground station name, may contain '*' as a wildcard (optional)
	 * @param recordFrom first record of filtered and ordered result to return (optional, default first)
	 * @param recordTo last record of filtered and ordered result to return (optional, default last)
	 * @param orderBy array of strings containing a column name and an optional sort direction (ASC/DESC), may be empty
	 * @return HTTP status "OK" and the Json representation of a ground station list, or
	 *         HTTP status "BAD_REQUEST" and an error message, if the last record number is below the first record number
	 *         or if any of the sort criteria is invalid, or
	 *         HTTP status "NOT_FOUND" and an error message, if no ground station with the given search criteria can be found
	 */
	@Override
	public ResponseEntity<List<RestGroundStation>> getGroundStations(String stationId, String stationName, Long recordFrom,
			Long recordTo, String[] orderBy) {
		if (logger.isTraceEnabled())
			logger.trace(">>> getGroundStations({}, {}, {}, {}, {})", stationId, stationName, recordFrom, recordTo, orderBy);

		try {
			return new ResponseEntity<>(
					groundStationManager.getGroundStations(stationId, stationName, recordFrom, recordTo, orderBy),
					HttpStatus.OK);
		} catch (IllegalArgumentException e) {
			return new ResponseEntity<>(http.errorHeaders(e.getMessage()), HttpStatus.BAD_REQUEST);
		} catch (EntityNotFoundException e) {
			return new ResponseEntity<>(http.errorHeaders(e.getMessage()), HttpStatus.NOT_FOUND);
		}
	}

	/**
	 * Create a ground station from the given JSON object
	 *
	 * @param restGroundStation a JSON representation of a ground station
	 * @return HTTP status "CREATED" and the JSON representation of the new ground station, or
	 *         HTTP status "BAD_REQUEST" and an error message, if the request is not processable (e. g. mandatory attributes
	 *         are missing or a ground station with the same station ID already exists)
	 */
	@Override
	public ResponseEntity<RestGroundStation> createGroundStation(RestGroundStation restGroundStation) {
		if (logger.isTraceEnabled()) logger.trace(">>> createGroundStation({})",
				null == restGroundStation ? null : restGroundStation.getStationId());

		try {
			return new ResponseEntity<>(
					groundStationManager.createGroundStation(restGroundStation), HttpStatus.CREATED);
		} catch (IllegalArgumentException e) {
			return new ResponseEntity<>(http.errorHeaders(e.getMessage()), HttpStatus.BAD_REQUEST);
		}
	}

	/**
	 * Count ground stations in the database (optionally filtered by ground station ID and ground station name);
	 * ground stations are mission-independent
	 *
	 * @param stationId the ground station ID (optional)
	 * @param stationName the ground station name, may contain '*' as a wildcard (optional)
	 * @return HTTP status "OK" and the number of ground stations as plain text, or
	 *         HTTP status "NOT_FOUND" and an error message, if no ground stations with the given search criteria can be found
	 */
	@Override
	public ResponseEntity<?> countGroundStations(String stationId, String stationName) {
		if (logger.isTraceEnabled()) logger.trace(">>> countGroundStations({}, {})", stationId, stationName);

		try {
			return new ResponseEntity<>(
					groundStationManager.countGroundStations(stationId, stationName), HttpStatus.OK);
		} catch (EntityNotFoundException e) {
			return new ResponseEntity<>(http.errorHeaders(e.getMessage()), HttpStatus.NOT_FOUND);
		}
	}

	/**
	 * Find the ground station with the given database ID
	 *
	 * @param id the database ID of the ground station
	 * @return HTTP status "OK" and the JSON representation of the requested ground station, or
	 *         HTTP status "BAD_REQUEST" and an error message, if no valid database ID was given, or
	 *         HTTP status "NOT_FOUND" and an error message, if no ground station with the given database ID can be found
	 */
	@Override
	public ResponseEntity<RestGroundStation> getGroundStationById(Long id) {
		if (logger.isTraceEnabled()) logger.trace(">>> getGroundStationById({})", id);

		try {
			return new ResponseEntity<>(
					groundStationManager.getGroundStationById(id), HttpStatus.OK);
		} catch (IllegalArgumentException e) {
			return new ResponseEntity<>(http.errorHeaders(e.getMessage()), HttpStatus.BAD_REQUEST);
		} catch (EntityNotFoundException e) {
			return new ResponseEntity<>(http.errorHeaders(e.getMessage()), HttpStatus.NOT_FOUND);
		}
	}

	/**
	 * Delete a ground station by database ID
	 *
	 * @param id the database ID of the ground station
	 * @return HTTP status "NO_CONTENT" and an empty body on success, or
	 *         HTTP status "BAD_REQUEST" and an error message, if no valid database ID was given or if the ground station
	 *         is still referenced by downlinks or data segments, or
	 *         HTTP status "NOT_FOUND" and an error message, if no ground station with the given database ID can be found
	 */
	@Override
	public ResponseEntity<?> deleteGroundStationById(Long id) {
		if (logger.isTraceEnabled()) logger.trace(">>> deleteGroundStationById({})", id);

		try {
			groundStationManager.deleteGroundStationById(id);
			return new ResponseEntity<>(HttpStatus.NO_CONTENT);
		} catch (IllegalArgumentException e) {
			return new ResponseEntity<>(http.errorHeaders(e.getMessage()), HttpStatus.BAD_REQUEST);
		} catch (EntityNotFoundException e) {
			return new ResponseEntity<>(http.errorHeaders(e.getMessage()), HttpStatus.NOT_FOUND);
		}
	}

	/**
	 * Update the ground station with the given database ID from the given JSON object
	 *
	 * @param id the database ID of the ground station
	 * @param restGroundStation a JSON object containing the modified (and unmodified) attributes
	 * @return HTTP status "OK" and the JSON representation of the updated ground station, or
	 *         HTTP status "NOT_MODIFIED" and an informational message, if the update did not result in a data change, or
	 *         HTTP status "NOT_FOUND" and an error message, if no ground station with the given database ID can be found, or
	 *         HTTP status "BAD_REQUEST" and an error message, if the request is not processable, or
	 *         HTTP status "CONFLICT" and an error message, if the ground station has been modified since retrieval by the client
	 */
	@Override
	public ResponseEntity<RestGroundStation> modifyGroundStation(Long id, RestGroundStation restGroundStation) {
		if (logger.isTraceEnabled()) logger.trace(">>> modifyGroundStation({}, {})", id,
				null == restGroundStation ? null : restGroundStation.getStationId());

		try {
			return new ResponseEntity<>(groundStationManager.modifyGroundStation(id, restGroundStation), HttpStatus.OK);
		} catch (NotModifiedException e) {
			return new ResponseEntity<>(http.errorHeaders(e.getMessage()), HttpStatus.NOT_MODIFIED);
		} catch (EntityNotFoundException e) {
			return new ResponseEntity<>(http.errorHeaders(e.getMessage()), HttpStatus.NOT_FOUND);
		} catch (IllegalArgumentException e) {
			return new ResponseEntity<>(http.errorHeaders(e.getMessage()), HttpStatus.BAD_REQUEST);
		} catch (ConcurrentModificationException e) {
			return new ResponseEntity<>(http.errorHeaders(e.getMessage()), HttpStatus.CONFLICT);
		}
	}

}
