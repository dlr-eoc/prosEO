/**
 * GroundStationUtil.java
 *
 * (c) 2026 Dr. Bassler & Co. Managementberatung GmbH
 */
package de.dlr.proseo.dtmgr.rest.model;

import de.dlr.proseo.logging.logger.ProseoLogger;
import de.dlr.proseo.model.GroundStation;

/**
 * Utility methods for ground stations, e. g. for conversion between prosEO model and REST model
 *
 * @author Dr. Thomas Bassler supported by Claude
 */
public class GroundStationUtil {

	/** A logger for this class */
	private static ProseoLogger logger = new ProseoLogger(GroundStationUtil.class);

	/**
	 * Converts a ground station in database format to a REST interface ground station representation
	 *
	 * @param modelGroundStation the ground station in database format
	 * @return a REST interface representation of a ground station
	 */
	public static RestGroundStation toRestGroundStation(GroundStation modelGroundStation) {
		if (logger.isTraceEnabled()) logger.trace(">>> toRestGroundStation({})",
				(null == modelGroundStation ? "null" : modelGroundStation.getStationId()));

		if (null == modelGroundStation)
			return null;

		RestGroundStation restGroundStation = new RestGroundStation();
		restGroundStation.setId(modelGroundStation.getId());
		restGroundStation.setVersion(Long.valueOf(modelGroundStation.getVersion()));
		restGroundStation.setStationId(modelGroundStation.getStationId());
		restGroundStation.setStationName(modelGroundStation.getStationName());

		return restGroundStation;
	}

	/**
	 * Converts a REST interface ground station to a ground station in database format
	 *
	 * @param restGroundStation the REST interface ground station
	 * @return a ground station in database format
	 */
	public static GroundStation toModelGroundStation(RestGroundStation restGroundStation) {
		if (logger.isTraceEnabled()) logger.trace(">>> toModelGroundStation({})",
				(null == restGroundStation ? "null" : restGroundStation.getStationId()));

		if (null == restGroundStation)
			return null;

		GroundStation modelGroundStation = new GroundStation();

		if (null != restGroundStation.getId() && 0 != restGroundStation.getId()) {
			modelGroundStation.setId(restGroundStation.getId());
			while (modelGroundStation.getVersion() < restGroundStation.getVersion()) {
				modelGroundStation.incrementVersion();
			}
		}

		modelGroundStation.setStationId(restGroundStation.getStationId());
		modelGroundStation.setStationName(restGroundStation.getStationName());

		return modelGroundStation;
	}
}
