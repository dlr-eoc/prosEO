/**
 * DatatakeMgrMessage.java
 * 
 * (C) 2026 Dr. Bassler & Co. Managementberatung GmbH
 */
package de.dlr.proseo.logging.messages;

import org.slf4j.event.Level;

/**
 * A collection of messages needed by the datatake manager.
 *
 * @author Katharina Bassler
 */
public enum DatatakeMgrMessage implements ProseoMessage {

	INVALID_SPACECRAFT_CODE				(3201, Level.ERROR, false, "Invalid spacecraft code {0} for mission {1}", ""),
	BOUNDS_MISMATCH						(3202, Level.ERROR, false, "Upper record number {1} is below lower record number {0}", ""),
	SPACECRAFT_NOT_FOUND				(3203, Level.ERROR, false, "Spacecraft {0} not found in mission {1}", ""),
	DATATAKE_NOT_FOUND					(3204, Level.ERROR, false, "Datatake with database ID {0} not found for mission {1}", ""),
	DATATAKE_ALREADY_PROCESSED			(3205, Level.WARN, false, "Datatake {0} for spacecraft {1} has already been processed", ""),
	DATATAKES_RETRIEVED					(3206, Level.INFO, false, "{0} datatakes retrieved for spacecraft {1}", ""),
	DATATAKE_PROCESSED					(3207, Level.INFO, false, "Datatake {0} for spacecraft {1} marked as processed", ""),
	INVALID_TIME_INTERVAL				(3208, Level.ERROR, false, "Invalid time interval from {0} to {1} for {2}", ""),
	NO_DATATAKES_FOUND					(3209, Level.ERROR, false, "No datatakes with given search criteria found for mission {0}", ""),
	INVALID_SORT_CRITERION				(3210, Level.ERROR, false, "Invalid sort criterion ''{0}''", ""),
	DATATAKE_ID_MISSING					(3211, Level.ERROR, false, "Datatake database ID not set", ""),
	DATATAKE_DATA_MISSING				(3212, Level.ERROR, false, "Datatake data not set", ""),
	DATABASE_ID_NOT_ALLOWED				(3213, Level.ERROR, false, "Database ID must not be set for new {0}", ""),
	INVALID_PAYLOAD						(3214, Level.ERROR, false, "Payload {0} not found for spacecraft {1}", ""),
	ORBIT_NOT_FOUND						(3215, Level.ERROR, false, "Orbit {0} not found for spacecraft {1}", ""),
	DATATAKE_GROUP_NOT_FOUND			(3216, Level.ERROR, false, "Datatake group {0} not found for mission {1}", ""),
	DOWNLINK_NOT_FOUND					(3217, Level.ERROR, false, "Downlink {0} not found for spacecraft {1}", ""),
	GROUND_STATION_NOT_FOUND			(3218, Level.ERROR, false, "Ground station {0} not found", ""),
	DUPLICATE_DATATAKE					(3219, Level.ERROR, false, "Datatake {2} for spacecraft {0} and payload {1} already exists", ""),
	SEGMENT_DATATAKE_MISMATCH			(3220, Level.ERROR, false, "Data segment {0} does not belong to datatake {1}", ""),
	DUPLICATE_SEGMENT_NUMBER			(3221, Level.ERROR, false, "Duplicate segment number {0} in datatake {1}", ""),
	INVALID_TIMESTAMP					(3222, Level.ERROR, false, "Invalid timestamp in datatake {0} ({1})", ""),
	CONCURRENT_UPDATE					(3223, Level.ERROR, false, "The datatake with database ID {0} has been modified since retrieval by the client", ""),
	CONCURRENT_SEGMENT_UPDATE			(3224, Level.ERROR, false, "Data segment {0} of datatake {1} has been modified since retrieval by the client", ""),
	DATATAKE_RETRIEVED					(3225, Level.INFO, false, "Datatake with database ID {0} retrieved", ""),
	DATATAKES_COUNTED					(3226, Level.INFO, false, "{0} datatakes found for mission {1}", ""),
	DATATAKE_CREATED					(3227, Level.INFO, false, "Datatake {0} created for spacecraft {1} (database ID {2})", ""),
	DATATAKE_MODIFIED					(3228, Level.INFO, false, "Datatake with database ID {0} modified", ""),
	DATATAKE_NOT_MODIFIED				(3229, Level.INFO, false, "Datatake with database ID {0} not modified (no changes)", ""),
	DATATAKE_DELETED					(3230, Level.INFO, false, "Datatake with database ID {0} deleted", ""),
	DATATAKE_IDENTIFICATION_CHANGED		(3231, Level.ERROR, false, "Identification of datatake with database ID {0} must not be changed (spacecraft {1}, payload {2}, datatake ID {3})", ""),
	DATA_SEGMENT_ID_MISSING				(3232, Level.ERROR, false, "Data segment database ID not set", ""),
	DATA_SEGMENT_DATA_MISSING			(3233, Level.ERROR, false, "Data segment data not set", ""),
	DATA_SEGMENT_NOT_FOUND				(3234, Level.ERROR, false, "Data segment with database ID {0} not found", ""),
	DATATAKE_NOT_FOUND_FOR_SEGMENT		(3235, Level.ERROR, false, "Datatake {2} for spacecraft {0} and payload {1} not found", ""),
	DATA_SEGMENT_IDENTIFICATION_CHANGED	(3236, Level.ERROR, false, "Identification of data segment with database ID {0} must not be changed (spacecraft {1}, payload {2}, datatake ID {3}, segment number {4})", ""),
	DATA_SEGMENT_ADDED					(3237, Level.INFO, false, "Data segment {0} added to datatake {1} (database ID {2})", ""),
	DATA_SEGMENT_MODIFIED				(3238, Level.INFO, false, "Data segment with database ID {0} modified", ""),
	DATA_SEGMENT_NOT_MODIFIED			(3239, Level.INFO, false, "Data segment with database ID {0} not modified (no changes)", ""),
	DATA_SEGMENT_DELETED				(3240, Level.INFO, false, "Data segment with database ID {0} deleted", ""),
	DATATAKE_GROUP_ID_MISSING			(3241, Level.ERROR, false, "Datatake group database ID not set", ""),
	DATATAKE_GROUP_DATA_MISSING			(3242, Level.ERROR, false, "Datatake group data not set", ""),
	DATATAKE_GROUP_NOT_FOUND_BY_ID		(3243, Level.ERROR, false, "Datatake group with database ID {0} not found", ""),
	NO_DATATAKE_GROUPS_FOUND			(3244, Level.ERROR, false, "No datatake groups with given search criteria found for mission {0}", ""),
	DUPLICATE_DATATAKE_GROUP			(3245, Level.ERROR, false, "Datatake group {0} already exists for mission {1}", ""),
	CONCURRENT_GROUP_UPDATE				(3246, Level.ERROR, false, "The datatake group with database ID {0} has been modified since retrieval by the client", ""),
	DATATAKE_NOT_FOUND_FOR_GROUP		(3247, Level.ERROR, false, "Datatake {2} for spacecraft {0} and payload {1} not found", ""),
	DATATAKE_IN_OTHER_GROUP				(3248, Level.ERROR, false, "Datatake {0} already belongs to datatake group {1}", ""),
	DATATAKE_NOT_IN_GROUP				(3249, Level.ERROR, false, "Datatake with database ID {0} not found in datatake group {1}", ""),
	DATATAKE_MISSION_MISMATCH			(3250, Level.ERROR, false, "Mission {0} of datatake {1} does not match mission {2} of datatake group", ""),
	DATATAKE_GROUPS_RETRIEVED			(3251, Level.INFO, false, "{0} datatake groups retrieved for mission {1}", ""),
	DATATAKE_GROUPS_COUNTED				(3252, Level.INFO, false, "{0} datatake groups found for mission {1}", ""),
	DATATAKE_GROUP_RETRIEVED			(3253, Level.INFO, false, "Datatake group with database ID {0} retrieved", ""),
	DATATAKE_GROUP_CREATED				(3254, Level.INFO, false, "Datatake group {0} created for mission {1} (database ID {2})", ""),
	DATATAKE_GROUP_MODIFIED				(3255, Level.INFO, false, "Datatake group with database ID {0} modified", ""),
	DATATAKE_GROUP_NOT_MODIFIED			(3256, Level.INFO, false, "Datatake group with database ID {0} not modified (no changes)", ""),
	DATATAKE_GROUP_DELETED				(3257, Level.INFO, false, "Datatake group with database ID {0} deleted", ""),
	DATATAKE_ADDED_TO_GROUP				(3258, Level.INFO, false, "Datatake {0} added to datatake group with database ID {1}", ""),
	DATATAKE_ALREADY_IN_GROUP			(3259, Level.INFO, false, "Datatake group with database ID {1} already contains a datatake with datatake ID {0}", ""),
	DATATAKE_REMOVED_FROM_GROUP			(3260, Level.INFO, false, "Datatake with database ID {0} removed from datatake group with database ID {1}", ""),
	DOWNLINK_ID_MISSING					(3261, Level.ERROR, false, "Downlink database ID not set", ""),
	DOWNLINK_DATA_MISSING				(3262, Level.ERROR, false, "Downlink data not set", ""),
	DOWNLINK_NOT_FOUND_BY_ID			(3263, Level.ERROR, false, "Downlink with database ID {0} not found", ""),
	NO_DOWNLINKS_FOUND					(3264, Level.ERROR, false, "No downlinks with given search criteria found for mission {0}", ""),
	DUPLICATE_DOWNLINK					(3265, Level.ERROR, false, "Downlink {0} already exists for spacecraft {1}", ""),
	CONCURRENT_DOWNLINK_UPDATE			(3266, Level.ERROR, false, "The downlink with database ID {0} has been modified since retrieval by the client", ""),
	DOWNLINK_SPACECRAFT_CHANGED			(3267, Level.ERROR, false, "Spacecraft {1} of downlink with database ID {0} must not be changed", ""),
	SEGMENT_SPACECRAFT_MISMATCH			(3268, Level.ERROR, false, "Data segment with database ID {0} does not belong to spacecraft {1} of the downlink", ""),
	SEGMENT_IN_OTHER_DOWNLINK			(3269, Level.ERROR, false, "Data segment with database ID {0} already belongs to downlink {1}", ""),
	SEGMENT_NOT_FOUND_FOR_DOWNLINK		(3270, Level.ERROR, false, "Data segment {3} of datatake {2} for spacecraft {0} and payload {1} not found", ""),
	SEGMENT_NOT_IN_DOWNLINK				(3271, Level.ERROR, false, "Data segment with database ID {0} not found in downlink with database ID {1}", ""),
	DOWNLINKS_RETRIEVED					(3272, Level.INFO, false, "{0} downlinks retrieved for mission {1}", ""),
	DOWNLINKS_COUNTED					(3273, Level.INFO, false, "{0} downlinks found for mission {1}", ""),
	DOWNLINK_RETRIEVED					(3274, Level.INFO, false, "Downlink with database ID {0} retrieved", ""),
	DOWNLINK_CREATED					(3275, Level.INFO, false, "Downlink {0} created for spacecraft {1} (database ID {2})", ""),
	DOWNLINK_MODIFIED					(3276, Level.INFO, false, "Downlink with database ID {0} modified", ""),
	DOWNLINK_NOT_MODIFIED				(3277, Level.INFO, false, "Downlink with database ID {0} not modified (no changes)", ""),
	DOWNLINK_DELETED					(3278, Level.INFO, false, "Downlink with database ID {0} deleted", ""),
	SEGMENT_ADDED_TO_DOWNLINK			(3279, Level.INFO, false, "Data segment {1} of datatake {0} added to downlink with database ID {2}", ""),
	SEGMENT_ALREADY_IN_DOWNLINK			(3280, Level.INFO, false, "Downlink with database ID {2} already contains data segment {1} of datatake {0}", ""),
	SEGMENT_REMOVED_FROM_DOWNLINK		(3281, Level.INFO, false, "Data segment with database ID {0} removed from downlink with database ID {1}", ""),
	GROUND_STATION_ID_MISSING			(3282, Level.ERROR, false, "Ground station database ID not set", ""),
	GROUND_STATION_DATA_MISSING			(3283, Level.ERROR, false, "Ground station data not set", ""),
	GROUND_STATION_NOT_FOUND_BY_ID		(3284, Level.ERROR, false, "Ground station with database ID {0} not found", ""),
	NO_GROUND_STATIONS_FOUND			(3285, Level.ERROR, false, "No ground stations with given search criteria found", ""),
	DUPLICATE_GROUND_STATION			(3286, Level.ERROR, false, "Ground station {0} already exists", ""),
	CONCURRENT_GROUND_STATION_UPDATE	(3287, Level.ERROR, false, "The ground station with database ID {0} has been modified since retrieval by the client", ""),
	GROUND_STATION_IN_USE				(3288, Level.ERROR, false, "Cannot delete ground station {0}, because it is referenced by {1} downlinks and {2} data segments", ""),
	GROUND_STATIONS_RETRIEVED			(3289, Level.INFO, false, "{0} ground stations retrieved", ""),
	GROUND_STATIONS_COUNTED				(3290, Level.INFO, false, "{0} ground stations found", ""),
	GROUND_STATION_RETRIEVED			(3291, Level.INFO, false, "Ground station with database ID {0} retrieved", ""),
	GROUND_STATION_CREATED				(3292, Level.INFO, false, "Ground station {0} created (database ID {1})", ""),
	GROUND_STATION_MODIFIED				(3293, Level.INFO, false, "Ground station with database ID {0} modified", ""),
	GROUND_STATION_NOT_MODIFIED			(3294, Level.INFO, false, "Ground station with database ID {0} not modified (no changes)", ""),
	GROUND_STATION_DELETED				(3295, Level.INFO, false, "Ground station with database ID {0} deleted", ""),
	DATATAKE_CLASS_CHANGED				(3295, Level.INFO, false, "Illegal datatake class change from {1} to {2} for datatake {0}", "")

	;

	private final int code;
	private final String description;
	private final Level level;
	private final String message;
	private final boolean success;

	private DatatakeMgrMessage(int code, Level level, boolean success, String message, String description) {
		this.level = level;
		this.code = code;
		this.success = success;
		this.message = message;
		this.description = description;
	}

	/**
	 * Get the message's code.
	 *
	 * @return The message code.
	 */
	@Override
	public int getCode() {
		return code;
	}

	/**
	 * Get a more detailed description of the message's purpose.
	 *
	 * @return A description of the message.
	 */
	@Override
	public String getDescription() {
		return description;
	}

	/**
	 * Get the message's level.
	 *
	 * @return The message level.
	 */
	@Override
	public Level getLevel() {
		return level;
	}

	/**
	 * Get the message.
	 *
	 * @return The message.
	 */
	@Override
	public String getMessage() {
		return message;
	}
	
	/**
	 * Get the message's success.
	 * 
	 * @return The message's success.
	 */
	public boolean getSuccess() {
		return success;
	}
}
