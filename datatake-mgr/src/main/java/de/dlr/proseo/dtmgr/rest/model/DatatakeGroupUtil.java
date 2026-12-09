/**
 * DatatakeGroupUtil.java
 *
 * (c) 2026 Dr. Bassler & Co. Managementberatung GmbH
 */
package de.dlr.proseo.dtmgr.rest.model;

import java.time.DateTimeException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import de.dlr.proseo.logging.logger.ProseoLogger;
import de.dlr.proseo.model.Datatake;
import de.dlr.proseo.model.DatatakeGroup;

/**
 * Utility methods for datatake groups, e. g. for conversion between prosEO model and REST model
 *
 * @author Dr. Thomas Bassler supported by Claude
 */
public class DatatakeGroupUtil {

	/** A logger for this class */
	private static ProseoLogger logger = new ProseoLogger(DatatakeGroupUtil.class);

	/**
	 * Converts a datatake group in database format to a REST interface datatake group representation (the datatakes
	 * of the group are ordered by database ID)
	 *
	 * @param modelDatatakeGroup the datatake group in database format
	 * @return a REST interface representation of a datatake group
	 * @throws DateTimeException if an error occurs during formatting of any of the timestamps of the datatakes
	 */
	public static RestDatatakeGroup toRestDatatakeGroup(DatatakeGroup modelDatatakeGroup) throws DateTimeException {
		if (logger.isTraceEnabled()) logger.trace(">>> toRestDatatakeGroup({})",
				(null == modelDatatakeGroup ? "null" : modelDatatakeGroup.getDtGroupIdentifier()));

		if (null == modelDatatakeGroup)
			return null;

		RestDatatakeGroup restDatatakeGroup = new RestDatatakeGroup();
		restDatatakeGroup.setId(modelDatatakeGroup.getId());
		restDatatakeGroup.setVersion(Long.valueOf(modelDatatakeGroup.getVersion()));
		restDatatakeGroup.setMissionCode(modelDatatakeGroup.getMission().getCode());
		restDatatakeGroup.setDtGroupIdentifier(modelDatatakeGroup.getDtGroupIdentifier());

		List<Datatake> modelDatatakes = new ArrayList<>(modelDatatakeGroup.getDatatakes());
		modelDatatakes.sort(Comparator.comparing(Datatake::getId));
		for (Datatake modelDatatake: modelDatatakes) {
			restDatatakeGroup.getDatatakes().add(DatatakeUtil.toRestDatatake(modelDatatake));
		}

		return restDatatakeGroup;
	}

	/**
	 * Converts a REST interface datatake group to a datatake group in database format (without mission and datatakes,
	 * which must be set by the caller)
	 *
	 * @param restDatatakeGroup the REST interface datatake group
	 * @return a datatake group in database format
	 */
	public static DatatakeGroup toModelDatatakeGroup(RestDatatakeGroup restDatatakeGroup) {
		if (logger.isTraceEnabled()) logger.trace(">>> toModelDatatakeGroup({})",
				(null == restDatatakeGroup ? "null" : restDatatakeGroup.getDtGroupIdentifier()));

		if (null == restDatatakeGroup)
			return null;

		DatatakeGroup modelDatatakeGroup = new DatatakeGroup();

		if (null != restDatatakeGroup.getId() && 0 != restDatatakeGroup.getId()) {
			modelDatatakeGroup.setId(restDatatakeGroup.getId());
			while (modelDatatakeGroup.getVersion() < restDatatakeGroup.getVersion()) {
				modelDatatakeGroup.incrementVersion();
			}
		}

		modelDatatakeGroup.setDtGroupIdentifier(restDatatakeGroup.getDtGroupIdentifier());

		return modelDatatakeGroup;
	}
}
