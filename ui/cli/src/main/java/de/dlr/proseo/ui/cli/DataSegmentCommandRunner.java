package de.dlr.proseo.ui.cli;
/**
 * DataSegmentCommandRunner
 * 
 * (C) 2026 Dr. Bassler & Co. Managementberatung GmbH
 */

import java.io.File;
import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.Charset;
import java.time.DateTimeException;
import java.util.ArrayList;
import java.util.List;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClientResponseException;

import de.dlr.proseo.logging.logger.ProseoLogger;
import de.dlr.proseo.logging.messages.UIMessage;
import de.dlr.proseo.model.rest.model.RestDataSegment;
import de.dlr.proseo.model.rest.model.RestDatatake;
import de.dlr.proseo.model.rest.model.RestGroundStation;
import de.dlr.proseo.model.util.OrbitTimeFormatter;
import de.dlr.proseo.ui.backend.LoginManager;
import de.dlr.proseo.ui.backend.ServiceConfiguration;
import de.dlr.proseo.ui.backend.ServiceConnection;
import de.dlr.proseo.ui.cli.parser.ParsedCommand;
import de.dlr.proseo.ui.cli.parser.ParsedOption;
import de.dlr.proseo.ui.cli.parser.ParsedParameter;
import tools.jackson.databind.ObjectMapper;

/**
 * Run commands for managing prosEO datasegments (create, read, update, delete etc.). All methods assume that before invocation a
 * syntax check of the command has been performed, so no extra checks are performed.
 * 
 * @author Ernst Melchinger
 *
 */
@Component
public class DataSegmentCommandRunner {
	/* General string constants */
	public static final String CMD_DATASEGMENT = "datasegment";
	private static final String CMD_ADD = "add";
	private static final String CMD_UPDATE = "update";
	private static final String CMD_DELETE = "delete";
	
	private static final String OPTION_DELETE_ATTRIBUTES = "delete-attributes";
	private static final String OPTION_FORMAT = "format";
	private static final String OPTION_FILE = "file";
	
	private static final String DATASEGMENTS = "datasegments";

	private static final String MSG_CHECKING_FOR_MISSING_MANDATORY_ATTRIBUTES = "Checking for missing mandatory attributes ...";
	private static final String PROMPT_NUMBER = "Data segment number (empty field cancels): ";
	private static final String PROMPT_SPACECRAFT = "Data segment spacecraft code (empty field cancels): ";
	private static final String PROMPT_PAYLOAD = "Data segment payload name (empty field cancels): ";
	private static final String PROMPT_STARTTIME = "Data segment sensing start time (empty field cancels): ";
	private static final String PROMPT_DURATION = "Data segment duration (empty field cancels): ";

	private static final String URI_PATH_DATASEGMENTS = "/datasegments";
	/** The user manager used by all command runners */
	@Autowired
	private LoginManager loginManager;
	
	/** The configuration object for the prosEO backend services */
	@Autowired
	private ServiceConfiguration serviceConfig;
	
	/** The connector service to the prosEO backend services */
	@Autowired
	private ServiceConnection serviceConnection;
	
	/** A logger for this class */
	private static ProseoLogger logger = new ProseoLogger(DataSegmentCommandRunner.class);

