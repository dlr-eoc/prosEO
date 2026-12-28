package de.dlr.proseo.ui.cli;
/**
 * DatatakeCommandRunner.java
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
import java.util.Map;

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
import de.dlr.proseo.model.rest.model.RestParameter;
import de.dlr.proseo.model.util.OrbitTimeFormatter;
import de.dlr.proseo.ui.backend.LoginManager;
import de.dlr.proseo.ui.backend.ServiceConfiguration;
import de.dlr.proseo.ui.backend.ServiceConnection;
import de.dlr.proseo.ui.cli.parser.ParsedCommand;
import de.dlr.proseo.ui.cli.parser.ParsedOption;
import de.dlr.proseo.ui.cli.parser.ParsedParameter;
import tools.jackson.databind.ObjectMapper;

/**
 * Run commands for managing prosEO datatakes (create, read, update, delete etc.). All methods assume that before invocation a
 * syntax check of the command has been performed, so no extra checks are performed.
 * 
 * @author Ernst Melchinger
 *
 */
@Component
public class DatatakeCommandRunner {

	/* General string constants */
	public static final String CMD_DATATAKE = "datatake";
	private static final String CMD_SHOW = "show";
	private static final String CMD_CREATE = "create";
	private static final String CMD_UPDATE = "update";
	private static final String CMD_DELETE = "delete";
	
	private static final String OPTION_DELETE_ATTRIBUTES = "delete-attributes";
	private static final String OPTION_VERBOSE = "verbose";
	private static final String OPTION_FORMAT = "format";
	private static final String OPTION_FILE = "file";
	
	static final String DATATAKES = "datatakes";

	private static final String MSG_CHECKING_FOR_MISSING_MANDATORY_ATTRIBUTES = "Checking for missing mandatory attributes ...";
	private static final String PROMPT_NAME = "Datatake name (empty field cancels): ";
	private static final String PROMPT_SPACECRAFT = "Datatake spacecraft code (empty field cancels): ";
	private static final String PROMPT_PAYLOAD = "Datatake payload name (empty field cancels): ";
	private static final String PROMPT_START_TIME = "Datatake time interval start (YYYY-MM-DDTHH:MM:SS; emtpy field cancels): ";
	private static final String PROMPT_DURATION = "Datatake observation duration in milliseconds (emtpy field cancels): ";	
	private static final String PROMPT_IS_COMPLETE = "Completeness of downlink segments for datatake (empty field cancels): ";

	static final String URI_PATH_DATATAKES = "/datatakes";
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
	private static ProseoLogger logger = new ProseoLogger(DatatakeCommandRunner.class);

