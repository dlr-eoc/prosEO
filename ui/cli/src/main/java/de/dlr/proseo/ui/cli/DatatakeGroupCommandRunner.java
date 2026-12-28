package de.dlr.proseo.ui.cli;
/**
 * DatatakeGroupCommandRunner.java
 * 
 * (C) 2026 Dr. Bassler & Co. Managementberatung GmbH
 */

import java.io.File;
import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.Charset;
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
import de.dlr.proseo.model.rest.model.RestDatatake;
import de.dlr.proseo.model.rest.model.RestDatatakeGroup;
import de.dlr.proseo.ui.backend.LoginManager;
import de.dlr.proseo.ui.backend.ServiceConfiguration;
import de.dlr.proseo.ui.backend.ServiceConnection;
import de.dlr.proseo.ui.cli.parser.ParsedCommand;
import de.dlr.proseo.ui.cli.parser.ParsedOption;
import de.dlr.proseo.ui.cli.parser.ParsedParameter;
import tools.jackson.databind.ObjectMapper;

/**
 * Run commands for managing prosEO datatake groups (create, read, update, delete etc.). All methods assume that before invocation a
 * syntax check of the command has been performed, so no extra checks are performed.
 * 
 * @author Ernst Melchinger
 *
 */
@Component
public class DatatakeGroupCommandRunner {

	/* General string constants */
	public static final String CMD_DATATAKEGROUP = "datatakegroup";
	private static final String CMD_SHOW = "show";
	private static final String CMD_CREATE = "create";
	private static final String CMD_UPDATE = "update";
	private static final String CMD_DELETE = "delete";
	
	private static final String OPTION_DELETE_ATTRIBUTES = "delete-attributes";
	private static final String OPTION_VERBOSE = "verbose";
	private static final String OPTION_FORMAT = "format";
	private static final String OPTION_FILE = "file";
	
	private static final String DATATAKEGROUPS = "datatake groups";

	private static final String MSG_CHECKING_FOR_MISSING_MANDATORY_ATTRIBUTES = "Checking for missing mandatory attributes ...";
	private static final String PROMPT_NAME = "Datatake group name (empty field cancels): ";

	private static final String URI_PATH_DATATAKEGROUPS = "/dtgroups";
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
	private static ProseoLogger logger = new ProseoLogger(DatatakeGroupCommandRunner.class);