	/**
	 * Retrieve a datasegment by name, which is the first parameter of the given command.
	 * Outputs all necessary messages to the log and the user.
	 * 
	 * @param command the command containing the name parameter
	 * @return a datasegment or null, if none was found or an error occurred
	 */
	private RestDataSegment retrieveDataSegmentByIdentifierParameter(ParsedCommand command) {
		if (logger.isTraceEnabled()) logger.trace(">>> retrieveDataSegmentByIdentifierParameter({})", (null == command ? "null" : command.getName()));

		/* Get datasegment ID from command parameters */
		if (command.getParameters().isEmpty()) {
			// No identifying value given
			System.err.println(ProseoLogger.format(UIMessage.NO_IDENTIFIER_GIVEN));
			return null;
		}
		String datasegmentIdentifier = command.getParameters().get(0).getValue();
		
		/* Retrieve the datasegment using Datatake Manager service */
		try {
			List<?> resultList = null;
			resultList = serviceConnection.getFromService(serviceConfig.getDatatakeManagerUrl(),
					URI_PATH_DATASEGMENTS + "?mission=" + loginManager.getMission() + "&name=" + URLEncoder.encode(datasegmentIdentifier, Charset.defaultCharset()),
					List.class, loginManager.getUser(), loginManager.getPassword());
			if (resultList.isEmpty()) {
				throw new HttpClientErrorException(HttpStatus.NOT_FOUND);
			} else {
				ObjectMapper mapper = new ObjectMapper();
				return mapper.convertValue(resultList.get(0), RestDataSegment.class);
			}
		} catch (RestClientResponseException e) {
			if (logger.isTraceEnabled()) logger.trace("Caught HttpClientErrorException " + e.getMessage());
			String message = null;
			switch (e.getStatusCode().value()) {
			case org.apache.http.HttpStatus.SC_NOT_FOUND:
				message = ProseoLogger.format(UIMessage.DATASEGMENT_NOT_FOUND, datasegmentIdentifier);
				break;
			case org.apache.http.HttpStatus.SC_UNAUTHORIZED:
			case org.apache.http.HttpStatus.SC_FORBIDDEN:
				message = (null == e.getStatusText() ?
						ProseoLogger.format(UIMessage.NOT_AUTHORIZED, loginManager.getUser(), DATASEGMENTS, loginManager.getMission()) :
						e.getStatusText());
				break;
			default:
				message = ProseoLogger.format(UIMessage.EXCEPTION, e.getMessage());
			}
			System.err.println(message);
			return null;
		} catch (RuntimeException e) {
			System.err.println(ProseoLogger.format(UIMessage.EXCEPTION, e.getMessage()));
			return null;
		}
	}
	
