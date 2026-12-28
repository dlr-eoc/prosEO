package de.dlr.proseo.ui.cli;
/**
 * GroundStationCommandRunner.java
 * 
 * (C) 2026 Dr. Bassler & Co. Managementberatung GmbH
 */

import java.io.File;
import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.Charset;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClientResponseException;

import de.dlr.proseo.logging.logger.ProseoLogger;
import de.dlr.proseo.logging.messages.UIMessage;
import de.dlr.proseo.model.rest.model.RestGroundStation;
import de.dlr.proseo.ui.backend.LoginManager;
import de.dlr.proseo.ui.backend.ServiceConfiguration;
import de.dlr.proseo.ui.backend.ServiceConnection;
import de.dlr.proseo.ui.cli.GroundStationCommandRunner;
import de.dlr.proseo.ui.cli.parser.ParsedCommand;
import de.dlr.proseo.ui.cli.parser.ParsedOption;
import de.dlr.proseo.ui.cli.parser.ParsedParameter;
import tools.jackson.databind.ObjectMapper;

/**
 * Run commands for managing prosEO ground stations (create, read, update, delete etc.). All methods assume that before invocation a
 * syntax check of the command has been performed, so no extra checks are performed.
 * 
 * @author Ernst Melchinger
 *
 */
@Component
public class GroundStationCommandRunner {

	/* General string constants */
	public static final String CMD_GROUNDSTATION = "groundstation";
	private static final String CMD_SHOW = "show";
	private static final String CMD_CREATE = "create";
	private static final String CMD_UPDATE = "update";
	private static final String CMD_DELETE = "delete";
	
	private static final String OPTION_DELETE_ATTRIBUTES = "delete-attributes";
	private static final String OPTION_VERBOSE = "verbose";
	private static final String OPTION_FORMAT = "format";
	private static final String OPTION_FILE = "file";
	
	private static final String GROUNDSTATIONS = "ground stations";

	private static final String MSG_CHECKING_FOR_MISSING_MANDATORY_ATTRIBUTES = "Checking for missing mandatory attributes ...";
	private static final String PROMPT_NAME = "Ground station name (empty field cancels): ";
	private static final String PROMPT_STATION_ID = "Ground station id (empty field cancels): ";
	private static final String PROMPT_IS_RECEIVED = "Indicates reception of ground station data by prosEO (empty field cancels): ";

	private static final String URI_PATH_GROUNDSTATIONS = "/groundstations";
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
	private static ProseoLogger logger = new ProseoLogger(GroundStationCommandRunner.class);