	/**
	 * Retrieve a datatake group by name, which is the first parameter of the given command.
	 * Outputs all necessary messages to the log and the user.
	 * 
	 * @param command the command containing the name parameter
	 * @return a datatake group or null, if none was found or an error occurred
	 */
	private RestDatatakeGroup retrieveDatatakeGroupByIdentifierParameter(ParsedCommand command) {
		if (logger.isTraceEnabled()) logger.trace(">>> retrieveDatatakeGroupByIdentifierParameter({})", (null == command ? "null" : command.getName()));

		/* Get datatake group groupID from command parameters */
		if (command.getParameters().isEmpty()) {
			// No identifying value given
			System.err.println(ProseoLogger.format(UIMessage.NO_IDENTIFIER_GIVEN));
			return null;
		}
		String datatakeIdentifier = command.getParameters().get(0).getValue();
		
		/* Retrieve the datatake group using DatatakeGroup Manager service */
		try {
			List<?> resultList = null;
			resultList = serviceConnection.getFromService(serviceConfig.getDatatakeManagerUrl(),
					URI_PATH_DATATAKEGROUPS + "?mission=" + loginManager.getMission() + "&dtGroupIdentifier=" + URLEncoder.encode(datatakeIdentifier, Charset.defaultCharset()),
					List.class, loginManager.getUser(), loginManager.getPassword());
			if (resultList.isEmpty()) {
				throw new HttpClientErrorException(HttpStatus.NOT_FOUND);
			} else {
				ObjectMapper mapper = new ObjectMapper();
				return mapper.convertValue(resultList.get(0), RestDatatakeGroup.class);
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
						ProseoLogger.format(UIMessage.NOT_AUTHORIZED, loginManager.getUser(), DATATAKEGROUPS, loginManager.getMission()) :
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
	 * Create a new datatake group; if the input is not from a file, the user will be prompted for mandatory attributes
	 * not given on the command line
	 * 
	 * @param createCommand the parsed "datatakegroup create" command
	 */
	private void createDatatakeGroup(ParsedCommand createCommand) {
		if (logger.isTraceEnabled()) logger.trace(">>> createDatatakeGroup({})", (null == createCommand ? "null" : createCommand.getName()));
		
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
		
		/* Read datatake group file, if any */
		RestDatatakeGroup restDatatakeGroup = null;
		if (null == datatakeFile) {
			restDatatakeGroup = new RestDatatakeGroup();
		} else {
			try {
				restDatatakeGroup = CLIUtil.parseObjectFile(datatakeFile, datatakeFileFormat, RestDatatakeGroup.class);
			} catch (IllegalArgumentException | IOException e) {
				System.err.println(ProseoLogger.format(UIMessage.EXCEPTION, e.getMessage()));
				return;
			}
		}
		
		/* Check command parameters (overriding values from datatake group file) */
		for (int i = 0; i < createCommand.getParameters().size(); ++i) {
			ParsedParameter param = createCommand.getParameters().get(i);
			if (0 == i) {
				// First parameter is datatake group name
				restDatatakeGroup.setDtGroupIdentifier(param.getValue());
			} else {
				// Remaining parameters are "attribute=value" parameters
				try {
					CLIUtil.setAttribute(restDatatakeGroup, param.getValue());
				} catch (Exception e) {
					System.err.println(ProseoLogger.format(UIMessage.EXCEPTION, e.getMessage()));
					return;
				}
			}
		}
		
		/* Set missing attributes to default values where possible */
		if (null == restDatatakeGroup.getMissionCode() || 0 == restDatatakeGroup.getMissionCode().length()) {
			restDatatakeGroup.setMissionCode(loginManager.getMission());
		}
		initValues(restDatatakeGroup);
		initLists(restDatatakeGroup);
		/* Prompt user for missing mandatory attributes */
		System.out.println(MSG_CHECKING_FOR_MISSING_MANDATORY_ATTRIBUTES);
		if (null == restDatatakeGroup.getDtGroupIdentifier() || 0 == restDatatakeGroup.getDtGroupIdentifier().length()) {
			System.out.print(PROMPT_NAME);
			String response = System.console().readLine();
			if (response.isBlank()) {
				System.out.println(ProseoLogger.format(UIMessage.OPERATION_CANCELLED));
				return;
			}
			restDatatakeGroup.setDtGroupIdentifier(response);
		}
		// Get datatake group id
		if (!StringUtils.hasText(restDatatakeGroup.getDtGroupIdentifier())) {
			System.out.print(PROMPT_NAME);
			String response = System.console().readLine();
			if (response.isBlank()) {
				System.out.println(ProseoLogger.format(UIMessage.OPERATION_CANCELLED));
				return;
			}
			restDatatakeGroup.setDtGroupIdentifier(response);
		}
		/* Create datatake group */
		try {
			restDatatakeGroup = serviceConnection.postToService(serviceConfig.getDatatakeManagerUrl(), URI_PATH_DATATAKEGROUPS, 
					restDatatakeGroup, RestDatatakeGroup.class, loginManager.getUser(), loginManager.getPassword());
		} catch (RestClientResponseException e) {
			if (logger.isTraceEnabled()) logger.trace("Caught HttpClientErrorException " + e.getMessage());
			String message = null;
			switch (e.getStatusCode().value()) {
			case org.apache.http.HttpStatus.SC_BAD_REQUEST:
				message = ProseoLogger.format(UIMessage.DATATAKEGROUP_DATA_INVALID,  e.getStatusText());
				break;
			case org.apache.http.HttpStatus.SC_UNAUTHORIZED:
			case org.apache.http.HttpStatus.SC_FORBIDDEN:
				message = (null == e.getStatusText() ?
						ProseoLogger.format(UIMessage.NOT_AUTHORIZED, loginManager.getUser(), DATATAKEGROUPS, loginManager.getMission()) :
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
		
		/* Report success, giving newly assigned datatake group ID */
		String message = logger.log(UIMessage.DATATAKEGROUP_CREATED, restDatatakeGroup.getDtGroupIdentifier(), restDatatakeGroup.getId());
		System.out.println(message);
	}
	
	/**
	 * Show the datatake group specified in the command parameters or options
	 * 
	 * @param showCommand the parsed "datatakegroup show" command
	 */
	private void showDatatakeGroup(ParsedCommand showCommand) {
		if (logger.isTraceEnabled()) logger.trace(">>> showDatatakeGroup({})", (null == showCommand ? "null" : showCommand.getName()));
		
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
		String requestURI = URI_PATH_DATATAKEGROUPS + "?mission=" + loginManager.getMission();
		
		/* Check whether datatake group name is given */
		if (!showCommand.getParameters().isEmpty()) {
			requestURI += "&dtGroupIdentifier=" + URLEncoder.encode(showCommand.getParameters().get(0).getValue(), Charset.defaultCharset());  // only one parameter expected
		}
		
		
		/* Get the datatake group information from the Datatake Manager */
		List<?> resultList = null;
		try {
			resultList = serviceConnection.getFromService(serviceConfig.getDatatakeManagerUrl(),
					requestURI, List.class, loginManager.getUser(), loginManager.getPassword());
		} catch (RestClientResponseException e) {
			if (logger.isTraceEnabled()) logger.trace("Caught HttpClientErrorException " + e.getMessage());
			String message = null;
			switch (e.getStatusCode().value()) {
			case org.apache.http.HttpStatus.SC_NOT_FOUND:
				message = ProseoLogger.format(UIMessage.NO_DATATAKEGROUPS_FOUND);
				break;
			case org.apache.http.HttpStatus.SC_UNAUTHORIZED:
			case org.apache.http.HttpStatus.SC_FORBIDDEN:
				message = (null == e.getStatusText() ?
						ProseoLogger.format(UIMessage.NOT_AUTHORIZED, loginManager.getUser(), DATATAKEGROUPS, loginManager.getMission()) :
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
			/* Display the datatake group(s) found */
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
			// Must be a list of datatake groups
			String listFormat = "%-30s";
			System.out.println(String.format(listFormat, "Name"));
			for (Object resultObject: (new ObjectMapper()).convertValue(resultList, List.class)) {
				if (resultObject instanceof Map) {
					Map<?, ?> resultMap = (Map<?, ?>) resultObject;
					System.out.println(String.format(listFormat,
							resultMap.get("dtGroupIdentifier")));
				}
			}
		}
	}
	
	/**
	 * Update a datatake group from an datatake group file or from "attribute=value" pairs (overriding any datatake group file entries)
	 * 
	 * @param updateCommand the parsed "datatakegroup update" command
	 */
	private void updateDatatakeGroup(ParsedCommand updateCommand) {
		if (logger.isTraceEnabled()) logger.trace(">>> updateDatatakeGroup({})", (null == updateCommand ? "null" : updateCommand.getName()));
		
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
		
		/* Read datatake group file, if any, and update datatake group attributes */
		RestDatatakeGroup updatedDatatakeGroup = null;
		if (null == datatakeFile) {
			updatedDatatakeGroup = new RestDatatakeGroup();
		} else {
			try {
				updatedDatatakeGroup = CLIUtil.parseObjectFile(datatakeFile, datatakeFileFormat, RestDatatakeGroup.class);
				initLists(updatedDatatakeGroup);
			} catch (IllegalArgumentException | IOException e) {
				System.err.println(ProseoLogger.format(UIMessage.EXCEPTION, e.getMessage()));
				return;
			}
		}
		
		/* Check command parameters (overriding values from datatake group file) */
		for (int i = 0; i < updateCommand.getParameters().size(); ++i) {
			ParsedParameter param = updateCommand.getParameters().get(i);
			if (0 == i) {
				// First parameter is datatake group name
				updatedDatatakeGroup.setDtGroupIdentifier(param.getValue());
			} else {
				// Remaining parameters are "attribute=value" parameters
				try {
					CLIUtil.setAttribute(updatedDatatakeGroup, param.getValue());
				} catch (Exception e) {
					System.err.println(ProseoLogger.format(UIMessage.EXCEPTION, e.getMessage()));
					return;
				}
			}
		}
		
		/* Read original datatake group from Datatake Manager service */
		RestDatatakeGroup restDatatakeGroup = null;
		try {
			if (null != updatedDatatakeGroup.getId() && 0 != updatedDatatakeGroup.getId().longValue()) {
				// Read datatake group by database ID
				restDatatakeGroup = serviceConnection.getFromService(serviceConfig.getDatatakeManagerUrl(), URI_PATH_DATATAKEGROUPS + "/" + updatedDatatakeGroup.getId(),
						RestDatatakeGroup.class, loginManager.getUser(), loginManager.getPassword());
			} else if (null != updatedDatatakeGroup.getDtGroupIdentifier() && 0 != updatedDatatakeGroup.getDtGroupIdentifier().length()) {
				// Read datatake group by user-defined name
				List<?> resultList = null;
				resultList = serviceConnection.getFromService(serviceConfig.getDatatakeManagerUrl(),
						URI_PATH_DATATAKEGROUPS + "?mission=" + loginManager.getMission() + "&dtGroupIdentifier=" + URLEncoder.encode(updatedDatatakeGroup.getDtGroupIdentifier(), Charset.defaultCharset()),
						List.class, loginManager.getUser(), loginManager.getPassword());
				if (resultList.isEmpty()) {
					throw new HttpClientErrorException(HttpStatus.NOT_FOUND);
				} else {
					ObjectMapper mapper = new ObjectMapper();
					restDatatakeGroup =  mapper.convertValue(resultList.get(0), RestDatatakeGroup.class);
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
				message = ProseoLogger.format(UIMessage.DATATAKEGROUP_NOT_FOUND, updatedDatatakeGroup.getDtGroupIdentifier());
				break;
			case org.apache.http.HttpStatus.SC_UNAUTHORIZED:
			case org.apache.http.HttpStatus.SC_FORBIDDEN:
				message = (null == e.getStatusText() ?
						ProseoLogger.format(UIMessage.NOT_AUTHORIZED, loginManager.getUser(), DATATAKEGROUPS, loginManager.getMission()) :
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
		
		
		if (isDeleteAttributes || !CollectionUtils.isEmpty(updatedDatatakeGroup.getDatatakes())) {
			restDatatakeGroup.setDatatakes(updatedDatatakeGroup.getDatatakes());
		}
		/* Update datatake group using Datatake Manager service */
		try {
			restDatatakeGroup = serviceConnection.patchToService(serviceConfig.getDatatakeManagerUrl(), URI_PATH_DATATAKEGROUPS + "/" + restDatatakeGroup.getId(),
					restDatatakeGroup, RestDatatakeGroup.class, loginManager.getUser(), loginManager.getPassword());
		} catch (RestClientResponseException e) {
			if (logger.isTraceEnabled()) logger.trace("Caught HttpClientErrorException " + e.getMessage());
			String message = null;
			switch (e.getStatusCode().value()) {
			case org.apache.http.HttpStatus.SC_NOT_MODIFIED:
				System.out.println(ProseoLogger.format(UIMessage.NOT_MODIFIED));
				return;
			case org.apache.http.HttpStatus.SC_NOT_FOUND:
				message = ProseoLogger.format(UIMessage.DATATAKEGROUP_NOT_FOUND, restDatatakeGroup.getDtGroupIdentifier());
				break;
			case org.apache.http.HttpStatus.SC_BAD_REQUEST:
				message = ProseoLogger.format(UIMessage.DATATAKEGROUP_DATA_INVALID,  e.getStatusText());
				break;
			case org.apache.http.HttpStatus.SC_UNAUTHORIZED:
			case org.apache.http.HttpStatus.SC_FORBIDDEN:
				message = (null == e.getStatusText() ?
						ProseoLogger.format(UIMessage.NOT_AUTHORIZED, loginManager.getUser(), DATATAKEGROUPS, loginManager.getMission()) :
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
		
		/* Report success, giving new datatake group version */
		String message = logger.log(UIMessage.DATATAKEGROUP_UPDATED, restDatatakeGroup.getDtGroupIdentifier(), restDatatakeGroup.getVersion());
		System.out.println(message);
	}
	
	/**
	 * Delete the named datatake
	 * 
	 * @param deleteCommand the parsed "datatakegroup delete" command
	 */
	private void deleteDatatakeGroup(ParsedCommand deleteCommand) {
		if (logger.isTraceEnabled()) logger.trace(">>> deleteDatatakeGroup({})", (null == deleteCommand ? "null" : deleteCommand.getName()));
		
		/* Get datatake group ID from command parameters and retrieve the datatake group using Datatake Manager service */
		RestDatatakeGroup restDatatakeGroup = retrieveDatatakeGroupByIdentifierParameter(deleteCommand);
		if (null == restDatatakeGroup)
			return;
				
		/* Delete datatake group using Datatake Manager service */
		try {
			serviceConnection.deleteFromService(serviceConfig.getDatatakeManagerUrl(), URI_PATH_DATATAKEGROUPS + "/" + restDatatakeGroup.getId(),
						loginManager.getUser(), loginManager.getPassword());
		} catch (RestClientResponseException e) {
			if (logger.isTraceEnabled()) logger.trace("Caught HttpClientErrorException " + e.getMessage());
			String message = null;
			switch (e.getStatusCode().value()) {
			case org.apache.http.HttpStatus.SC_NOT_FOUND:
				message = ProseoLogger.format(UIMessage.DATATAKEGROUP_NOT_FOUND, restDatatakeGroup.getId().toString());
				break;
			case org.apache.http.HttpStatus.SC_UNAUTHORIZED:
			case org.apache.http.HttpStatus.SC_FORBIDDEN:
				message = (null == e.getStatusText() ?
						ProseoLogger.format(UIMessage.NOT_AUTHORIZED, loginManager.getUser(), DATATAKEGROUPS, loginManager.getMission()) :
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
		String message = logger.log(UIMessage.DATATAKEGROUP_DELETED, restDatatakeGroup.getDtGroupIdentifier());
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
		if (!CMD_DATATAKEGROUP.equals(command.getName())) {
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
		case CMD_CREATE:	createDatatakeGroup(subcommand); break;
		case CMD_SHOW:		showDatatakeGroup(subcommand); break;
		case CMD_UPDATE:	updateDatatakeGroup(subcommand); break;
		case CMD_DELETE:	deleteDatatakeGroup(subcommand); break;
		default:
			System.err.println(ProseoLogger.format(UIMessage.COMMAND_NOT_IMPLEMENTED, command.getName() + " " + subcommand.getName()));
			return;
		}
	}
	

	private void initValues(RestDatatakeGroup restDatatakeGroup) {
	}
	
	private void initLists(RestDatatakeGroup restDatatakeGroup) {
		if (CollectionUtils.isEmpty(restDatatakeGroup.getDatatakes())) {
			restDatatakeGroup.setDatatakes(new ArrayList<RestDatatake>());
		}
	}

	
}