	/**
	 * Create a new datasegment; if the input is not from a file, the user will be prompted for mandatory attributes
	 * not given on the command line
	 * 
	 * @param createCommand the parsed "datasegment create" command
	 */
	private void addDataSegment(ParsedCommand createCommand) {
		if (logger.isTraceEnabled()) logger.trace(">>> createDataSegment({})", (null == createCommand ? "null" : createCommand.getName()));
		
		/* Check command options */
		File datasegmentFile = null;
		String datasegmentFileFormat = CLIUtil.FILE_FORMAT_JSON;
		for (ParsedOption option: createCommand.getOptions()) {
			switch(option.getName()) {
			case OPTION_FILE:
				datasegmentFile = new File(option.getValue());
				break;
			case OPTION_FORMAT:
				datasegmentFileFormat = option.getValue().toUpperCase();
				break;
			}
		}
		
		/* Read datasegment file, if any */
		RestDataSegment restDataSegment = null;
		if (null == datasegmentFile) {
			restDataSegment = new RestDataSegment();
		} else {
			try {
				restDataSegment = CLIUtil.parseObjectFile(datasegmentFile, datasegmentFileFormat, RestDataSegment.class);
			} catch (IllegalArgumentException | IOException e) {
				System.err.println(ProseoLogger.format(UIMessage.EXCEPTION, e.getMessage()));
				return;
			}
		}
		
		/* Check command parameters (overriding values from datasegment file) */
		for (int i = 0; i < createCommand.getParameters().size(); ++i) {
			ParsedParameter param = createCommand.getParameters().get(i);
			if (0 == i) {
				// First parameter is datatake name
				restDataSegment.setDatatakeId(param.getValue());
			} else {
				// Remaining parameters are "attribute=value" parameters
				try {
					CLIUtil.setAttribute(restDataSegment, param.getValue());
				} catch (Exception e) {
					System.err.println(ProseoLogger.format(UIMessage.EXCEPTION, e.getMessage()));
					return;
				}
			}
		}
		
		/* Set missing attributes to default values where possible */
		if (null == restDataSegment.getMissionCode() || 0 == restDataSegment.getMissionCode().length()) {
			restDataSegment.setMissionCode(loginManager.getMission());
		}
		initValues(restDataSegment);
		initLists(restDataSegment);
		/* Prompt user for missing mandatory attributes */
		System.out.println(MSG_CHECKING_FOR_MISSING_MANDATORY_ATTRIBUTES);
		// Get datasegment id
		if (restDataSegment.getSegmentNumber() == null /* || 0 == restDataSegment.getSegmentDuration() */ ) {
			System.out.print(PROMPT_NUMBER);
			String response = System.console().readLine();
			if (response.isBlank()) {
				System.out.println(ProseoLogger.format(UIMessage.OPERATION_CANCELLED));
				return;
			}
			try {
				restDataSegment.setSegmentNumber(Long.parseLong(response));
			} catch (NumberFormatException e) {
				System.err.println(ProseoLogger.format(UIMessage.INVALID_OBSERVATION_DURATION, response));
			}
		}
		// Get spacecraft
		if (!StringUtils.hasText(restDataSegment.getSpacecraftCode())) {
			System.out.print(PROMPT_SPACECRAFT);
			String response = System.console().readLine();
			if (response.isBlank()) {
				System.out.println(ProseoLogger.format(UIMessage.OPERATION_CANCELLED));
				return;
			}
			restDataSegment.setSpacecraftCode(response);
		}

		if (!StringUtils.hasText(restDataSegment.getPayloadName())) {
			System.out.print(PROMPT_PAYLOAD);
			String response = System.console().readLine();
			if (response.isBlank()) {
				System.out.println(ProseoLogger.format(UIMessage.OPERATION_CANCELLED));
				return;
			}
			restDataSegment.setPayloadName(response);
		}
		while (null == restDataSegment.getSensingStartTime()) {
			System.out.print(PROMPT_STARTTIME);
			String response = System.console().readLine();
			if (response.isBlank()) {
				System.out.println(ProseoLogger.format(UIMessage.OPERATION_CANCELLED));
				return;
			}
			try {
				restDataSegment.setSensingStartTime(OrbitTimeFormatter.format(CLIUtil.parseDateTime(response)));
			} catch (DateTimeException e) {
				System.err.println(ProseoLogger.format(UIMessage.INVALID_TIME, response));
			}
		}

		// Get observation duration
		while (null == restDataSegment.getSegmentDuration() || 0 == restDataSegment.getSegmentDuration()) {
			System.out.print(PROMPT_DURATION);
			String response = System.console().readLine();
			if (response.isBlank()) {
				System.out.println(ProseoLogger.format(UIMessage.OPERATION_CANCELLED));
				return;
			}
			try {
				restDataSegment.setSegmentDuration(Long.parseLong(response));
			} catch (NumberFormatException e) {
				System.err.println(ProseoLogger.format(UIMessage.INVALID_OBSERVATION_DURATION, response));
			}
		}
		RestDatatake restDatatake;
		try {
			restDatatake = serviceConnection.postToService(serviceConfig.getDatatakeManagerUrl(), URI_PATH_DATASEGMENTS, 
					restDataSegment, RestDatatake.class, loginManager.getUser(), loginManager.getPassword());
		} catch (RestClientResponseException e) {
			if (logger.isTraceEnabled()) logger.trace("Caught HttpClientErrorException " + e.getMessage());
			String message = null;
			switch (e.getStatusCode().value()) {
			case org.apache.http.HttpStatus.SC_BAD_REQUEST:
				message = ProseoLogger.format(UIMessage.DATASEGMENT_DATA_INVALID,  e.getStatusText());
				break;
			case org.apache.http.HttpStatus.SC_UNAUTHORIZED:
			case org.apache.http.HttpStatus.SC_FORBIDDEN:
				message = (null == e.getStatusText() ?
						ProseoLogger.format(UIMessage.NOT_AUTHORIZED, loginManager.getUser(), DATASEGMENTS, loginManager.getMission()) :
						e.getStatusText());
				break;
			default:
				message = ProseoLogger.format(UIMessage.EXCEPTION, e.getMessage());
			}
			System.err.println(message);
			return;
		} catch (RuntimeException e) {
			System.err.println(ProseoLogger.format(UIMessage.EXCEPTION, e.getMessage()));
			return;
		}
		
		/* Report success, giving newly assigned datasegment ID */
		String message = logger.log(UIMessage.DATASEGMENT_ADDED, restDataSegment.getDatatakeId(), restDataSegment.getSegmentNumber());
		System.out.println(message);
	}
	/**
	 * Retrieve a datatake by name, which is the first parameter of the given command.
	 * Outputs all necessary messages to the log and the user.
	 * 
	 * @param command the command containing the name parameter
	 * @return a datatake or null, if none was found or an error occurred
	 */
	private RestDatatake retrieveDatatakeByIdentifier(String identifier) {
		if (logger.isTraceEnabled()) logger.trace(">>> retrieveDatatakeByIdentifier({})", (null == identifier ? "null" : identifier));

		/* Get datatake ID from command parameters */
		if (!StringUtils.hasText(identifier)) {
			// No identifying value given
			System.err.println(ProseoLogger.format(UIMessage.NO_IDENTIFIER_GIVEN));
			return null;
		}
		String datatakeIdentifier = identifier;
		
		/* Retrieve the datatake using Datatake Manager service */
		try {
			List<?> resultList = null;
			resultList = serviceConnection.getFromService(serviceConfig.getDatatakeManagerUrl(),
					DatatakeCommandRunner.URI_PATH_DATATAKES + "?mission=" + loginManager.getMission() + "&datatakeId=" + URLEncoder.encode(datatakeIdentifier, Charset.defaultCharset()),
					List.class, loginManager.getUser(), loginManager.getPassword());
			if (resultList.isEmpty()) {
				throw new HttpClientErrorException(HttpStatus.NOT_FOUND);
			} else {
				ObjectMapper mapper = new ObjectMapper();
				return mapper.convertValue(resultList.get(0), RestDatatake.class);
			}
		} catch (RestClientResponseException e) {
			if (logger.isTraceEnabled()) logger.trace("Caught HttpClientErrorException " + e.getMessage());
			String message = null;
			switch (e.getStatusCode().value()) {
			case org.apache.http.HttpStatus.SC_NOT_FOUND:
				message = ProseoLogger.format(UIMessage.DATATAKE_NOT_FOUND, datatakeIdentifier);
				break;
			case org.apache.http.HttpStatus.SC_UNAUTHORIZED:
			case org.apache.http.HttpStatus.SC_FORBIDDEN:
				message = (null == e.getStatusText() ?
						ProseoLogger.format(UIMessage.NOT_AUTHORIZED, loginManager.getUser(), DatatakeCommandRunner.DATATAKES, loginManager.getMission()) :
						e.getStatusText());
				break;
			default:
				message = ProseoLogger.format(UIMessage.EXCEPTION, e.getMessage());
			}
			System.err.println(message);
			return null;
		} catch (RuntimeException e) {
			System.err.println(ProseoLogger.format(UIMessage.EXCEPTION, e.getMessage()));
			return null;
		}
	}

	
	/**
	 * Update a datasegment from an datasegment file or from "attribute=value" pairs (overriding any datasegment file entries)
	 * 
	 * @param updateCommand the parsed "datasegment update" command
	 */
	private void updateDataSegment(ParsedCommand updateCommand) {
		if (logger.isTraceEnabled()) logger.trace(">>> updateDataSegment({})", (null == updateCommand ? "null" : updateCommand.getName()));
		
		/* Check command options */
		File datasegmentFile = null;
		String datasegmentFileFormat = CLIUtil.FILE_FORMAT_JSON;
		boolean isDeleteAttributes = false;
		for (ParsedOption option: updateCommand.getOptions()) {
			switch(option.getName()) {
			case OPTION_FILE:
				datasegmentFile = new File(option.getValue());
				break;
			case OPTION_FORMAT:
				datasegmentFileFormat = option.getValue().toUpperCase();
				break;
			case OPTION_DELETE_ATTRIBUTES:
				isDeleteAttributes = true;
				break;
			}
		}
		
		/* Read datasegment file, if any, and update datasegment attributes */
		RestDataSegment updatedDataSegment = null;
		if (null == datasegmentFile) {
			updatedDataSegment = new RestDataSegment();
			updatedDataSegment.setSegmentNumber(-1L);
		} else {
			try {
				updatedDataSegment = CLIUtil.parseObjectFile(datasegmentFile, datasegmentFileFormat, RestDataSegment.class);
				initLists(updatedDataSegment);
			} catch (IllegalArgumentException | IOException e) {
				System.err.println(ProseoLogger.format(UIMessage.EXCEPTION, e.getMessage()));
				return;
			}
		}
		String dtIdentifier = "";
		Long segmentNumber = -1L;
		/* Check command parameters (overriding values from datasegment file) */
		for (int i = 0; i < updateCommand.getParameters().size(); ++i) {
			ParsedParameter param = updateCommand.getParameters().get(i);
			if (0 == i) {
				// First parameter is datatake identifier
				if (param.getValue().split("=").length == 1) {
					dtIdentifier = param.getValue();
					updatedDataSegment.setDatatakeId(dtIdentifier);
				}
			} else if (i == 1) {
				try {
					segmentNumber = Long.parseLong(param.getValue());
					if (updatedDataSegment.getSegmentNumber() < 0) {
						updatedDataSegment.setSegmentNumber(segmentNumber);
					} else {
						if (updatedDataSegment.getSegmentNumber() != segmentNumber) {
							System.err.println(ProseoLogger.format(UIMessage.DATASEGMENT_NUMBER_NOT_EQUAL, segmentNumber, updatedDataSegment.getSegmentNumber()));
						}
					}
				} catch (NumberFormatException e) {
					try {
						CLIUtil.setAttribute(updatedDataSegment, param.getValue());
					} catch (Exception ee) {
						System.err.println(ProseoLogger.format(UIMessage.EXCEPTION, ee.getMessage()));
						return;
					}
				}				
			} else {
				// Remaining parameters are "attribute=value" parameters
				try {
					CLIUtil.setAttribute(updatedDataSegment, param.getValue());
				} catch (Exception e) {
					System.err.println(ProseoLogger.format(UIMessage.EXCEPTION, e.getMessage()));
					return;
				}
			}
		}
		if (segmentNumber < 0) {
			segmentNumber = updatedDataSegment.getSegmentNumber();
		}
		if (!StringUtils.hasText(dtIdentifier)) {
			dtIdentifier = updatedDataSegment.getDatatakeId();
		}
		if (segmentNumber < 0 || !StringUtils.hasText(dtIdentifier)) {
			// No identifying value given
			System.err.println(ProseoLogger.format(UIMessage.NO_DATATAKE_IDENTIFIER_GIVEN));
			return;
		}
		/* Read original datasegment from Datatake Manager service */
		RestDataSegment restDataSegment = null;
		RestDatatake restDatatake = retrieveDatatakeByIdentifier(dtIdentifier);
		if (restDatatake == null) {
			// already logged
			return;
		}
		// find datasegment
		
		for (RestDataSegment rSegment : restDatatake.getDataSegments()) {
			if (rSegment.getSegmentNumber() == updatedDataSegment.getSegmentNumber()) {
				restDataSegment = rSegment;
			}
		}
		if (restDataSegment == null) {
			// not found
			System.err.println(ProseoLogger.format(UIMessage.DATASEGMENT_NOT_FOUND, updatedDataSegment.getSegmentNumber()));
			return;
		}
		
		if (StringUtils.hasText(updatedDataSegment.getSpacecraftCode())) { // mandatory
			restDataSegment.setSpacecraftCode(updatedDataSegment.getSpacecraftCode());
		}
		
		if (StringUtils.hasText(updatedDataSegment.getPayloadName())) { // mandatory
			restDataSegment.setPayloadName(updatedDataSegment.getPayloadName());
		}	
		// don't replace datatake id
//		if (StringUtils.hasText(updatedDataSegment.getDatatakeId())) { // mandatory
//			restDataSegment.setDatatakeId(updatedDataSegment.getDatatakeId());
//		}
		if (updatedDataSegment.getSegmentNumber() != null) { // mandatory
			restDataSegment.setSegmentNumber(updatedDataSegment.getSegmentNumber());
		}
		if (StringUtils.hasText(updatedDataSegment.getSensingStartTime())) { // mandatory
			restDataSegment.setSensingStartTime(updatedDataSegment.getSensingStartTime());
		}
		if (updatedDataSegment.getSegmentDuration() != null && updatedDataSegment.getSegmentDuration() > 0) { // mandatory
			restDataSegment.setSegmentDuration(updatedDataSegment.getSegmentDuration());
		}
		if (isDeleteAttributes || !CollectionUtils.isEmpty(updatedDataSegment.getGroundStations())) {
			restDataSegment.setGroundStations(updatedDataSegment.getGroundStations());
		}
		if (isDeleteAttributes || StringUtils.hasText(updatedDataSegment.getDownlinkId())) {
			restDataSegment.setDownlinkId(updatedDataSegment.getDownlinkId());
		}		
		if (isDeleteAttributes || StringUtils.hasText(updatedDataSegment.getDownlinkStop())) {
			restDataSegment.setDownlinkStop(updatedDataSegment.getDownlinkStop());
		}		
		if (isDeleteAttributes || StringUtils.hasText(updatedDataSegment.getChannel())) {
			restDataSegment.setChannel(updatedDataSegment.getChannel());
		}		
		
		/* Update datasegment using Datatake Manager service */
		try {
			restDataSegment = serviceConnection.patchToService(serviceConfig.getDatatakeManagerUrl(), URI_PATH_DATASEGMENTS + "/" + restDataSegment.getId(),
					restDataSegment, RestDataSegment.class, loginManager.getUser(), loginManager.getPassword());
		} catch (RestClientResponseException e) {
			if (logger.isTraceEnabled()) logger.trace("Caught HttpClientErrorException " + e.getMessage());
			String message = null;
			switch (e.getStatusCode().value()) {
			case org.apache.http.HttpStatus.SC_NOT_MODIFIED:
				System.out.println(ProseoLogger.format(UIMessage.NOT_MODIFIED));
				return;
			case org.apache.http.HttpStatus.SC_NOT_FOUND:
				message = ProseoLogger.format(UIMessage.DATASEGMENT_NOT_FOUND, restDataSegment.getId());
				break;
			case org.apache.http.HttpStatus.SC_BAD_REQUEST:
				message = ProseoLogger.format(UIMessage.DATASEGMENT_DATA_INVALID,  e.getStatusText());
				break;
			case org.apache.http.HttpStatus.SC_UNAUTHORIZED:
			case org.apache.http.HttpStatus.SC_FORBIDDEN:
				message = (null == e.getStatusText() ?
						ProseoLogger.format(UIMessage.NOT_AUTHORIZED, loginManager.getUser(), DATASEGMENTS, loginManager.getMission()) :
						e.getStatusText());
				break;
			default:
				message = ProseoLogger.format(UIMessage.EXCEPTION, e.getMessage());
			}
			System.err.println(message);
			return;
		} catch (RuntimeException e) {
			System.err.println(ProseoLogger.format(UIMessage.EXCEPTION, e.getMessage()));
			return;
		}
		
		/* Report success, giving new datasegment version */
		String message = logger.log(UIMessage.DATASEGMENT_UPDATED, restDataSegment.getId(), restDataSegment.getVersion());
		System.out.println(message);
	}
	