	/**
	 * Retrieve a ground station by name, which is the first parameter of the given command.
	 * Outputs all necessary messages to the log and the user.
	 * 
	 * @param command the command containing the name parameter
	 * @return a ground station or null, if none was found or an error occurred
	 */
	private RestGroundStation retrieveGroundStationByIdentifierParameter(ParsedCommand command) {
		if (logger.isTraceEnabled()) logger.trace(">>> retrieveGroundStationByIdentifierParameter({})", (null == command ? "null" : command.getName()));

		/* Get ground station ID from command parameters */
		if (command.getParameters().isEmpty()) {
			// No identifying value given
			System.err.println(ProseoLogger.format(UIMessage.NO_IDENTIFIER_GIVEN));
			return null;
		}
		String groundStationIdentifier = command.getParameters().get(0).getValue();
		
		/* Retrieve the ground station using Datatake Manager service */
		try {
			List<?> resultList = null;
			resultList = serviceConnection.getFromService(serviceConfig.getDatatakeManagerUrl(),
					URI_PATH_GROUNDSTATIONS + "?mission=" + loginManager.getMission() + "&stationId=" + URLEncoder.encode(groundStationIdentifier, Charset.defaultCharset()),
					List.class, loginManager.getUser(), loginManager.getPassword());
			if (resultList.isEmpty()) {
				throw new HttpClientErrorException(HttpStatus.NOT_FOUND);
			} else {
				ObjectMapper mapper = new ObjectMapper();
				return mapper.convertValue(resultList.get(0), RestGroundStation.class);
			}
		} catch (RestClientResponseException e) {
			if (logger.isTraceEnabled()) logger.trace("Caught HttpClientErrorException " + e.getMessage());
			String message = null;
			switch (e.getStatusCode().value()) {
			case org.apache.http.HttpStatus.SC_NOT_FOUND:
				message = ProseoLogger.format(UIMessage.GROUNDSTATION_NOT_FOUND, groundStationIdentifier);
				break;
			case org.apache.http.HttpStatus.SC_UNAUTHORIZED:
			case org.apache.http.HttpStatus.SC_FORBIDDEN:
				message = (null == e.getStatusText() ?
						ProseoLogger.format(UIMessage.NOT_AUTHORIZED, loginManager.getUser(), GROUNDSTATIONS, loginManager.getMission()) :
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
	 * Create a new ground station; if the input is not from a file, the user will be prompted for mandatory attributes
	 * not given on the command line
	 * 
	 * @param createCommand the parsed "groundstation create" command
	 */
	private void createGroundStation(ParsedCommand createCommand) {
		if (logger.isTraceEnabled()) logger.trace(">>> createGroundStation({})", (null == createCommand ? "null" : createCommand.getName()));
		
		/* Check command options */
		File groundStationFile = null;
		String groundStationFileFormat = CLIUtil.FILE_FORMAT_JSON;
		for (ParsedOption option: createCommand.getOptions()) {
			switch(option.getName()) {
			case OPTION_FILE:
				groundStationFile = new File(option.getValue());
				break;
			case OPTION_FORMAT:
				groundStationFileFormat = option.getValue().toUpperCase();
				break;
			}
		}
		
		/* Read ground station file, if any */
		RestGroundStation restGroundStation = null;
		if (null == groundStationFile) {
			restGroundStation = new RestGroundStation();
		} else {
			try {
				restGroundStation = CLIUtil.parseObjectFile(groundStationFile, groundStationFileFormat, RestGroundStation.class);
			} catch (IllegalArgumentException | IOException e) {
				System.err.println(ProseoLogger.format(UIMessage.EXCEPTION, e.getMessage()));
				return;
			}
		}
		
		/* Check command parameters (overriding values from ground station file) */
		for (int i = 0; i < createCommand.getParameters().size(); ++i) {
			ParsedParameter param = createCommand.getParameters().get(i);
			if (0 == i) {
				// First parameter is ground station name
				restGroundStation.setStationId(param.getValue());
			} else {
				// Remaining parameters are "attribute=value" parameters
				try {
					CLIUtil.setAttribute(restGroundStation, param.getValue());
				} catch (Exception e) {
					System.err.println(ProseoLogger.format(UIMessage.EXCEPTION, e.getMessage()));
					return;
				}
			}
		}
		
		initValues(restGroundStation);
		initLists(restGroundStation);
		/* Prompt user for missing mandatory attributes */
		System.out.println(MSG_CHECKING_FOR_MISSING_MANDATORY_ATTRIBUTES);
		// Get ground station id
		if (!StringUtils.hasText(restGroundStation.getStationId())) {
			System.out.print(PROMPT_STATION_ID);
			String response = System.console().readLine();
			if (response.isBlank()) {
				System.out.println(ProseoLogger.format(UIMessage.OPERATION_CANCELLED));
				return;
			}
			restGroundStation.setStationId(response);
		}
		// Get name
		if (!StringUtils.hasText(restGroundStation.getStationName())) {
			System.out.print(PROMPT_NAME);
			String response = System.console().readLine();
			if (response.isBlank()) {
				System.out.println(ProseoLogger.format(UIMessage.OPERATION_CANCELLED));
				return;
			}
			restGroundStation.setStationName(response);
		}
		/* Create ground station */
		try {
			restGroundStation = serviceConnection.postToService(serviceConfig.getDatatakeManagerUrl(), URI_PATH_GROUNDSTATIONS, 
					restGroundStation, RestGroundStation.class, loginManager.getUser(), loginManager.getPassword());
		} catch (RestClientResponseException e) {
			if (logger.isTraceEnabled()) logger.trace("Caught HttpClientErrorException " + e.getMessage());
			String message = null;
			switch (e.getStatusCode().value()) {
			case org.apache.http.HttpStatus.SC_BAD_REQUEST:
				message = ProseoLogger.format(UIMessage.GROUNDSTATION_DATA_INVALID,  e.getStatusText());
				break;
			case org.apache.http.HttpStatus.SC_UNAUTHORIZED:
			case org.apache.http.HttpStatus.SC_FORBIDDEN:
				message = (null == e.getStatusText() ?
						ProseoLogger.format(UIMessage.NOT_AUTHORIZED, loginManager.getUser(), GROUNDSTATIONS, loginManager.getMission()) :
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
		
		/* Report success, giving newly assigned ground station ID */
		String message = logger.log(UIMessage.GROUNDSTATION_CREATED, restGroundStation.getStationId(), restGroundStation.getId());
		System.out.println(message);
	}
	
	/**
	 * Show the ground station specified in the command parameters or options
	 * 
	 * @param showCommand the parsed "groundstation show" command
	 */
	private void showGroundStation(ParsedCommand showCommand) {
		if (logger.isTraceEnabled()) logger.trace(">>> showGroundStation({})", (null == showCommand ? "null" : showCommand.getName()));
		
		/* Check command options */
		String groundStationOutputFormat = CLIUtil.FILE_FORMAT_YAML;
		boolean isVerbose = false;
		for (ParsedOption option: showCommand.getOptions()) {
			switch(option.getName()) {
			case OPTION_FORMAT:
				groundStationOutputFormat = option.getValue().toUpperCase();
				break;
			case OPTION_VERBOSE:
				isVerbose = true;
				break;
			}
		}
		
		/* Prepare request URI */
		String requestURI = URI_PATH_GROUNDSTATIONS + "?mission=" + loginManager.getMission();
		
		/* Check whether ground station name is given */
		if (!showCommand.getParameters().isEmpty()) {
			requestURI += "&stationId=" + URLEncoder.encode(showCommand.getParameters().get(0).getValue(), Charset.defaultCharset());  // only one parameter expected
		}
		
		
		/* Get the ground station information from the Datatake Manager */
		List<?> resultList = null;
		try {
			resultList = serviceConnection.getFromService(serviceConfig.getDatatakeManagerUrl(),
					requestURI, List.class, loginManager.getUser(), loginManager.getPassword());
		} catch (RestClientResponseException e) {
			if (logger.isTraceEnabled()) logger.trace("Caught HttpClientErrorException " + e.getMessage());
			String message = null;
			switch (e.getStatusCode().value()) {
			case org.apache.http.HttpStatus.SC_NOT_FOUND:
				message = ProseoLogger.format(UIMessage.NO_GROUNDSTATIONS_FOUND);
				break;
			case org.apache.http.HttpStatus.SC_UNAUTHORIZED:
			case org.apache.http.HttpStatus.SC_FORBIDDEN:
				message = (null == e.getStatusText() ?
						ProseoLogger.format(UIMessage.NOT_AUTHORIZED, loginManager.getUser(), GROUNDSTATIONS, loginManager.getMission()) :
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
			/* Display the ground station(s) found */
			try {
				CLIUtil.printObject(System.out, resultList, groundStationOutputFormat);
			} catch (IllegalArgumentException e) {
				System.err.println(e.getMessage());
				return;
			} catch (IOException e) {
				System.err.println(ProseoLogger.format(UIMessage.EXCEPTION, e.getMessage()));
				return;
			} 
		} else {
			// Must be a list of ground stations
			String listFormat = "%-20s %-40s";
			System.out.println(String.format(listFormat, "Station ID", "Name"));
			for (Object resultObject: (new ObjectMapper()).convertValue(resultList, List.class)) {
				if (resultObject instanceof Map) {
					Map<?, ?> resultMap = (Map<?, ?>) resultObject;
					System.out.println(String.format(listFormat,
							resultMap.get("stationId"),
							resultMap.get("stationName")));
				}
			}
		}
	}
	
	/**
	 * Update a ground station from an ground station file or from "attribute=value" pairs (overriding any ground station file entries)
	 * 
	 * @param updateCommand the parsed "groundstation update" command
	 */
	private void updateGroundStation(ParsedCommand updateCommand) {
		if (logger.isTraceEnabled()) logger.trace(">>> updateGroundStation({})", (null == updateCommand ? "null" : updateCommand.getName()));
		
		/* Check command options */
		File groundStationFile = null;
		String groundStationFileFormat = CLIUtil.FILE_FORMAT_JSON;
		boolean isDeleteAttributes = false;		for (ParsedOption option: updateCommand.getOptions()) {
			switch(option.getName()) {
			case OPTION_FILE:
				groundStationFile = new File(option.getValue());
				break;
			case OPTION_FORMAT:
				groundStationFileFormat = option.getValue().toUpperCase();
				break;
			case OPTION_DELETE_ATTRIBUTES:
				isDeleteAttributes = true;
				break;
			}
		}
		
		/* Read ground station file, if any, and update ground station attributes */
		RestGroundStation updatedGroundStation = null;
		if (null == groundStationFile) {
			updatedGroundStation = new RestGroundStation();
		} else {
			try {
				updatedGroundStation = CLIUtil.parseObjectFile(groundStationFile, groundStationFileFormat, RestGroundStation.class);
				initLists(updatedGroundStation);
			} catch (IllegalArgumentException | IOException e) {
				System.err.println(ProseoLogger.format(UIMessage.EXCEPTION, e.getMessage()));
				return;
			}
		}
		
		/* Check command parameters (overriding values from ground station file) */
		for (int i = 0; i < updateCommand.getParameters().size(); ++i) {
			ParsedParameter param = updateCommand.getParameters().get(i);
			if (0 == i) {
				// First parameter is ground station name
				updatedGroundStation.setStationId(param.getValue());
			} else {
				// Remaining parameters are "attribute=value" parameters
				try {
					CLIUtil.setAttribute(updatedGroundStation, param.getValue());
				} catch (Exception e) {
					System.err.println(ProseoLogger.format(UIMessage.EXCEPTION, e.getMessage()));
					return;
				}
			}
		}
		
		/* Read original ground station from Datatake Manager service */
		RestGroundStation restGroundStation = null;
		try {
			if (null != updatedGroundStation.getId() && 0 != updatedGroundStation.getId().longValue()) {
				// Read ground station by database ID
				restGroundStation = serviceConnection.getFromService(serviceConfig.getDatatakeManagerUrl(), URI_PATH_GROUNDSTATIONS + "/" + updatedGroundStation.getId(),
						RestGroundStation.class, loginManager.getUser(), loginManager.getPassword());
			} else if (null != updatedGroundStation.getStationId() && 0 != updatedGroundStation.getStationId().length()) {
				// Read ground station by user-defined name
				List<?> resultList = null;
				resultList = serviceConnection.getFromService(serviceConfig.getDatatakeManagerUrl(),
						URI_PATH_GROUNDSTATIONS + "?mission=" + loginManager.getMission() + "&stationId=" + URLEncoder.encode(updatedGroundStation.getStationId(), Charset.defaultCharset()),
						List.class, loginManager.getUser(), loginManager.getPassword());
				if (resultList.isEmpty()) {
					throw new HttpClientErrorException(HttpStatus.NOT_FOUND);
				} else {
					ObjectMapper mapper = new ObjectMapper();
					restGroundStation =  mapper.convertValue(resultList.get(0), RestGroundStation.class);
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
				message = ProseoLogger.format(UIMessage.GROUNDSTATION_NOT_FOUND, updatedGroundStation.getStationId());
				break;
			case org.apache.http.HttpStatus.SC_UNAUTHORIZED:
			case org.apache.http.HttpStatus.SC_FORBIDDEN:
				message = (null == e.getStatusText() ?
						ProseoLogger.format(UIMessage.NOT_AUTHORIZED, loginManager.getUser(), GROUNDSTATIONS, loginManager.getMission()) :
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
		
		if (StringUtils.hasText(updatedGroundStation.getStationName())) { // mandatory
			restGroundStation.setStationName(updatedGroundStation.getStationName());
		}
				
		/* Update ground station using Datatake Manager service */
		try {
			restGroundStation = serviceConnection.patchToService(serviceConfig.getDatatakeManagerUrl(), URI_PATH_GROUNDSTATIONS + "/" + restGroundStation.getId(),
					restGroundStation, RestGroundStation.class, loginManager.getUser(), loginManager.getPassword());
		} catch (RestClientResponseException e) {
			if (logger.isTraceEnabled()) logger.trace("Caught HttpClientErrorException " + e.getMessage());
			String message = null;
			switch (e.getStatusCode().value()) {
			case org.apache.http.HttpStatus.SC_NOT_MODIFIED:
				System.out.println(ProseoLogger.format(UIMessage.NOT_MODIFIED));
				return;
			case org.apache.http.HttpStatus.SC_NOT_FOUND:
				message = ProseoLogger.format(UIMessage.GROUNDSTATION_NOT_FOUND, restGroundStation.getStationId());
				break;
			case org.apache.http.HttpStatus.SC_BAD_REQUEST:
				message = ProseoLogger.format(UIMessage.GROUNDSTATION_DATA_INVALID,  e.getStatusText());
				break;
			case org.apache.http.HttpStatus.SC_UNAUTHORIZED:
			case org.apache.http.HttpStatus.SC_FORBIDDEN:
				message = (null == e.getStatusText() ?
						ProseoLogger.format(UIMessage.NOT_AUTHORIZED, loginManager.getUser(), GROUNDSTATIONS, loginManager.getMission()) :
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
		
		/* Report success, giving new ground station version */
		String message = logger.log(UIMessage.GROUNDSTATION_UPDATED, restGroundStation.getStationId(), restGroundStation.getVersion());
		System.out.println(message);
	}
	
	/**
	 * Delete the named ground station
	 * 
	 * @param deleteCommand the parsed "groundstation delete" command
	 */
	private void deleteGroundStation(ParsedCommand deleteCommand) {
		if (logger.isTraceEnabled()) logger.trace(">>> deleteGroundStation({})", (null == deleteCommand ? "null" : deleteCommand.getName()));
		
		/* Get ground station ID from command parameters and retrieve the ground station using Datatake Manager service */
		RestGroundStation restGroundStation = retrieveGroundStationByIdentifierParameter(deleteCommand);
		if (null == restGroundStation)
			return;
				
		/* Delete ground station using Datatake Manager service */
		try {
			serviceConnection.deleteFromService(serviceConfig.getDatatakeManagerUrl(), URI_PATH_GROUNDSTATIONS + "/" + restGroundStation.getId(),
						loginManager.getUser(), loginManager.getPassword());
		} catch (RestClientResponseException e) {
			if (logger.isTraceEnabled()) logger.trace("Caught HttpClientErrorException " + e.getMessage());
			String message = null;
			switch (e.getStatusCode().value()) {
			case org.apache.http.HttpStatus.SC_NOT_FOUND:
				message = ProseoLogger.format(UIMessage.GROUNDSTATION_NOT_FOUND, restGroundStation.getId().toString());
				break;
			case org.apache.http.HttpStatus.SC_UNAUTHORIZED:
			case org.apache.http.HttpStatus.SC_FORBIDDEN:
				message = (null == e.getStatusText() ?
						ProseoLogger.format(UIMessage.NOT_AUTHORIZED, loginManager.getUser(), GROUNDSTATIONS, loginManager.getMission()) :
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
		String message = logger.log(UIMessage.GROUNDSTATION_DELETED, restGroundStation.getStationId());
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
		if (!CMD_GROUNDSTATION.equals(command.getName())) {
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
		case CMD_CREATE:	createGroundStation(subcommand); break;
		case CMD_SHOW:		showGroundStation(subcommand); break;
		case CMD_UPDATE:	updateGroundStation(subcommand); break;
		case CMD_DELETE:	deleteGroundStation(subcommand); break;
		default:
			System.err.println(ProseoLogger.format(UIMessage.COMMAND_NOT_IMPLEMENTED, command.getName() + " " + subcommand.getName()));
			return;
		}
	}
	

	private void initValues(RestGroundStation restGroundStation) {
	}
	
	private void initLists(RestGroundStation restGroundStation) {
	}

}
