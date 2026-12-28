package de.dlr.proseo.ui.cli;
/**
 * DownlinkCommandRunner.java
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
import de.dlr.proseo.model.rest.model.RestDataSegment;
import de.dlr.proseo.model.rest.model.RestDownlink;
import de.dlr.proseo.model.rest.model.RestOrbitalPass;
import de.dlr.proseo.ui.backend.LoginManager;
import de.dlr.proseo.ui.backend.ServiceConfiguration;
import de.dlr.proseo.ui.backend.ServiceConnection;
import de.dlr.proseo.ui.cli.parser.ParsedCommand;
import de.dlr.proseo.ui.cli.parser.ParsedOption;
import de.dlr.proseo.ui.cli.parser.ParsedParameter;
import tools.jackson.databind.ObjectMapper;

/**
 * Run commands for managing prosEO downlinks (create, read, update, delete etc.). All methods assume that before invocation a
 * syntax check of the command has been performed, so no extra checks are performed.
 * 
 * @author Ernst Melchinger
 *
 */
@Component
public class DownlinkCommandRunner {
	/* General string constants */
	public static final String CMD_DOWNLINK = "downlink";
	private static final String CMD_SHOW = "show";
	private static final String CMD_CREATE = "create";
	private static final String CMD_UPDATE = "update";
	private static final String CMD_DELETE = "delete";
	
	private static final String OPTION_DELETE_ATTRIBUTES = "delete-attributes";
	private static final String OPTION_VERBOSE = "verbose";
	private static final String OPTION_FORMAT = "format";
	private static final String OPTION_FILE = "file";
	
	private static final String DOWNLINKS = "downlinks";

	private static final String MSG_CHECKING_FOR_MISSING_MANDATORY_ATTRIBUTES = "Checking for missing mandatory attributes ...";
	private static final String PROMPT_NAME = "Downlink name (empty field cancels): ";
	private static final String PROMPT_SPACECRAFT = "Downlink spacecraft code (empty field cancels): ";
	private static final String PROMPT_IS_RECEIVED = "Indicates reception of downlink data by prosEO (empty field cancels): ";

	private static final String URI_PATH_DOWNLINKS = "/downlinks";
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
	private static ProseoLogger logger = new ProseoLogger(DownlinkCommandRunner.class);