	/**
	 * Delete the named datasegment
	 * 
	 * @param deleteCommand the parsed "datasegment delete" command
	 */
	private void deleteDataSegment(ParsedCommand deleteCommand) {
		if (logger.isTraceEnabled()) logger.trace(">>> deleteDataSegment({})", (null == deleteCommand ? "null" : deleteCommand.getName()));
		
		/* Get datasegment ID from command parameters and retrieve the datasegment using Datatake Manager service */
//		RestDataSegment restDataSegment = retrieveDataSegmentByIdentifierParameter(deleteCommand);
//		if (null == restDataSegment)
//			return;

		/* Get datasegment ID from command parameters */
		if (deleteCommand.getParameters().isEmpty()) {
			// No identifying value given
			System.err.println(ProseoLogger.format(UIMessage.NO_IDENTIFIER_GIVEN));
			return;
		}
		String datasegmentId = deleteCommand.getParameters().get(0).getValue();
		
		/* Delete datasegment using Datatake Manager service */
		try {
			serviceConnection.deleteFromService(serviceConfig.getDatatakeManagerUrl(), URI_PATH_DATASEGMENTS + "/" + datasegmentId,
						loginManager.getUser(), loginManager.getPassword());
		} catch (RestClientResponseException e) {
			if (logger.isTraceEnabled()) logger.trace("Caught HttpClientErrorException " + e.getMessage());
			String message = null;
			switch (e.getStatusCode().value()) {
			case org.apache.http.HttpStatus.SC_NOT_FOUND:
				message = ProseoLogger.format(UIMessage.DATASEGMENT_NOT_FOUND, datasegmentId);
				break;
			case org.apache.http.HttpStatus.SC_UNAUTHORIZED:
			case org.apache.http.HttpStatus.SC_FORBIDDEN:
				message = (null == e.getStatusText() ?
						ProseoLogger.format(UIMessage.NOT_AUTHORIZED, loginManager.getUser(), DATASEGMENTS, loginManager.getMission()) :
						e.getStatusText());
				break;
			default:
				message = ProseoLogger.format(UIMessage.EXCEPTION, e.getMessage());
			}
			System.err.println(message);
			return;
		} catch (RuntimeException e) {
			System.err.println(ProseoLogger.format(UIMessage.EXCEPTION, e.getMessage()));
			return;
		}
		
		/* Report success */
		String message = logger.log(UIMessage.DATASEGMENT_DELETED, datasegmentId);
		System.out.println(message);
	}