	/**
	 * Retrieve a datatake by name, which is the first parameter of the given command.
	 * Outputs all necessary messages to the log and the user.
	 * 
	 * @param command the command containing the name parameter
	 * @return a datatake or null, if none was found or an error occurred
	 */
	private RestDatatake retrieveDatatakeByIdentifierParameter(ParsedCommand command) {
		if (logger.isTraceEnabled()) logger.trace(">>> retrieveDatatakeByIdentifierParameter({})", (null == command ? "null" : command.getName()));

		/* Get datatake ID from command parameters */
		if (command.getParameters().isEmpty()) {
			// No identifying value given
			System.err.println(ProseoLogger.format(UIMessage.NO_IDENTIFIER_GIVEN));
			return null;
		}
		String datatakeIdentifier = command.getParameters().get(0).getValue();
		
		/* Retrieve the datatake using Datatake Manager service */
		try {
			List<?> resultList = null;
			resultList = serviceConnection.getFromService(serviceConfig.getDatatakeManagerUrl(),
					URI_PATH_DATATAKES + "?mission=" + loginManager.getMission() + "&datatakeId=" + URLEncoder.encode(datatakeIdentifier, Charset.defaultCharset()),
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
						ProseoLogger.format(UIMessage.NOT_AUTHORIZED, loginManager.getUser(), DATATAKES, loginManager.getMission()) :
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
	 * Create a new datatake; if the input is not from a file, the user will be prompted for mandatory attributes
	 * not given on the command line
	 * 
	 * @param createCommand the parsed "datatake create" command
	 */
	private void createDatatake(ParsedCommand createCommand) {
		if (logger.isTraceEnabled()) logger.trace(">>> createDatatake({})", (null == createCommand ? "null" : createCommand.getName()));
		
		/* Check command options */
		File datatakeFile = null;
		String datatakeFileFormat = CLIUtil.FILE_FORMAT_JSON;
		for (ParsedOption option: createCommand.getOptions()) {
			switch(option.getName()) {
			case OPTION_FILE:
				datatakeFile = new File(option.getValue());
				break;
			case OPTION_FORMAT:
				datatakeFileFormat = option.getValue().toUpperCase();
				break;
			}
		}
		
		/* Read datatake file, if any */
		RestDatatake restDatatake = null;
		if (null == datatakeFile) {
			restDatatake = new RestDatatake();
		} else {
			try {
				restDatatake = CLIUtil.parseObjectFile(datatakeFile, datatakeFileFormat, RestDatatake.class);
			} catch (IllegalArgumentException | IOException e) {
				System.err.println(ProseoLogger.format(UIMessage.EXCEPTION, e.getMessage()));
				return;
			}
		}
		
		/* Check command parameters (overriding values from datatake file) */
		for (int i = 0; i < createCommand.getParameters().size(); ++i) {
			ParsedParameter param = createCommand.getParameters().get(i);
			if (0 == i) {
				// First parameter is datatake name
				restDatatake.setDatatakeId(param.getValue());
			} else {
				// Remaining parameters are "attribute=value" parameters
				try {
					CLIUtil.setAttribute(restDatatake, param.getValue());
				} catch (Exception e) {
					System.err.println(ProseoLogger.format(UIMessage.EXCEPTION, e.getMessage()));
					return;
				}
			}
		}
		
		/* Set missing attributes to default values where possible */
		if (null == restDatatake.getMissionCode() || 0 == restDatatake.getMissionCode().length()) {
			restDatatake.setMissionCode(loginManager.getMission());
		}
		initValues(restDatatake);
		initLists(restDatatake);
		/* Prompt user for missing mandatory attributes */
		System.out.println(MSG_CHECKING_FOR_MISSING_MANDATORY_ATTRIBUTES);
		if (null == restDatatake.getDatatakeId() || 0 == restDatatake.getDatatakeId().length()) {
			System.out.print(PROMPT_NAME);
			String response = System.console().readLine();
			if (response.isBlank()) {
				System.out.println(ProseoLogger.format(UIMessage.OPERATION_CANCELLED));
				return;
			}
			restDatatake.setDatatakeId(response);
		}
		// Get datatake id
		if (!StringUtils.hasText(restDatatake.getDatatakeId())) {
			System.out.print(PROMPT_NAME);
			String response = System.console().readLine();
			if (response.isBlank()) {
				System.out.println(ProseoLogger.format(UIMessage.OPERATION_CANCELLED));
				return;
			}
			restDatatake.setDatatakeId(response);
		}
		// Get spacecraft
		if (!StringUtils.hasText(restDatatake.getSpacecraftCode())) {
			System.out.print(PROMPT_SPACECRAFT);
			String response = System.console().readLine();
			if (response.isBlank()) {
				System.out.println(ProseoLogger.format(UIMessage.OPERATION_CANCELLED));
				return;
			}
			restDatatake.setSpacecraftCode(response);
		}
		if (!StringUtils.hasText(restDatatake.getPayloadName())) {
			System.out.print(PROMPT_PAYLOAD);
			String response = System.console().readLine();
			if (response.isBlank()) {
				System.out.println(ProseoLogger.format(UIMessage.OPERATION_CANCELLED));
				return;
			}
			restDatatake.setPayloadName(response);
		}
		while (null == restDatatake.getSensingStartTime()) {
			System.out.print(PROMPT_START_TIME);
			String response = System.console().readLine();
			if (response.isBlank()) {
				System.out.println(ProseoLogger.format(UIMessage.OPERATION_CANCELLED));
				return;
			}
			try {
				restDatatake.setSensingStartTime(OrbitTimeFormatter.format(CLIUtil.parseDateTime(response)));
			} catch (DateTimeException e) {
				System.err.println(ProseoLogger.format(UIMessage.INVALID_TIME, response));
			}
		}

		// Get observation duration
		while (null == restDatatake.getDatatakeDuration() || 0 == restDatatake.getDatatakeDuration()) {
			System.out.print(PROMPT_DURATION);
			String response = System.console().readLine();
			if (response.isBlank()) {
				System.out.println(ProseoLogger.format(UIMessage.OPERATION_CANCELLED));
				return;
			}
			try {
				restDatatake.setDatatakeDuration(Long.parseLong(response));
			} catch (NumberFormatException e) {
				System.err.println(ProseoLogger.format(UIMessage.INVALID_OBSERVATION_DURATION, response));
			}
		}
		// Get is complete
		if (null == restDatatake.getIsComplete()) {
			System.out.print(PROMPT_IS_COMPLETE);
			String response = System.console().readLine();
			if (response.isBlank()) {
				System.out.println(ProseoLogger.format(UIMessage.OPERATION_CANCELLED));
				return;
			}
			restDatatake.setIsComplete(Boolean.valueOf(response));
		}
		/* Create datatake */
		try {
			restDatatake = serviceConnection.postToService(serviceConfig.getDatatakeManagerUrl(), URI_PATH_DATATAKES, 
					restDatatake, RestDatatake.class, loginManager.getUser(), loginManager.getPassword());
		} catch (RestClientResponseException e) {
			if (logger.isTraceEnabled()) logger.trace("Caught HttpClientErrorException " + e.getMessage());
			String message = null;
			switch (e.getStatusCode().value()) {
			case org.apache.http.HttpStatus.SC_BAD_REQUEST:
				message = ProseoLogger.format(UIMessage.DATATAKE_DATA_INVALID,  e.getStatusText());
				break;
			case org.apache.http.HttpStatus.SC_UNAUTHORIZED:
			case org.apache.http.HttpStatus.SC_FORBIDDEN:
				message = (null == e.getStatusText() ?
						ProseoLogger.format(UIMessage.NOT_AUTHORIZED, loginManager.getUser(), DATATAKES, loginManager.getMission()) :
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
		
		/* Report success, giving newly assigned datatake ID */
		String message = logger.log(UIMessage.DATATAKE_CREATED, restDatatake.getDatatakeId(), restDatatake.getId());
		System.out.println(message);
	}
	
	/**
	 * Show the datatake specified in the command parameters or options
	 * 
	 * @param showCommand the parsed "datatake show" command
	 */
	private void showDatatake(ParsedCommand showCommand) {
		if (logger.isTraceEnabled()) logger.trace(">>> showDatatake({})", (null == showCommand ? "null" : showCommand.getName()));
		
		/* Check command options */
		String datatakeOutputFormat = CLIUtil.FILE_FORMAT_YAML;
		boolean isVerbose = false;
		for (ParsedOption option: showCommand.getOptions()) {
			switch(option.getName()) {
			case OPTION_FORMAT:
				datatakeOutputFormat = option.getValue().toUpperCase();
				break;
			case OPTION_VERBOSE:
				isVerbose = true;
				break;
			}
		}
		
		/* Prepare request URI */
		String requestURI = URI_PATH_DATATAKES + "?mission=" + loginManager.getMission();
		
		/* Check whether datatake name is given */
		if (!showCommand.getParameters().isEmpty()) {
			requestURI += "&datatakeId=" + URLEncoder.encode(showCommand.getParameters().get(0).getValue(), Charset.defaultCharset());  // only one parameter expected
		}
		
		
		/* Get the datatake information from the Datatake Manager */
		List<?> resultList = null;
		try {
			resultList = serviceConnection.getFromService(serviceConfig.getDatatakeManagerUrl(),
					requestURI, List.class, loginManager.getUser(), loginManager.getPassword());
		} catch (RestClientResponseException e) {
			if (logger.isTraceEnabled()) logger.trace("Caught HttpClientErrorException " + e.getMessage());
			String message = null;
			switch (e.getStatusCode().value()) {
			case org.apache.http.HttpStatus.SC_NOT_FOUND:
				message = ProseoLogger.format(UIMessage.NO_DATATAKES_FOUND);
				break;
			case org.apache.http.HttpStatus.SC_UNAUTHORIZED:
			case org.apache.http.HttpStatus.SC_FORBIDDEN:
				message = (null == e.getStatusText() ?
						ProseoLogger.format(UIMessage.NOT_AUTHORIZED, loginManager.getUser(), DATATAKES, loginManager.getMission()) :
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
		
		if (isVerbose) {
			/* Display the datatake(s) found */
			try {
				CLIUtil.printObject(System.out, resultList, datatakeOutputFormat);
			} catch (IllegalArgumentException e) {
				System.err.println(e.getMessage());
				return;
			} catch (IOException e) {
				System.err.println(ProseoLogger.format(UIMessage.EXCEPTION, e.getMessage()));
				return;
			} 
		} else {
			// Must be a list of datatakes
			String listFormat = "%-20s %-28s %-16s";
			System.out.println(String.format(listFormat, "Name", "Starttime", "Duration"));
			for (Object resultObject: (new ObjectMapper()).convertValue(resultList, List.class)) {
				if (resultObject instanceof Map) {
					Map<?, ?> resultMap = (Map<?, ?>) resultObject;
					System.out.println(String.format(listFormat,
							resultMap.get("datatakeId"),
							resultMap.get("sensingStartTime"),
							resultMap.get("datatakeDuration")));
				}
			}
		}
	}
	
	/**
	 * Update a datatake from an datatake file or from "attribute=value" pairs (overriding any datatake file entries)
	 * 
	 * @param updateCommand the parsed "datatake update" command
	 */
	private void updateDatatake(ParsedCommand updateCommand) {
		if (logger.isTraceEnabled()) logger.trace(">>> updateDatatake({})", (null == updateCommand ? "null" : updateCommand.getName()));
		
		/* Check command options */
		File datatakeFile = null;
		String datatakeFileFormat = CLIUtil.FILE_FORMAT_JSON;
		boolean isDeleteAttributes = false;
		for (ParsedOption option: updateCommand.getOptions()) {
			switch(option.getName()) {
			case OPTION_FILE:
				datatakeFile = new File(option.getValue());
				break;
			case OPTION_FORMAT:
				datatakeFileFormat = option.getValue().toUpperCase();
				break;
			case OPTION_DELETE_ATTRIBUTES:
				isDeleteAttributes = true;
				break;
			}
		}
		
		/* Read datatake file, if any, and update datatake attributes */
		RestDatatake updatedDatatake = null;
		if (null == datatakeFile) {
			updatedDatatake = new RestDatatake();
		} else {
			try {
				updatedDatatake = CLIUtil.parseObjectFile(datatakeFile, datatakeFileFormat, RestDatatake.class);
				initLists(updatedDatatake);
			} catch (IllegalArgumentException | IOException e) {
				System.err.println(ProseoLogger.format(UIMessage.EXCEPTION, e.getMessage()));
				return;
			}
		}
		
		/* Check command parameters (overriding values from datatake file) */
		for (int i = 0; i < updateCommand.getParameters().size(); ++i) {
			ParsedParameter param = updateCommand.getParameters().get(i);
			if (0 == i) {
				// First parameter is datatake name
				updatedDatatake.setDatatakeId(param.getValue());
			} else {
				// Remaining parameters are "attribute=value" parameters
				try {
					CLIUtil.setAttribute(updatedDatatake, param.getValue());
				} catch (Exception e) {
					System.err.println(ProseoLogger.format(UIMessage.EXCEPTION, e.getMessage()));
					return;
				}
			}
		}
		
		/* Read original datatake from Datatake Manager service */
		RestDatatake restDatatake = null;
		try {
			if (null != updatedDatatake.getId() && 0 != updatedDatatake.getId().longValue()) {
				// Read datatake by database ID
				restDatatake = serviceConnection.getFromService(serviceConfig.getDatatakeManagerUrl(), URI_PATH_DATATAKES + "/" + updatedDatatake.getId(),
						RestDatatake.class, loginManager.getUser(), loginManager.getPassword());
			} else if (null != updatedDatatake.getDatatakeId() && 0 != updatedDatatake.getDatatakeId().length()) {
				// Read datatake by user-defined name
				List<?> resultList = null;
				resultList = serviceConnection.getFromService(serviceConfig.getDatatakeManagerUrl(),
						URI_PATH_DATATAKES + "?mission=" + loginManager.getMission() + "&datatakeId=" + URLEncoder.encode(updatedDatatake.getDatatakeId(), Charset.defaultCharset()),
						List.class, loginManager.getUser(), loginManager.getPassword());
				if (resultList.isEmpty()) {
					throw new HttpClientErrorException(HttpStatus.NOT_FOUND);
				} else {
					ObjectMapper mapper = new ObjectMapper();
					restDatatake =  mapper.convertValue(resultList.get(0), RestDatatake.class);
				}
			} else {
				// No identifying value given
				System.err.println(ProseoLogger.format(UIMessage.NO_IDENTIFIER_GIVEN));
				return;
			}
		} catch (RestClientResponseException e) {
			if (logger.isTraceEnabled()) logger.trace("Caught HttpClientErrorException " + e.getMessage());
			String message = null;
			switch (e.getStatusCode().value()) {
			case org.apache.http.HttpStatus.SC_NOT_FOUND:
				message = ProseoLogger.format(UIMessage.DATATAKE_NOT_FOUND, updatedDatatake.getDatatakeId());
				break;
			case org.apache.http.HttpStatus.SC_UNAUTHORIZED:
			case org.apache.http.HttpStatus.SC_FORBIDDEN:
				message = (null == e.getStatusText() ?
						ProseoLogger.format(UIMessage.NOT_AUTHORIZED, loginManager.getUser(), DATATAKES, loginManager.getMission()) :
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
		
		if (StringUtils.hasText(updatedDatatake.getSpacecraftCode())) { // mandatory
			restDatatake.setSpacecraftCode(updatedDatatake.getSpacecraftCode());
		}
		
		if (StringUtils.hasText(updatedDatatake.getPayloadName())) { // mandatory
			restDatatake.setPayloadName(updatedDatatake.getPayloadName());
		}
		if (StringUtils.hasText(updatedDatatake.getDatatakeId())) { // mandatory
			restDatatake.setDatatakeId(updatedDatatake.getDatatakeId());
		}
		if (StringUtils.hasText(updatedDatatake.getSensingStartTime())) { // mandatory
			restDatatake.setSensingStartTime(updatedDatatake.getSensingStartTime());
		}
		if (updatedDatatake.getDatatakeDuration() != null) { // mandatory
			restDatatake.setDatatakeDuration(updatedDatatake.getDatatakeDuration());
		}
		if (updatedDatatake.getIsComplete() != null) { // mandatory
			restDatatake.setIsComplete(updatedDatatake.getIsComplete());
		}
		if (isDeleteAttributes || updatedDatatake.getOrbitNumber() != null) {
			restDatatake.setOrbitNumber(updatedDatatake.getOrbitNumber());
		}
		if (isDeleteAttributes || StringUtils.hasText(updatedDatatake.getDtGroupIdentifier())) {
			restDatatake.setDtGroupIdentifier(updatedDatatake.getDtGroupIdentifier());
		}
		if (isDeleteAttributes || StringUtils.hasText(updatedDatatake.getInstrumentMode())) {
			restDatatake.setInstrumentMode(updatedDatatake.getInstrumentMode());
		}
		if (isDeleteAttributes || StringUtils.hasText(updatedDatatake.getDeliveryStopTime())) {
			restDatatake.setDeliveryStopTime(updatedDatatake.getDeliveryStopTime());
		}
		if (isDeleteAttributes || StringUtils.hasText(updatedDatatake.getProcessingTime())) {
			restDatatake.setProcessingTime(updatedDatatake.getProcessingTime());
		}
		if (isDeleteAttributes || StringUtils.hasText(updatedDatatake.getInstrumentSwath())) {
			restDatatake.setInstrumentSwath(updatedDatatake.getInstrumentSwath());
		}
		if (isDeleteAttributes || StringUtils.hasText(updatedDatatake.getPolarization())) {
			restDatatake.setPolarization(updatedDatatake.getPolarization());
		}

		
		
		if (isDeleteAttributes || !CollectionUtils.isEmpty(updatedDatatake.getParameters())) {
			restDatatake.setParameters(updatedDatatake.getParameters());
		}
		if (isDeleteAttributes || !CollectionUtils.isEmpty(updatedDatatake.getDataSegments())) {
			restDatatake.setDataSegments(updatedDatatake.getDataSegments());
		}
		
		/* Update datatake using Datatake Manager service */
		try {
			restDatatake = serviceConnection.patchToService(serviceConfig.getDatatakeManagerUrl(), URI_PATH_DATATAKES + "/" + restDatatake.getId(),
					restDatatake, RestDatatake.class, loginManager.getUser(), loginManager.getPassword());
		} catch (RestClientResponseException e) {
			if (logger.isTraceEnabled()) logger.trace("Caught HttpClientErrorException " + e.getMessage());
			String message = null;
			switch (e.getStatusCode().value()) {
			case org.apache.http.HttpStatus.SC_NOT_MODIFIED:
				System.out.println(ProseoLogger.format(UIMessage.NOT_MODIFIED));
				return;
			case org.apache.http.HttpStatus.SC_NOT_FOUND:
				message = ProseoLogger.format(UIMessage.DATATAKE_NOT_FOUND, restDatatake.getDatatakeId());
				break;
			case org.apache.http.HttpStatus.SC_BAD_REQUEST:
				message = ProseoLogger.format(UIMessage.DATATAKE_DATA_INVALID,  e.getStatusText());
				break;
			case org.apache.http.HttpStatus.SC_UNAUTHORIZED:
			case org.apache.http.HttpStatus.SC_FORBIDDEN:
				message = (null == e.getStatusText() ?
						ProseoLogger.format(UIMessage.NOT_AUTHORIZED, loginManager.getUser(), DATATAKES, loginManager.getMission()) :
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
		
		/* Report success, giving new datatake version */
		String message = logger.log(UIMessage.DATATAKE_UPDATED, restDatatake.getDatatakeId(), restDatatake.getVersion());
		System.out.println(message);
	}
	
	/**
	 * Delete the named datatake
	 * 
	 * @param deleteCommand the parsed "datatake delete" command
	 */
	private void deleteDatatake(ParsedCommand deleteCommand) {
		if (logger.isTraceEnabled()) logger.trace(">>> deleteDatatake({})", (null == deleteCommand ? "null" : deleteCommand.getName()));
		
		/* Get datatake ID from command parameters and retrieve the datatake using Datatake Manager service */
		RestDatatake restDatatake = retrieveDatatakeByIdentifierParameter(deleteCommand);
		if (null == restDatatake)
			return;
				
		/* Delete datatake using Datatake Manager service */
		try {
			serviceConnection.deleteFromService(serviceConfig.getDatatakeManagerUrl(), URI_PATH_DATATAKES + "/" + restDatatake.getId(),
						loginManager.getUser(), loginManager.getPassword());
		} catch (RestClientResponseException e) {
			if (logger.isTraceEnabled()) logger.trace("Caught HttpClientErrorException " + e.getMessage());
			String message = null;
			switch (e.getStatusCode().value()) {
			case org.apache.http.HttpStatus.SC_NOT_FOUND:
				message = ProseoLogger.format(UIMessage.DATATAKE_NOT_FOUND, restDatatake.getId().toString());
				break;
			case org.apache.http.HttpStatus.SC_UNAUTHORIZED:
			case org.apache.http.HttpStatus.SC_FORBIDDEN:
				message = (null == e.getStatusText() ?
						ProseoLogger.format(UIMessage.NOT_AUTHORIZED, loginManager.getUser(), DATATAKES, loginManager.getMission()) :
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
		String message = logger.log(UIMessage.DATATAKE_DELETED, restDatatake.getDatatakeId());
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
		if (!CMD_DATATAKE.equals(command.getName())) {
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
		case CMD_CREATE:	createDatatake(subcommand); break;
		case CMD_SHOW:		showDatatake(subcommand); break;
		case CMD_UPDATE:	updateDatatake(subcommand); break;
		case CMD_DELETE:	deleteDatatake(subcommand); break;
		default:
			System.err.println(ProseoLogger.format(UIMessage.COMMAND_NOT_IMPLEMENTED, command.getName() + " " + subcommand.getName()));
			return;
		}
	}
	

	private void initValues(RestDatatake restDatatake) {
		if (restDatatake.getIsComplete() == null) {
			restDatatake.setIsComplete(false);
		}
	}
	
	private void initLists(RestDatatake restDatatake) {
		if (CollectionUtils.isEmpty(restDatatake.getParameters())) {
			restDatatake.setParameters(new ArrayList<RestParameter>());
		}
		if (CollectionUtils.isEmpty(restDatatake.getDataSegments())) {
			restDatatake.setDataSegments(new ArrayList<RestDataSegment>());
		}
	}

	
}