	/**
	 * Retrieve a downlink by name, which is the first parameter of the given command.
	 * Outputs all necessary messages to the log and the user.
	 * 
	 * @param command the command containing the name parameter
	 * @return a downlink or null, if none was found or an error occurred
	 */
	private RestDownlink retrieveDownlinkByIdentifierParameter(ParsedCommand command) {
		if (logger.isTraceEnabled()) logger.trace(">>> retrieveDownlinkByIdentifierParameter({})", (null == command ? "null" : command.getName()));

		/* Get downlink ID from command parameters */
		if (command.getParameters().isEmpty()) {
			// No identifying value given
			System.err.println(ProseoLogger.format(UIMessage.NO_IDENTIFIER_GIVEN));
			return null;
		}
		String downlinkIdentifier = command.getParameters().get(0).getValue();
		
		/* Retrieve the downlink using Datatake Manager service */
		try {
			List<?> resultList = null;
			resultList = serviceConnection.getFromService(serviceConfig.getDatatakeManagerUrl(),
					URI_PATH_DOWNLINKS + "?mission=" + loginManager.getMission() + "&downlinkId=" + URLEncoder.encode(downlinkIdentifier, Charset.defaultCharset()),
					List.class, loginManager.getUser(), loginManager.getPassword());
			if (resultList.isEmpty()) {
				throw new HttpClientErrorException(HttpStatus.NOT_FOUND);
			} else {
				ObjectMapper mapper = new ObjectMapper();
				return mapper.convertValue(resultList.get(0), RestDownlink.class);
			}
		} catch (RestClientResponseException e) {
			if (logger.isTraceEnabled()) logger.trace("Caught HttpClientErrorException " + e.getMessage());
			String message = null;
			switch (e.getStatusCode().value()) {
			case org.apache.http.HttpStatus.SC_NOT_FOUND:
				message = ProseoLogger.format(UIMessage.DOWNLINK_NOT_FOUND, downlinkIdentifier);
				break;
			case org.apache.http.HttpStatus.SC_UNAUTHORIZED:
			case org.apache.http.HttpStatus.SC_FORBIDDEN:
				message = (null == e.getStatusText() ?
						ProseoLogger.format(UIMessage.NOT_AUTHORIZED, loginManager.getUser(), DOWNLINKS, loginManager.getMission()) :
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
	 * Create a new downlink; if the input is not from a file, the user will be prompted for mandatory attributes
	 * not given on the command line
	 * 
	 * @param createCommand the parsed "downlink create" command
	 */
	private void createDownlink(ParsedCommand createCommand) {
		if (logger.isTraceEnabled()) logger.trace(">>> createDownlink({})", (null == createCommand ? "null" : createCommand.getName()));
		
		/* Check command options */
		File downlinkFile = null;
		String downlinkFileFormat = CLIUtil.FILE_FORMAT_JSON;
		for (ParsedOption option: createCommand.getOptions()) {
			switch(option.getName()) {
			case OPTION_FILE:
				downlinkFile = new File(option.getValue());
				break;
			case OPTION_FORMAT:
				downlinkFileFormat = option.getValue().toUpperCase();
				break;
			}
		}
		
		/* Read downlink file, if any */
		RestDownlink restDownlink = null;
		if (null == downlinkFile) {
			restDownlink = new RestDownlink();
		} else {
			try {
				restDownlink = CLIUtil.parseObjectFile(downlinkFile, downlinkFileFormat, RestDownlink.class);
			} catch (IllegalArgumentException | IOException e) {
				System.err.println(ProseoLogger.format(UIMessage.EXCEPTION, e.getMessage()));
				return;
			}
		}
		
		/* Check command parameters (overriding values from downlink file) */
		for (int i = 0; i < createCommand.getParameters().size(); ++i) {
			ParsedParameter param = createCommand.getParameters().get(i);
			if (0 == i) {
				// First parameter is downlink name
				restDownlink.setDownlinkId(param.getValue());
			} else {
				// Remaining parameters are "attribute=value" parameters
				try {
					CLIUtil.setAttribute(restDownlink, param.getValue());
				} catch (Exception e) {
					System.err.println(ProseoLogger.format(UIMessage.EXCEPTION, e.getMessage()));
					return;
				}
			}
		}
		
		/* Set missing attributes to default values where possible */
		if (null == restDownlink.getMissionCode() || 0 == restDownlink.getMissionCode().length()) {
			restDownlink.setMissionCode(loginManager.getMission());
		}
		initValues(restDownlink);
		initLists(restDownlink);
		/* Prompt user for missing mandatory attributes */
		System.out.println(MSG_CHECKING_FOR_MISSING_MANDATORY_ATTRIBUTES);
		if (null == restDownlink.getDownlinkId() || 0 == restDownlink.getDownlinkId().length()) {
			System.out.print(PROMPT_NAME);
			String response = System.console().readLine();
			if (response.isBlank()) {
				System.out.println(ProseoLogger.format(UIMessage.OPERATION_CANCELLED));
				return;
			}
			restDownlink.setDownlinkId(response);
		}
		// Get downlink id
		if (!StringUtils.hasText(restDownlink.getDownlinkId())) {
			System.out.print(PROMPT_NAME);
			String response = System.console().readLine();
			if (response.isBlank()) {
				System.out.println(ProseoLogger.format(UIMessage.OPERATION_CANCELLED));
				return;
			}
			restDownlink.setDownlinkId(response);
		}
		// Get spacecraft
		if (!StringUtils.hasText(restDownlink.getSpacecraftCode())) {
			System.out.print(PROMPT_SPACECRAFT);
			String response = System.console().readLine();
			if (response.isBlank()) {
				System.out.println(ProseoLogger.format(UIMessage.OPERATION_CANCELLED));
				return;
			}
			restDownlink.setSpacecraftCode(response);
		}
		// Get is complete
		if (null == restDownlink.getIsReceived()) {
			System.out.print(PROMPT_IS_RECEIVED);
			String response = System.console().readLine();
			if (response.isBlank()) {
				System.out.println(ProseoLogger.format(UIMessage.OPERATION_CANCELLED));
				return;
			}
			restDownlink.setIsReceived(Boolean.valueOf(response));
		}
		/* Create downlink */
		try {
			restDownlink = serviceConnection.postToService(serviceConfig.getDatatakeManagerUrl(), URI_PATH_DOWNLINKS, 
					restDownlink, RestDownlink.class, loginManager.getUser(), loginManager.getPassword());
		} catch (RestClientResponseException e) {
			if (logger.isTraceEnabled()) logger.trace("Caught HttpClientErrorException " + e.getMessage());
			String message = null;
			switch (e.getStatusCode().value()) {
			case org.apache.http.HttpStatus.SC_BAD_REQUEST:
				message = ProseoLogger.format(UIMessage.DOWNLINK_DATA_INVALID,  e.getStatusText());
				break;
			case org.apache.http.HttpStatus.SC_UNAUTHORIZED:
			case org.apache.http.HttpStatus.SC_FORBIDDEN:
				message = (null == e.getStatusText() ?
						ProseoLogger.format(UIMessage.NOT_AUTHORIZED, loginManager.getUser(), DOWNLINKS, loginManager.getMission()) :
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
		
		/* Report success, giving newly assigned downlink ID */
		String message = logger.log(UIMessage.DOWNLINK_CREATED, restDownlink.getDownlinkId(), restDownlink.getId());
		System.out.println(message);
	}
	
	/**
	 * Show the downlink specified in the command parameters or options
	 * 
	 * @param showCommand the parsed "downlink show" command
	 */
	private void showDownlink(ParsedCommand showCommand) {
		if (logger.isTraceEnabled()) logger.trace(">>> showDownlink({})", (null == showCommand ? "null" : showCommand.getName()));
		
		/* Check command options */
		String downlinkOutputFormat = CLIUtil.FILE_FORMAT_YAML;
		boolean isVerbose = false;
		for (ParsedOption option: showCommand.getOptions()) {
			switch(option.getName()) {
			case OPTION_FORMAT:
				downlinkOutputFormat = option.getValue().toUpperCase();
				break;
			case OPTION_VERBOSE:
				isVerbose = true;
				break;
			}
		}
		
		/* Prepare request URI */
		String requestURI = URI_PATH_DOWNLINKS + "?mission=" + loginManager.getMission();
		
		/* Check whether downlink name is given */
		if (!showCommand.getParameters().isEmpty()) {
			requestURI += "&downlinkId=" + URLEncoder.encode(showCommand.getParameters().get(0).getValue(), Charset.defaultCharset());  // only one parameter expected
		}
		
		
		/* Get the downlink information from the Datatake Manager */
		List<?> resultList = null;
		try {
			resultList = serviceConnection.getFromService(serviceConfig.getDatatakeManagerUrl(),
					requestURI, List.class, loginManager.getUser(), loginManager.getPassword());
		} catch (RestClientResponseException e) {
			if (logger.isTraceEnabled()) logger.trace("Caught HttpClientErrorException " + e.getMessage());
			String message = null;
			switch (e.getStatusCode().value()) {
			case org.apache.http.HttpStatus.SC_NOT_FOUND:
				message = ProseoLogger.format(UIMessage.NO_DOWNLINKS_FOUND);
				break;
			case org.apache.http.HttpStatus.SC_UNAUTHORIZED:
			case org.apache.http.HttpStatus.SC_FORBIDDEN:
				message = (null == e.getStatusText() ?
						ProseoLogger.format(UIMessage.NOT_AUTHORIZED, loginManager.getUser(), DOWNLINKS, loginManager.getMission()) :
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
			/* Display the downlink(s) found */
			try {
				CLIUtil.printObject(System.out, resultList, downlinkOutputFormat);
			} catch (IllegalArgumentException e) {
				System.err.println(e.getMessage());
				return;
			} catch (IOException e) {
				System.err.println(ProseoLogger.format(UIMessage.EXCEPTION, e.getMessage()));
				return;
			} 
		} else {
			// Must be a list of downlinks
			String listFormat = "%-20s %-28s %-16s";
			System.out.println(String.format(listFormat, "Name", "Spacecraft", "Is received"));
			for (Object resultObject: (new ObjectMapper()).convertValue(resultList, List.class)) {
				if (resultObject instanceof Map) {
					Map<?, ?> resultMap = (Map<?, ?>) resultObject;
					System.out.println(String.format(listFormat,
							resultMap.get("downlinkId"),
							resultMap.get("spacecraftCode"),
							resultMap.get("isReceived")));
				}
			}
		}
	}
	
	/**
	 * Update a downlink from an downlink file or from "attribute=value" pairs (overriding any downlink file entries)
	 * 
	 * @param updateCommand the parsed "downlink update" command
	 */
	private void updateDownlink(ParsedCommand updateCommand) {
		if (logger.isTraceEnabled()) logger.trace(">>> updateDownlink({})", (null == updateCommand ? "null" : updateCommand.getName()));
		
		/* Check command options */
		File downlinkFile = null;
		String downlinkFileFormat = CLIUtil.FILE_FORMAT_JSON;
		boolean isDeleteAttributes = false;
		for (ParsedOption option: updateCommand.getOptions()) {
			switch(option.getName()) {
			case OPTION_FILE:
				downlinkFile = new File(option.getValue());
				break;
			case OPTION_FORMAT:
				downlinkFileFormat = option.getValue().toUpperCase();
				break;
			case OPTION_DELETE_ATTRIBUTES:
				isDeleteAttributes = true;
				break;
			}
		}
		
		/* Read downlink file, if any, and update downlink attributes */
		RestDownlink updatedDownlink = null;
		if (null == downlinkFile) {
			updatedDownlink = new RestDownlink();
		} else {
			try {
				updatedDownlink = CLIUtil.parseObjectFile(downlinkFile, downlinkFileFormat, RestDownlink.class);
				initLists(updatedDownlink);
			} catch (IllegalArgumentException | IOException e) {
				System.err.println(ProseoLogger.format(UIMessage.EXCEPTION, e.getMessage()));
				return;
			}
		}
		
		/* Check command parameters (overriding values from downlink file) */
		for (int i = 0; i < updateCommand.getParameters().size(); ++i) {
			ParsedParameter param = updateCommand.getParameters().get(i);
			if (0 == i) {
				// First parameter is downlink name
				updatedDownlink.setDownlinkId(param.getValue());
			} else {
				// Remaining parameters are "attribute=value" parameters
				try {
					CLIUtil.setAttribute(updatedDownlink, param.getValue());
				} catch (Exception e) {
					System.err.println(ProseoLogger.format(UIMessage.EXCEPTION, e.getMessage()));
					return;
				}
			}
		}
		
		/* Read original downlink from Datatake Manager service */
		RestDownlink restDownlink = null;
		try {
			if (null != updatedDownlink.getId() && 0 != updatedDownlink.getId().longValue()) {
				// Read downlink by database ID
				restDownlink = serviceConnection.getFromService(serviceConfig.getDatatakeManagerUrl(), URI_PATH_DOWNLINKS + "/" + updatedDownlink.getId(),
						RestDownlink.class, loginManager.getUser(), loginManager.getPassword());
			} else if (null != updatedDownlink.getDownlinkId() && 0 != updatedDownlink.getDownlinkId().length()) {
				// Read downlink by user-defined name
				List<?> resultList = null;
				resultList = serviceConnection.getFromService(serviceConfig.getDatatakeManagerUrl(),
						URI_PATH_DOWNLINKS + "?mission=" + loginManager.getMission() + "&downlinkId=" + URLEncoder.encode(updatedDownlink.getDownlinkId(), Charset.defaultCharset()),
						List.class, loginManager.getUser(), loginManager.getPassword());
				if (resultList.isEmpty()) {
					throw new HttpClientErrorException(HttpStatus.NOT_FOUND);
				} else {
					ObjectMapper mapper = new ObjectMapper();
					restDownlink =  mapper.convertValue(resultList.get(0), RestDownlink.class);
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
				message = ProseoLogger.format(UIMessage.DOWNLINK_NOT_FOUND, updatedDownlink.getDownlinkId());
				break;
			case org.apache.http.HttpStatus.SC_UNAUTHORIZED:
			case org.apache.http.HttpStatus.SC_FORBIDDEN:
				message = (null == e.getStatusText() ?
						ProseoLogger.format(UIMessage.NOT_AUTHORIZED, loginManager.getUser(), DOWNLINKS, loginManager.getMission()) :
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
		
		if (StringUtils.hasText(updatedDownlink.getSpacecraftCode())) { // mandatory
			restDownlink.setSpacecraftCode(updatedDownlink.getSpacecraftCode());
		}
		
		if (StringUtils.hasText(updatedDownlink.getDownlinkId())) { // mandatory
			restDownlink.setDownlinkId(updatedDownlink.getDownlinkId());
		}
		if (updatedDownlink.getIsReceived() != null) { // mandatory
			restDownlink.setIsReceived(updatedDownlink.getIsReceived());
		}
		if (isDeleteAttributes || updatedDownlink.getReceivedSize() != null) {
			restDownlink.setReceivedSize(updatedDownlink.getReceivedSize());
		}
		if (isDeleteAttributes || StringUtils.hasText(updatedDownlink.getReceptionTime())) {
			restDownlink.setReceptionTime(updatedDownlink.getReceptionTime());
		}		
		if (isDeleteAttributes || !CollectionUtils.isEmpty(updatedDownlink.getPasses())) {
			restDownlink.setPasses(updatedDownlink.getPasses());
		}
		if (isDeleteAttributes || !CollectionUtils.isEmpty(updatedDownlink.getDataSegments())) {
			restDownlink.setDataSegments(updatedDownlink.getDataSegments());
		}
		if (isDeleteAttributes || !CollectionUtils.isEmpty(updatedDownlink.getChannels())) {
			restDownlink.setChannels(updatedDownlink.getChannels());
		}
		
		/* Update downlink using Datatake Manager service */
		try {
			restDownlink = serviceConnection.patchToService(serviceConfig.getDatatakeManagerUrl(), URI_PATH_DOWNLINKS + "/" + restDownlink.getId(),
					restDownlink, RestDownlink.class, loginManager.getUser(), loginManager.getPassword());
		} catch (RestClientResponseException e) {
			if (logger.isTraceEnabled()) logger.trace("Caught HttpClientErrorException " + e.getMessage());
			String message = null;
			switch (e.getStatusCode().value()) {
			case org.apache.http.HttpStatus.SC_NOT_MODIFIED:
				System.out.println(ProseoLogger.format(UIMessage.NOT_MODIFIED));
				return;
			case org.apache.http.HttpStatus.SC_NOT_FOUND:
				message = ProseoLogger.format(UIMessage.DOWNLINK_NOT_FOUND, restDownlink.getDownlinkId());
				break;
			case org.apache.http.HttpStatus.SC_BAD_REQUEST:
				message = ProseoLogger.format(UIMessage.DOWNLINK_DATA_INVALID,  e.getStatusText());
				break;
			case org.apache.http.HttpStatus.SC_UNAUTHORIZED:
			case org.apache.http.HttpStatus.SC_FORBIDDEN:
				message = (null == e.getStatusText() ?
						ProseoLogger.format(UIMessage.NOT_AUTHORIZED, loginManager.getUser(), DOWNLINKS, loginManager.getMission()) :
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
		
		/* Report success, giving new downlink version */
		String message = logger.log(UIMessage.DOWNLINK_UPDATED, restDownlink.getDownlinkId(), restDownlink.getVersion());
		System.out.println(message);
	}
	
	/**
	 * Delete the named downlink
	 * 
	 * @param deleteCommand the parsed "downlink delete" command
	 */
	private void deleteDownlink(ParsedCommand deleteCommand) {
		if (logger.isTraceEnabled()) logger.trace(">>> deleteDownlink({})", (null == deleteCommand ? "null" : deleteCommand.getName()));
		
		/* Get downlink ID from command parameters and retrieve the downlink using Datatake Manager service */
		RestDownlink restDownlink = retrieveDownlinkByIdentifierParameter(deleteCommand);
		if (null == restDownlink)
			return;
				
		/* Delete downlink using Datatake Manager service */
		try {
			serviceConnection.deleteFromService(serviceConfig.getDatatakeManagerUrl(), URI_PATH_DOWNLINKS + "/" + restDownlink.getId(),
						loginManager.getUser(), loginManager.getPassword());
		} catch (RestClientResponseException e) {
			if (logger.isTraceEnabled()) logger.trace("Caught HttpClientErrorException " + e.getMessage());
			String message = null;
			switch (e.getStatusCode().value()) {
			case org.apache.http.HttpStatus.SC_NOT_FOUND:
				message = ProseoLogger.format(UIMessage.DOWNLINK_NOT_FOUND, restDownlink.getId().toString());
				break;
			case org.apache.http.HttpStatus.SC_UNAUTHORIZED:
			case org.apache.http.HttpStatus.SC_FORBIDDEN:
				message = (null == e.getStatusText() ?
						ProseoLogger.format(UIMessage.NOT_AUTHORIZED, loginManager.getUser(), DOWNLINKS, loginManager.getMission()) :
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
		String message = logger.log(UIMessage.DOWNLINK_DELETED, restDownlink.getDownlinkId());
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
		if (!CMD_DOWNLINK.equals(command.getName())) {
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
		case CMD_CREATE:	createDownlink(subcommand); break;
		case CMD_SHOW:		showDownlink(subcommand); break;
		case CMD_UPDATE:	updateDownlink(subcommand); break;
		case CMD_DELETE:	deleteDownlink(subcommand); break;
		default:
			System.err.println(ProseoLogger.format(UIMessage.COMMAND_NOT_IMPLEMENTED, command.getName() + " " + subcommand.getName()));
			return;
		}
	}
	

	private void initValues(RestDownlink restDownlink) {
		if (restDownlink.getIsReceived() == null) {
			restDownlink.setIsReceived(false);
		}
	}
	
	private void initLists(RestDownlink restDownlink) {
		if (CollectionUtils.isEmpty(restDownlink.getPasses())) {
			restDownlink.setPasses(new ArrayList<RestOrbitalPass>());
		}
		if (CollectionUtils.isEmpty(restDownlink.getDataSegments())) {
			restDownlink.setDataSegments(new ArrayList<RestDataSegment>());
		}
		if (CollectionUtils.isEmpty(restDownlink.getChannels())) {
			restDownlink.setChannels(new ArrayList<String>());
		}
	}

}