	/**
	 * Run the given command
	 * 
	 * @param command the command to execute
	 */
	void executeCommand(ParsedCommand command) {
		if (logger.isTraceEnabled()) logger.trace(">>> executeCommand({})", (null == command ? "null" : command.getName()));
		
		/* Check that user is logged in */
		if (null == loginManager.getUser()) {
			System.err.println(ProseoLogger.format(UIMessage.USER_NOT_LOGGED_IN, command.getName()));
			return;
		}
		if (null == loginManager.getMission()) {
			System.err.println(ProseoLogger.format(UIMessage.USER_NOT_LOGGED_IN_TO_MISSION, command.getName()));
			return;
		}
		
		/* Check argument */
		if (!CMD_DATASEGMENT.equals(command.getName())) {
			System.err.println(ProseoLogger.format(UIMessage.INVALID_COMMAND_NAME, command.getName()));
			return;
		}
		
		/* Make sure a subcommand is given */
		if (null == command.getSubcommand() || null == command.getSubcommand().getName()) {
			System.err.println(ProseoLogger.format(UIMessage.SUBCOMMAND_MISSING, command.getName()));
			return;
		}
		
		/* Check for subcommand help request */
		ParsedCommand subcommand = command.getSubcommand();
		if (subcommand.isHelpRequested()) {
			subcommand.getSyntaxCommand().printHelp(System.out);
			return;
		}
		
		/* Execute the subcommand */
		switch(subcommand.getName()) {
		case CMD_ADD:		addDataSegment(subcommand); break;
		case CMD_UPDATE:	updateDataSegment(subcommand); break;
		case CMD_DELETE:	deleteDataSegment(subcommand); break;
		default:
			System.err.println(ProseoLogger.format(UIMessage.COMMAND_NOT_IMPLEMENTED, command.getName() + " " + subcommand.getName()));
			return;
		}
	}
	

	private void initValues(RestDataSegment restDataSegment) {
	}
	
	private void initLists(RestDataSegment restDataSegment) {
		if (CollectionUtils.isEmpty(restDataSegment.getGroundStations())) {
			restDataSegment.setGroundStations(new ArrayList<RestGroundStation>());
		}
	}

}
