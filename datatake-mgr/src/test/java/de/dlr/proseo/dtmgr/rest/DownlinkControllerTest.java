/**
 * DownlinkControllerTest.java
 * 
 * (C) 2026 Dr. Bassler & Co. Managementberatung GmbH
 */
package de.dlr.proseo.dtmgr.rest;

import static org.junit.jupiter.api.Assertions.*;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.TestInstance.Lifecycle;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.transaction.annotation.Transactional;

import de.dlr.proseo.dtmgr.DatatakeManagerApplication;
import de.dlr.proseo.dtmgr.rest.model.DatatakeUtil;
import de.dlr.proseo.dtmgr.rest.model.DownlinkUtil;
import de.dlr.proseo.dtmgr.rest.model.RestDataSegment;
import de.dlr.proseo.dtmgr.rest.model.RestDatatake;
import de.dlr.proseo.dtmgr.rest.model.RestDatatakeGroup;
import de.dlr.proseo.dtmgr.rest.model.RestDownlink;
import de.dlr.proseo.dtmgr.rest.model.RestGroundStation;
import de.dlr.proseo.dtmgr.rest.model.RestOrbitalPass;
import de.dlr.proseo.logging.logger.ProseoLogger;
import de.dlr.proseo.logging.messages.GeneralMessage;
import de.dlr.proseo.model.DataSegment;
import de.dlr.proseo.model.Datatake;
import de.dlr.proseo.model.Downlink;
import de.dlr.proseo.model.GroundStation;
import de.dlr.proseo.model.Mission;
import de.dlr.proseo.model.OrbitalPass;
import de.dlr.proseo.model.Parameter;
import de.dlr.proseo.model.Payload;
import de.dlr.proseo.model.Spacecraft;
import de.dlr.proseo.model.enums.ParameterType;
import de.dlr.proseo.model.service.RepositoryService;
import de.dlr.proseo.model.util.OrbitTimeFormatter;
import jakarta.persistence.EntityManager;

/**
 * Testing the service methods required to add, modify and delete downlinks, and to add and remove data segments to/from downlinks
 * in the prosEO database
 * 
 * @author Dr. Thomas Bassler
 */
@SpringBootTest(classes = DatatakeManagerApplication.class)
@WithMockUser(username = "UTM-testuser", roles = {})
@Transactional
@TestInstance(Lifecycle.PER_CLASS)
@DisplayName("DownlinkControllerTest")
class DownlinkControllerTest {


	private static final String TEST_GS_ID = "GS1";
	// Test data
	private static String[] testMissionData =
			// code, name, processing_mode, file_class, product_file_template
		{ "UTM", "ABCD Testing", "NRTI", "OPER", "test_file_temp" };
	private static String[] testMissionData2 =
			// code, name, processing_mode, file_class, product_file_template
		{ "XYZ", "XYZ Testing", "NTC", "TEST", "test_file_temp" };

	private static final String TEST_SC_CODE = "PROSEO";
	private static final String TEST_PAYLOAD = "payloadX";
	private static final String TEST_DOWNLINK_ID = "dl-2026-001";
	private static final String TEST_DOWNLINK_ID_INVALID = "dl-2026-002";
	private static final String TEST_DOWNLINK_ID_OTHER = "dl-2026-003";
	private static final String TEST_CHANNEL = "ch1";
	private static final String TEST_DATATAKE_ID = "dt-2026-001";
	private static final Instant TEST_START_TIME = Instant.from(OrbitTimeFormatter.parse("2026-01-13T09:23:45.637000"));
	private static final Duration TEST_DURATION = Duration.ofSeconds(10);
	private static final String TEST_PARAM_KEY = "key1";
	private static final String TEST_PARAM_VALUE = "value1";

	// Test query parameters
	private static final String START_TIME_FROM = "2026-01-01T00:00:00";
	private static final String START_TIME_TO = "2026-01-31T23:59:59";
	private static final Long RECORD_FROM = 0L;
	private static final Long RECORD_TO = 10L;
	private static final String[] ORDER_BY = { "id DESC" };
	private static final Long DOWNLINK_DB_ID_INVALID = 421L;

	
	/** A logger for this class */
	private static ProseoLogger logger = new ProseoLogger(DownlinkControllerTest.class);
	
	/** The datatake group controller under test */
	@Autowired
	private DownlinkControllerImpl dlci;

	/** Database interface */
	@Autowired
	private EntityManager em;

	/**
	 * Set up common test data for all tests
	 * 
	 * @throws java.lang.Exception
	 */
	@BeforeAll
	static void setUpBeforeClass() throws Exception {
		logger.trace(">>> Starting to create test data in the database");

		createTestMission(testMissionData);
		createTestMission(testMissionData2);
		createTestGroundStation();

		logger.trace("<<< Finished creating test data in database");
	}

	/**
	 * Cleanup database for next test class
	 * 
	 * @throws java.lang.Exception
	 */
	@AfterAll
	static void tearDownAfterClass() throws Exception {
		RepositoryService.getDatatakeRepository().deleteAll();
		RepositoryService.getDownlinkRepository().deleteAll();
		RepositoryService.getSpacecraftRepository().deleteAll();
		RepositoryService.getMissionRepository().deleteAll();
		RepositoryService.getGroundStationRepository().deleteAll();
	}

	/**
	 * @throws java.lang.Exception
	 */
	@BeforeEach
	void setUp() throws Exception {
	}

	/**
	 * @throws java.lang.Exception
	 */
	@AfterEach
	void tearDown() throws Exception {
	}

	/**
	 * Create a mission and spacecraft
	 * 
	 * @param missionData the mission data to use for the mission
	 */
	private static void createTestMission(String[] missionData) {
		
		logger.trace("... creating mission {}", missionData[0]);

		Mission mission = new Mission();
		mission.setCode(missionData[0]);
		mission.setName(missionData[1]);
		mission.getProcessingModes().add(missionData[2]);
		mission.getFileClasses().add(missionData[3]);
		mission.setProductFileTemplate(missionData[4]);
		mission = RepositoryService.getMissionRepository().save(mission);

		logger.trace("... adding spacecraft {}", TEST_SC_CODE);

		Spacecraft spacecraft = new Spacecraft();
		spacecraft.setCode(TEST_SC_CODE);
		spacecraft.setMission(mission);
		Payload payload = new Payload();
		payload.setName(TEST_PAYLOAD);
		spacecraft.getPayloads().add(payload);
		spacecraft = RepositoryService.getSpacecraftRepository().save(spacecraft);
		
		mission.getSpacecrafts().add(spacecraft);
		mission = RepositoryService.getMissionRepository().save(mission);

	}
	
	/**
	 * Create a (mission-independent) ground station
	 */
	private static void createTestGroundStation() {
		
		logger.trace("... creating ground station {}", TEST_GS_ID);
		
		GroundStation groundStation = new GroundStation();
		groundStation.setStationId(TEST_GS_ID);
		groundStation = RepositoryService.getGroundStationRepository().save(groundStation);
		
	}
	
	/**
	 * Create a downlink with the standard test downlink ID for the given mission
	 *
	 * @param missionCode the mission to create the downlink for
	 * @return the newly created downlink
	 */
	private Downlink createTestDownlink(String missionCode) {
		return createTestDownlink(missionCode, TEST_DOWNLINK_ID);
	}

	/**
	 * Create a downlink with the given downlink ID for the given mission
	 *
	 * @param missionCode the mission to create the downlink for
	 * @param downlinkId the downlink ID
	 * @return the newly created downlink
	 */
	private Downlink createTestDownlink(String missionCode, String downlinkId) {
		
		Spacecraft spacecraft = RepositoryService.getSpacecraftRepository().findByMissionAndCode(missionCode, TEST_SC_CODE);
		
		logger.trace("... creating downlink {}", downlinkId);
		
		Downlink downlink = new Downlink();
		downlink.setSpacecraft(spacecraft);
		downlink.setDownlinkId(downlinkId);
		downlink.getChannels().add(TEST_CHANNEL);
		
		logger.trace("... adding orbital passes");
		
		GroundStation groundStation = RepositoryService.getGroundStationRepository().findByStationId(TEST_GS_ID).get();
		
		OrbitalPass pass = new OrbitalPass();
		pass.setGroundStation(groundStation);
		pass.setAcquisitionStartTime(TEST_START_TIME.minusSeconds(5));
		pass.setAcquisitionStopTime(TEST_START_TIME.plus(TEST_DURATION).plusSeconds(5));
		pass.setDataStartTime(TEST_START_TIME);
		pass.setDataStopTime(TEST_START_TIME.plus(TEST_DURATION));
		downlink.getPasses().add(pass);

		downlink = RepositoryService.getDownlinkRepository().save(downlink);
		
		return downlink;
	}
	
	/**
	 * Link the given data segment to the given downlink (both sides of the association)
	 *
	 * @param downlink the downlink
	 * @param dataSegment the data segment to link
	 * @return the downlink after saving
	 */
	private Downlink linkTestDataSegment(Downlink downlink, DataSegment dataSegment) {
		dataSegment.setDownlink(downlink);
		downlink.getDataSegments().add(dataSegment);
		return RepositoryService.getDownlinkRepository().save(downlink);
	}

	/**
	 * Create a datatake for the given mission
	 * 
	 * @param missionCode the mission to create the datatake for
	 * @return the database ID of the newly created datatake
	 */
	private Datatake createTestDatatake(String missionCode) {

		Spacecraft spacecraft = RepositoryService.getSpacecraftRepository().findByMissionAndCode(missionCode, TEST_SC_CODE);

		logger.trace("... creating datatake {}", TEST_DATATAKE_ID);

		Datatake datatake = new Datatake();
		datatake.setDatatakeId(TEST_DATATAKE_ID);
		datatake.setSpacecraft(spacecraft);
		datatake.setPayload(spacecraft.getPayloads().get(0));
		datatake.setSensingStartTime(TEST_START_TIME);
		datatake.setDatatakeDuration(TEST_DURATION);
		Parameter dtParam = new Parameter().init(ParameterType.STRING, TEST_PARAM_VALUE);
		datatake.getParameters().put(TEST_PARAM_KEY, dtParam);
		
		datatake = RepositoryService.getDatatakeRepository().save(datatake);
		
		logger.trace("... adding data segments", TEST_DATATAKE_ID);

		DataSegment ds1 = new DataSegment();
		ds1.setSegmentNumber(1);
		ds1.setDatatake(datatake);
		ds1.setSensingStartTime(TEST_START_TIME.plusSeconds(TEST_DURATION.dividedBy(2).getSeconds()));
		ds1.setSegmentDuration(TEST_DURATION.dividedBy(2));
		em.persist(ds1);
		datatake.getDataSegments().add(ds1);

		datatake = RepositoryService.getDatatakeRepository().save(datatake);

		return datatake;
	}

	// ------------------------------------------------------------------
	// getDownlinks
	// ------------------------------------------------------------------

	@Nested
	@DisplayName("getDownlinks(...)")
	class GetDownlinksTests {
		
		/**
		 * Test method for {@link de.dlr.proseo.dtmgr.rest.DownlinkControllerImpl#getDownlinks(java.lang.String, java.lang.String, java.lang.String, java.lang.String, java.lang.String, java.lang.Long, java.lang.Long, java.lang.String[])}.
		 */
		@Test
		@DisplayName("get returns 200 OK with the downlink list from the manager")
		final void testGetDownlinks() {
			Downlink downlink = createTestDownlink(testMissionData[0]);
			
			ResponseEntity<List<RestDownlink>> response = dlci.getDownlinks(TEST_SC_CODE, TEST_GS_ID, TEST_DOWNLINK_ID,
					START_TIME_FROM, START_TIME_TO, RECORD_FROM, RECORD_TO, ORDER_BY);
	
			assertEquals(HttpStatus.OK, response.getStatusCode(), "Unexpected HTTP status code");
			assertTrue(response.hasBody(), "Response body missing");
			assertEquals(1, response.getBody().size(), "Unexpected number of downlinks returned");

			logger.log(GeneralMessage.UNIT_TEST_OK, "GetDownlinksTests.testGetDownlinks");
		}

		/**
		 * Test method for {@link de.dlr.proseo.dtmgr.rest.DownlinkControllerImpl#getDownlinks(java.lang.String, java.lang.String, java.lang.String, java.lang.String, java.lang.String, java.lang.Long, java.lang.Long, java.lang.String[])}.
		 */
		@Test
		@DisplayName("get passes null for all optional criteria when no filter is given")
		final void getPassesNullCriteriaToManager() {
			createTestDownlink(testMissionData[0]);
			
			ResponseEntity<List<RestDownlink>> response = dlci.getDownlinks(null, null, null, null, null, null, null, null);
	
			assertEquals(HttpStatus.OK, response.getStatusCode(), "Unexpected HTTP status code");
			assertTrue(response.hasBody(), "Response body missing");
			assertEquals(1, response.getBody().size(), "Unexpected number of downlinks returned");

			logger.log(GeneralMessage.UNIT_TEST_OK, "GetDownlinksTests.getPassesNullCriteriaToManager");
		}

		/**
		 * Test method for {@link de.dlr.proseo.dtmgr.rest.DownlinkControllerImpl#getDownlinks(java.lang.String, java.lang.String, java.lang.String, java.lang.String, java.lang.String, java.lang.Long, java.lang.Long, java.lang.String[])}.
		 */
		@Test
		@DisplayName("get returns 400 BAD_REQUEST with error headers on IllegalArgumentException")
		final void getReturnsBadRequestOnIllegalArgumentException() {
			createTestDownlink(testMissionData[0]);
			
			ResponseEntity<List<RestDownlink>> response = dlci.getDownlinks(TEST_SC_CODE, TEST_GS_ID, TEST_DOWNLINK_ID,
					START_TIME_TO, START_TIME_FROM, RECORD_FROM, RECORD_TO, ORDER_BY);
	
			assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode(), "Unexpected HTTP status code for bad record numbers");
			assertFalse(response.hasBody(), "Unexpected body returned");

			logger.log(GeneralMessage.UNIT_TEST_OK, "GetDownlinksTests.getReturnsBadRequestOnIllegalArgumentException");
		}

		/**
		 * Test method for {@link de.dlr.proseo.dtmgr.rest.DownlinkControllerImpl#getDownlinks(java.lang.String, java.lang.String, java.lang.String, java.lang.String, java.lang.String, java.lang.Long, java.lang.Long, java.lang.String[])}.
		 */
		@Test
		@DisplayName("get returns 404 NOT_FOUND with error headers on EntityNotFoundException")
		final void getReturnsNotFoundOnEntityNotFoundException() {
			createTestDownlink(testMissionData[0]);
			
			ResponseEntity<List<RestDownlink>> response = dlci.getDownlinks(TEST_SC_CODE, TEST_GS_ID, TEST_DOWNLINK_ID_INVALID,
					START_TIME_FROM, START_TIME_TO, RECORD_FROM, RECORD_TO, ORDER_BY);
	
			assertEquals(HttpStatus.NOT_FOUND, response.getStatusCode(), "Unexpected HTTP status code for bad record numbers");
			assertFalse(response.hasBody(), "Unexpected body returned");

			logger.log(GeneralMessage.UNIT_TEST_OK, "GetDownlinksTests.getReturnsNotFoundOnEntityNotFoundException");
		}

		/**
		 * Test method for {@link de.dlr.proseo.dtmgr.rest.DownlinkControllerImpl#getDownlinks(java.lang.String, java.lang.String, java.lang.String, java.lang.String, java.lang.String, java.lang.Long, java.lang.Long, java.lang.String[])}.
		 */
		@Test
		@DisplayName("get returns 400 BAD_REQUEST on invalid sort criteria")
		final void getReturnsBadRequestOnInvalidSortCriterion() {
			createTestDownlink(testMissionData[0]);

			// unknown attribute, invalid sort direction, too many tokens, attempted SQL injection
			String[][] invalidOrderBys = { { "unknownAttribute" }, { "id SIDEWAYS" }, { "id ASC extra" },
					{ "id; DROP TABLE downlink" } };

			for (String[] invalidOrderBy: invalidOrderBys) {
				ResponseEntity<List<RestDownlink>> response = dlci.getDownlinks(TEST_SC_CODE, TEST_GS_ID, TEST_DOWNLINK_ID,
						START_TIME_FROM, START_TIME_TO, RECORD_FROM, RECORD_TO, invalidOrderBy);

				assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode(), "Unexpected HTTP status code for " + invalidOrderBy[0]);
				assertFalse(response.hasBody(), "Unexpected body returned");
			}

			logger.log(GeneralMessage.UNIT_TEST_OK, "GetDownlinksTests.getReturnsBadRequestOnInvalidSortCriterion");
		}

	}
		
	// ------------------------------------------------------------------
	// createDownlinks
	// ------------------------------------------------------------------

	@Nested
	@DisplayName("createDownlinks(...)")
	class CreateDownlinksTests {
		
		/**
		 * Test method for {@link de.dlr.proseo.dtmgr.rest.DownlinkControllerImpl#createDownlink(de.dlr.proseo.dtmgr.rest.model.RestDownlink)}.
		 */
		@Test
		@DisplayName("create returns 201 CREATED with the new datatake group")
		final void testCreateDownlink() {
			
			RestDownlink restDownlink = new RestDownlink();
			restDownlink.setMissionCode(testMissionData[0]);
			restDownlink.setSpacecraftCode(TEST_SC_CODE);
			restDownlink.setDownlinkId(TEST_DOWNLINK_ID);
			
			RestGroundStation restGroundStation = new RestGroundStation();
			restGroundStation.setStationId(TEST_GS_ID);
			
			RestOrbitalPass restOrbitalPass = new RestOrbitalPass();
			restOrbitalPass.setGroundStation(restGroundStation);
			
			restDownlink.getPasses().add(restOrbitalPass);
			
			ResponseEntity<RestDownlink> response = dlci.createDownlink(restDownlink);
			
			assertEquals(HttpStatus.CREATED, response.getStatusCode(),  "Unexpected HTTP status code");
			assertTrue(response.hasBody(), "Response body missing");
			assertEquals(TEST_DOWNLINK_ID, response.getBody().getDownlinkId(), "Downlink ID mismatch");

			logger.log(GeneralMessage.UNIT_TEST_OK, "CreateDownlinksTests.testCreateDownlink");
		}

		/**
		 * Test method for {@link de.dlr.proseo.dtmgr.rest.DownlinkControllerImpl#createDownlink(de.dlr.proseo.dtmgr.rest.model.RestDownlink)}.
		 */
		@Test
		@DisplayName("create returns 400 BAD_REQUEST due to bad input data")
		final void createReturnsBadRequestOnInvalidInput() {
			
			RestDownlink restDownlink = new RestDownlink();
			restDownlink.setMissionCode(testMissionData[0]);
			restDownlink.setSpacecraftCode(TEST_SC_CODE);
			restDownlink.setDownlinkId(null);
			
			RestGroundStation restGroundStation = new RestGroundStation();
			restGroundStation.setStationId(TEST_GS_ID);
			
			RestOrbitalPass restOrbitalPass = new RestOrbitalPass();
			restOrbitalPass.setGroundStation(restGroundStation);
			
			restDownlink.getPasses().add(restOrbitalPass);
			
			ResponseEntity<RestDownlink> response = dlci.createDownlink(restDownlink);
			
			assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode(),  "Unexpected HTTP status code");
			assertFalse(response.hasBody(), "Unexpected body returned");

			logger.log(GeneralMessage.UNIT_TEST_OK, "CreateDownlinksTests.createReturnsBadRequestOnInvalidInput");
		}

		/**
		 * Test method for {@link de.dlr.proseo.dtmgr.rest.DownlinkControllerImpl#createDownlink(de.dlr.proseo.dtmgr.rest.model.RestDownlink)}.
		 */
		@Test
		@DisplayName("create returns 403 FORBIDDEN on cross-mission access")
		final void createReturnsForbiddenOnCrossMissionAccess() {
			
			RestDownlink restDownlink = new RestDownlink();
			restDownlink.setMissionCode(testMissionData2[0]);
			restDownlink.setSpacecraftCode(TEST_SC_CODE);
			restDownlink.setDownlinkId(TEST_DOWNLINK_ID);
			
			RestGroundStation restGroundStation = new RestGroundStation();
			restGroundStation.setStationId(TEST_GS_ID);
			
			RestOrbitalPass restOrbitalPass = new RestOrbitalPass();
			restOrbitalPass.setGroundStation(restGroundStation);
			
			restDownlink.getPasses().add(restOrbitalPass);
			
			ResponseEntity<RestDownlink> response = dlci.createDownlink(restDownlink);
			
			assertEquals(HttpStatus.FORBIDDEN, response.getStatusCode(),  "Unexpected HTTP status code");
			assertFalse(response.hasBody(), "Unexpected body returned");

			logger.log(GeneralMessage.UNIT_TEST_OK, "CreateDownlinksTests.createReturnsForbiddenOnCrossMissionAccess");
		}

		/**
		 * Test method for {@link de.dlr.proseo.dtmgr.rest.DownlinkControllerImpl#createDownlink(de.dlr.proseo.dtmgr.rest.model.RestDownlink)}.
		 */
		@Test
		@DisplayName("create returns 201 CREATED with the given data segments linked")
		final void testCreateDownlinkWithDataSegments() {
			Datatake datatake = createTestDatatake(testMissionData[0]);
			RestDataSegment restDataSegment = DatatakeUtil.toRestDatatake(datatake).getDataSegments().get(0);

			RestDownlink restDownlink = new RestDownlink();
			restDownlink.setMissionCode(testMissionData[0]);
			restDownlink.setSpacecraftCode(TEST_SC_CODE);
			restDownlink.setDownlinkId(TEST_DOWNLINK_ID);
			RestGroundStation restGroundStation = new RestGroundStation();
			restGroundStation.setStationId(TEST_GS_ID);
			RestOrbitalPass restOrbitalPass = new RestOrbitalPass();
			restOrbitalPass.setGroundStation(restGroundStation);
			restDownlink.getPasses().add(restOrbitalPass);
			restDownlink.getDataSegments().add(restDataSegment);

			ResponseEntity<RestDownlink> response = dlci.createDownlink(restDownlink);

			assertEquals(HttpStatus.CREATED, response.getStatusCode(), "Unexpected HTTP status code");
			assertTrue(response.hasBody(), "Response body missing");
			assertEquals(1, response.getBody().getDataSegments().size(), "Unexpected number of data segments");
			assertEquals(restDataSegment.getId(), response.getBody().getDataSegments().get(0).getId(), "Data segment mismatch");
			assertEquals(TEST_DOWNLINK_ID, response.getBody().getDataSegments().get(0).getDownlinkId(),
					"Downlink not set in data segment");

			logger.log(GeneralMessage.UNIT_TEST_OK, "CreateDownlinksTests.testCreateDownlinkWithDataSegments");
		}

		/**
		 * Test method for {@link de.dlr.proseo.dtmgr.rest.DownlinkControllerImpl#createDownlink(de.dlr.proseo.dtmgr.rest.model.RestDownlink)}.
		 */
		@Test
		@DisplayName("create returns 400 BAD_REQUEST on duplicate downlink ID")
		final void createReturnsBadRequestOnDuplicateDownlinkId() {
			createTestDownlink(testMissionData[0]);

			RestDownlink restDownlink = new RestDownlink();
			restDownlink.setMissionCode(testMissionData[0]);
			restDownlink.setSpacecraftCode(TEST_SC_CODE);
			restDownlink.setDownlinkId(TEST_DOWNLINK_ID);
			RestGroundStation restGroundStation = new RestGroundStation();
			restGroundStation.setStationId(TEST_GS_ID);
			RestOrbitalPass restOrbitalPass = new RestOrbitalPass();
			restOrbitalPass.setGroundStation(restGroundStation);
			restDownlink.getPasses().add(restOrbitalPass);

			ResponseEntity<RestDownlink> response = dlci.createDownlink(restDownlink);

			assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode(), "Unexpected HTTP status code");
			assertFalse(response.hasBody(), "Unexpected body returned");

			logger.log(GeneralMessage.UNIT_TEST_OK, "CreateDownlinksTests.createReturnsBadRequestOnDuplicateDownlinkId");
		}

		/**
		 * Test method for {@link de.dlr.proseo.dtmgr.rest.DownlinkControllerImpl#createDownlink(de.dlr.proseo.dtmgr.rest.model.RestDownlink)}.
		 */
		@Test
		@DisplayName("create returns 400 BAD_REQUEST on unknown ground station")
		final void createReturnsBadRequestOnUnknownGroundStation() {
			RestDownlink restDownlink = new RestDownlink();
			restDownlink.setMissionCode(testMissionData[0]);
			restDownlink.setSpacecraftCode(TEST_SC_CODE);
			restDownlink.setDownlinkId(TEST_DOWNLINK_ID);
			RestGroundStation restGroundStation = new RestGroundStation();
			restGroundStation.setStationId("GS-unknown");
			RestOrbitalPass restOrbitalPass = new RestOrbitalPass();
			restOrbitalPass.setGroundStation(restGroundStation);
			restDownlink.getPasses().add(restOrbitalPass);

			ResponseEntity<RestDownlink> response = dlci.createDownlink(restDownlink);

			assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode(), "Unexpected HTTP status code");
			assertFalse(response.hasBody(), "Unexpected body returned");

			logger.log(GeneralMessage.UNIT_TEST_OK, "CreateDownlinksTests.createReturnsBadRequestOnUnknownGroundStation");
		}

		/**
		 * Test method for {@link de.dlr.proseo.dtmgr.rest.DownlinkControllerImpl#createDownlink(de.dlr.proseo.dtmgr.rest.model.RestDownlink)}.
		 */
		@Test
		@DisplayName("create returns 400 BAD_REQUEST if a data segment belongs to another downlink")
		final void createReturnsBadRequestOnDataSegmentInOtherDownlink() {
			Downlink otherDownlink = createTestDownlink(testMissionData[0], TEST_DOWNLINK_ID_OTHER);
			Datatake datatake = createTestDatatake(testMissionData[0]);
			linkTestDataSegment(otherDownlink, datatake.getDataSegments().iterator().next());
			RestDataSegment restDataSegment = DatatakeUtil.toRestDatatake(datatake).getDataSegments().get(0);

			RestDownlink restDownlink = new RestDownlink();
			restDownlink.setMissionCode(testMissionData[0]);
			restDownlink.setSpacecraftCode(TEST_SC_CODE);
			restDownlink.setDownlinkId(TEST_DOWNLINK_ID);
			RestGroundStation restGroundStation = new RestGroundStation();
			restGroundStation.setStationId(TEST_GS_ID);
			RestOrbitalPass restOrbitalPass = new RestOrbitalPass();
			restOrbitalPass.setGroundStation(restGroundStation);
			restDownlink.getPasses().add(restOrbitalPass);
			restDownlink.getDataSegments().add(restDataSegment);

			ResponseEntity<RestDownlink> response = dlci.createDownlink(restDownlink);

			assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode(), "Unexpected HTTP status code");
			assertFalse(response.hasBody(), "Unexpected body returned");

			logger.log(GeneralMessage.UNIT_TEST_OK, "CreateDownlinksTests.createReturnsBadRequestOnDataSegmentInOtherDownlink");
		}

	}
		
	// ------------------------------------------------------------------
	// countDownlinks
	// ------------------------------------------------------------------

	@Nested
	@DisplayName("countDownlinks(...)")
	class CountDownlinksTests {
		
		/**
		 * Test method for {@link de.dlr.proseo.dtmgr.rest.DownlinkControllerImpl#countDownlinks(java.lang.String, java.lang.String, java.lang.String, java.lang.String, java.lang.String)}.
		 */
		@Test
		@DisplayName("count returns 200 OK with the number of datatake groups")
		final void testCountDownlinks() {
			createTestDownlink(testMissionData[0]);
			
			ResponseEntity<?> response = dlci.countDownlinks(TEST_SC_CODE, TEST_GS_ID, TEST_DOWNLINK_ID,
					START_TIME_FROM, START_TIME_TO);
	
			assertEquals(HttpStatus.OK, response.getStatusCode(), "Unexpected HTTP status code");
			assertTrue(response.hasBody(), "Response body missing");
			assertEquals("1", response.getBody().toString(), "Unexpected number of downlinks returned");

			logger.log(GeneralMessage.UNIT_TEST_OK, "GetDownlinksTests.testCountDownlinks");
		}

		/**
		 * Test method for {@link de.dlr.proseo.dtmgr.rest.DownlinkControllerImpl#countDownlinks(java.lang.String, java.lang.String, java.lang.String, java.lang.String, java.lang.String)}.
		 */
		@Test
		@DisplayName("count returns 404 NOT_FOUND due to invalid search criteria")
		final void countReturnsNotFoundOnInvalidInput() {
			createTestDownlink(testMissionData[0]);
			
			ResponseEntity<?> response = dlci.countDownlinks(TEST_SC_CODE, TEST_GS_ID, TEST_DOWNLINK_ID_INVALID,
					START_TIME_FROM, START_TIME_TO);
	
			assertEquals(HttpStatus.NOT_FOUND, response.getStatusCode(), "Unexpected HTTP status code");
			assertFalse(response.hasBody(), "Unexpected body returned");

			logger.log(GeneralMessage.UNIT_TEST_OK, "GetDownlinksTests.countReturnsNotFoundOnInvalidInput");
		}

		/**
		 * Test method for {@link de.dlr.proseo.dtmgr.rest.DownlinkControllerImpl#countDownlinks(java.lang.String, java.lang.String, java.lang.String, java.lang.String, java.lang.String)}.
		 */
		@Test
		@DisplayName("count returns 400 BAD_REQUEST on invalid start times")
		final void countReturnsBadRequestOnInvalidStartTimes() {
			createTestDownlink(testMissionData[0]);

			// wrong time interval selection
			ResponseEntity<?> response = dlci.countDownlinks(TEST_SC_CODE, TEST_GS_ID, TEST_DOWNLINK_ID,
					START_TIME_TO, START_TIME_FROM);

			assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode(), "Unexpected HTTP status code for bad start times");
			assertFalse(response.hasBody(), "Unexpected body returned");

			// unparseable start time
			response = dlci.countDownlinks(TEST_SC_CODE, TEST_GS_ID, TEST_DOWNLINK_ID, "not-a-time", START_TIME_TO);

			assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode(), "Unexpected HTTP status code for unparseable start time");
			assertFalse(response.hasBody(), "Unexpected body returned");

			logger.log(GeneralMessage.UNIT_TEST_OK, "CountDownlinksTests.countReturnsBadRequestOnInvalidStartTimes");
		}

	}
		
	// ------------------------------------------------------------------
	// getDownlinkById
	// ------------------------------------------------------------------

	@Nested
	@DisplayName("getDownlinkById(...)")
	class GetDownlinkByIdTests {
		
		/**
		 * Test method for {@link de.dlr.proseo.dtmgr.rest.DownlinkControllerImpl#getDownlinkById(java.lang.Long)}.
		 */
		@Test
		@DisplayName("getById returns 200 OK with the requested downlink")
		final void testGetDownlinkById() {
			Downlink downlink = createTestDownlink(testMissionData[0]);
			
			ResponseEntity<RestDownlink> response = dlci.getDownlinkById(downlink.getId());
	
			assertEquals(HttpStatus.OK, response.getStatusCode(), "Unexpected HTTP status code");
			assertTrue(response.hasBody(), "Response body missing");
			assertEquals(TEST_DOWNLINK_ID, response.getBody().getDownlinkId(), "Downlink ID mismatch");

			logger.log(GeneralMessage.UNIT_TEST_OK, "GetDownlinkByIdTests.testGetDownlinkById");
		}

		/**
		 * Test method for {@link de.dlr.proseo.dtmgr.rest.DownlinkControllerImpl#getDownlinkById(java.lang.Long)}.
		 */
		@Test
		@DisplayName("getById returns 404 NOT_FOUND due to invalid database ID")
		final void byidReturnsNotFoundOnInvalidId() {
			
			ResponseEntity<RestDownlink> response = dlci.getDownlinkById(DOWNLINK_DB_ID_INVALID);
	
			assertEquals(HttpStatus.NOT_FOUND, response.getStatusCode(),  "Unexpected HTTP status code");
			assertFalse(response.hasBody(), "Unexpected body returned");

			logger.log(GeneralMessage.UNIT_TEST_OK, "GetDownlinkByIdTests.byidReturnsNotFoundOnInvalidId");
		}

		/**
		 * Test method for {@link de.dlr.proseo.dtmgr.rest.DownlinkControllerImpl#getDownlinkById(java.lang.Long)}.
		 */
		@Test
		@DisplayName("getById returns 403 FORBIDDEN due to cross-mission access")
		final void byidReturnsForbiddenOnSecurityException() {
			Downlink downlink = createTestDownlink(testMissionData2[0]);
			
			ResponseEntity<RestDownlink> response = dlci.getDownlinkById(downlink.getId());
	
			assertEquals(HttpStatus.FORBIDDEN, response.getStatusCode(), "Unexpected HTTP status code");
			assertFalse(response.hasBody(), "Unexpected body returned");

			logger.log(GeneralMessage.UNIT_TEST_OK, "GetDownlinkByIdTests.byidReturnsForbiddenOnSecurityException");
		}

		/**
		 * Test method for {@link de.dlr.proseo.dtmgr.rest.DownlinkControllerImpl#getDownlinkById(java.lang.Long)}.
		 */
		@Test
		@DisplayName("getById returns 400 BAD_REQUEST on missing database ID")
		final void byidReturnsBadRequestOnMissingId() {
			ResponseEntity<RestDownlink> response = dlci.getDownlinkById(null);

			assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode(),  "Unexpected HTTP status code");
			assertFalse(response.hasBody(), "Unexpected body returned");

			logger.log(GeneralMessage.UNIT_TEST_OK, "GetDownlinkByIdTests.byidReturnsBadRequestOnMissingId");
		}

	}
		
	// ------------------------------------------------------------------
	// deleteDownlinkById
	// ------------------------------------------------------------------

	@Nested
	@DisplayName("deleteDownlinkById(...)")
	class DeleteDownlinkByIdTests {
		
		/**
		 * Test method for {@link de.dlr.proseo.dtmgr.rest.DownlinkControllerImpl#deleteDownlinkById(java.lang.Long)}.
		 */
		@Test
		@DisplayName("delete returns 204 NO_CONTENT with empty body")
		final void testDeleteDownlinkById() {
			Downlink downlink = createTestDownlink(testMissionData[0]);
			
			ResponseEntity<?> response = dlci.deleteDownlinkById(downlink.getId());
			
			assertEquals(HttpStatus.NO_CONTENT, response.getStatusCode(), "Unexpected HTTP status code");
			assertFalse(response.hasBody(), "Unexpected body returned");
			
			logger.log(GeneralMessage.UNIT_TEST_OK, "DeleteDownlinkByIdTests.testDeleteDownlinkById");
		}

		/**
		 * Test method for {@link de.dlr.proseo.dtmgr.rest.DownlinkControllerImpl#deleteDownlinkById(java.lang.Long)}.
		 */
		@Test
		@DisplayName("delete returns 404 NOT_FOUND on invalid database ID")
		final void deleteReturnsNotFoundOnInvalidInput() {
			
			ResponseEntity<?> response = dlci.deleteDownlinkById(DOWNLINK_DB_ID_INVALID);
			
			assertEquals(HttpStatus.NOT_FOUND, response.getStatusCode(),  "Unexpected HTTP status code");
			assertFalse(response.hasBody(), "Unexpected body returned");
			
			logger.log(GeneralMessage.UNIT_TEST_OK, "DeleteDownlinkByIdTests.deleteReturnsNotFoundOnInvalidInput");
		}

		/**
		 * Test method for {@link de.dlr.proseo.dtmgr.rest.DownlinkControllerImpl#deleteDownlinkById(java.lang.Long)}.
		 */
		@Test
		@DisplayName("delete returns 403 FORBIDDEN on cross-mission access")
		final void deleteReturnsForbiddenOnSecurityException() {
			Downlink downlink = createTestDownlink(testMissionData2[0]);
			
			ResponseEntity<?> response = dlci.deleteDownlinkById(downlink.getId());
			
			assertEquals(HttpStatus.FORBIDDEN, response.getStatusCode(),  "Unexpected HTTP status code");
			assertFalse(response.hasBody(), "Unexpected body returned");
			
			logger.log(GeneralMessage.UNIT_TEST_OK, "DeleteDownlinkByIdTests.deleteReturnsForbiddenOnSecurityException");
		}

		/**
		 * Test method for {@link de.dlr.proseo.dtmgr.rest.DownlinkControllerImpl#deleteDownlinkById(java.lang.Long)}.
		 */
		@Test
		@DisplayName("delete removes the data segments from the downlink without deleting them")
		final void deleteKeepsDataSegments() {
			Downlink downlink = createTestDownlink(testMissionData[0]);
			Datatake datatake = createTestDatatake(testMissionData[0]);
			DataSegment dataSegment = datatake.getDataSegments().iterator().next();
			downlink = linkTestDataSegment(downlink, dataSegment);

			ResponseEntity<?> response = dlci.deleteDownlinkById(downlink.getId());

			assertEquals(HttpStatus.NO_CONTENT, response.getStatusCode(), "Unexpected HTTP status code");

			Optional<Datatake> optDatatake = RepositoryService.getDatatakeRepository().findById(datatake.getId());
			assertTrue(optDatatake.isPresent(), "Datatake deleted");
			assertEquals(1, optDatatake.get().getDataSegments().size(), "Data segment deleted");
			assertNull(optDatatake.get().getDataSegments().iterator().next().getDownlink(),
					"Data segment still linked to downlink");

			logger.log(GeneralMessage.UNIT_TEST_OK, "DeleteDownlinkByIdTests.deleteKeepsDataSegments");
		}

		/**
		 * Test method for {@link de.dlr.proseo.dtmgr.rest.DownlinkControllerImpl#deleteDownlinkById(java.lang.Long)}.
		 */
		@Test
		@DisplayName("delete returns 400 BAD_REQUEST on missing database ID")
		final void deleteReturnsBadRequestOnMissingId() {
			ResponseEntity<?> response = dlci.deleteDownlinkById(null);

			assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode(),  "Unexpected HTTP status code");
			assertFalse(response.hasBody(), "Unexpected body returned");

			logger.log(GeneralMessage.UNIT_TEST_OK, "DeleteDownlinkByIdTests.deleteReturnsBadRequestOnMissingId");
		}

	}
		
	// ------------------------------------------------------------------
	// modifyDownlink
	// ------------------------------------------------------------------

	@Nested
	@DisplayName("modifyDownlink(...)")
	class ModifyDownlinkTests {
		
		/**
		 * Test method for {@link de.dlr.proseo.dtmgr.rest.DownlinkControllerImpl#modifyDownlink(java.lang.Long, de.dlr.proseo.dtmgr.rest.model.RestDownlink)}.
		 */
		@Test
		@DisplayName("modify returns 200 OK with the updated datatake")
		final void testModifyDownlink() {
			Downlink downlink = createTestDownlink(testMissionData[0]);
			
			ResponseEntity<RestDownlink> response = dlci.getDownlinkById(downlink.getId());
			
			assertEquals(HttpStatus.OK, response.getStatusCode(), "Unexpected HTTP status code");
			assertTrue(response.hasBody(), "Response body missing");
			
			RestDownlink restDownlink = response.getBody();
			restDownlink.setDownlinkId("something");
			
			response = dlci.modifyDownlink(restDownlink.getId(), restDownlink);
			
			assertEquals(HttpStatus.OK, response.getStatusCode(), "Unexpected HTTP status code");
			assertTrue(response.hasBody(), "Response body missing");
			assertEquals(restDownlink.getDownlinkId(), response.getBody().getDownlinkId(), "Downlink ID mismatch");
			
			logger.log(GeneralMessage.UNIT_TEST_OK, "ModifyDownlinkTests.testModifyDownlink");
		}

		/**
		 * Test method for {@link de.dlr.proseo.dtmgr.rest.DownlinkControllerImpl#modifyDownlink(java.lang.Long, de.dlr.proseo.dtmgr.rest.model.RestDownlink)}.
		 */
		@Test
		@DisplayName("modify returns 304 NOT MODIFIED on unchanged datatake")
		final void modifyReturnsNotModifiedOnUnchangedData() {
			Downlink downlink = createTestDownlink(testMissionData[0]);
			
			ResponseEntity<RestDownlink> response = dlci.getDownlinkById(downlink.getId());
			
			assertEquals(HttpStatus.OK, response.getStatusCode(), "Unexpected HTTP status code");
			assertTrue(response.hasBody(), "Response body missing");
			
			RestDownlink restDownlink = response.getBody();
			
			response = dlci.modifyDownlink(restDownlink.getId(), restDownlink);
			
			assertEquals(HttpStatus.NOT_MODIFIED, response.getStatusCode(), "Unexpected HTTP status code");
			assertFalse(response.hasBody(), "Unexpected body returned");
			
			logger.log(GeneralMessage.UNIT_TEST_OK, "ModifyDownlinkTests.modifyReturnsNotModifiedOnUnchangedData");
		}

		/**
		 * Test method for {@link de.dlr.proseo.dtmgr.rest.DownlinkControllerImpl#modifyDownlink(java.lang.Long, de.dlr.proseo.dtmgr.rest.model.RestDownlink)}.
		 */
		@Test
		@DisplayName("modify returns 400 BAD_REQUEST on unprocessable input")
		final void modifyReturnsBadRequestOnInvalidInput() {
			Downlink downlink = createTestDownlink(testMissionData[0]);
			
			ResponseEntity<RestDownlink> response = dlci.getDownlinkById(downlink.getId());
			
			assertEquals(HttpStatus.OK, response.getStatusCode(), "Unexpected HTTP status code");
			assertTrue(response.hasBody(), "Response body missing");
			
			RestDownlink restDownlink = response.getBody();
			restDownlink.setDownlinkId(null);
			
			response = dlci.modifyDownlink(restDownlink.getId(), restDownlink);
			
			assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode(), "Unexpected HTTP status code");
			assertFalse(response.hasBody(), "Unexpected body returned");
			
			logger.log(GeneralMessage.UNIT_TEST_OK, "ModifyDownlinkTests.modifyReturnsBadRequestOnInvalidInput");
		}

		/**
		 * Test method for {@link de.dlr.proseo.dtmgr.rest.DownlinkControllerImpl#modifyDownlink(java.lang.Long, de.dlr.proseo.dtmgr.rest.model.RestDownlink)}.
		 */
		@Test
		@DisplayName("modify returns 404 NOT_FOUND on invalid database ID")
		final void modifyReturnsNotFoundOnInvalidInput() {
			Downlink downlink = createTestDownlink(testMissionData[0]);
			
			ResponseEntity<RestDownlink> response = dlci.getDownlinkById(downlink.getId());
			
			assertEquals(HttpStatus.OK, response.getStatusCode(), "Unexpected HTTP status code");
			assertTrue(response.hasBody(), "Response body missing");
			
			RestDownlink restDownlink = response.getBody();
			restDownlink.setDownlinkId("something");
			
			response = dlci.modifyDownlink(DOWNLINK_DB_ID_INVALID, restDownlink);
			
			assertEquals(HttpStatus.NOT_FOUND, response.getStatusCode(), "Unexpected HTTP status code");
			assertFalse(response.hasBody(), "Unexpected body returned");
			
			logger.log(GeneralMessage.UNIT_TEST_OK, "ModifyDownlinkTests.modifyReturnsNotFoundOnInvalidInput");
		}

		/**
		 * Test method for {@link de.dlr.proseo.dtmgr.rest.DownlinkControllerImpl#modifyDownlink(java.lang.Long, de.dlr.proseo.dtmgr.rest.model.RestDownlink)}.
		 */
		@Test
		@DisplayName("modify returns 403 FORBIDDEN on cross-mission access")
		final void modifyReturnsForbiddenOnSecurityException() {
			Downlink downlink = createTestDownlink(testMissionData2[0]);
			
			RestDownlink restDownlink = DownlinkUtil.toRestDownlink(downlink);
			restDownlink.setDownlinkId("something");
			
			ResponseEntity<RestDownlink> response = dlci.modifyDownlink(restDownlink.getId(), restDownlink);
			
			assertEquals(HttpStatus.FORBIDDEN, response.getStatusCode(), "Unexpected HTTP status code");
			assertFalse(response.hasBody(), "Unexpected body returned");
			
			logger.log(GeneralMessage.UNIT_TEST_OK, "ModifyDownlinkTests.modifyReturnsForbiddenOnSecurityException");
		}

		/**
		 * Test method for {@link de.dlr.proseo.dtmgr.rest.DownlinkControllerImpl#modifyDownlink(java.lang.Long, de.dlr.proseo.dtmgr.rest.model.RestDownlink)}.
		 */
		@Test
		@DisplayName("modify returns 200 OK with the data segments linked as given")
		final void testModifyDownlinkDataSegments() {
			Downlink downlink = createTestDownlink(testMissionData[0]);
			Datatake datatake = createTestDatatake(testMissionData[0]);
			RestDataSegment restDataSegment = DatatakeUtil.toRestDatatake(datatake).getDataSegments().get(0);

			ResponseEntity<RestDownlink> response = dlci.getDownlinkById(downlink.getId());

			assertEquals(HttpStatus.OK, response.getStatusCode(), "Unexpected HTTP status code");
			assertTrue(response.hasBody(), "Response body missing");

			RestDownlink restDownlink = response.getBody();
			restDownlink.getDataSegments().add(restDataSegment);

			response = dlci.modifyDownlink(restDownlink.getId(), restDownlink);

			assertEquals(HttpStatus.OK, response.getStatusCode(), "Unexpected HTTP status code");
			assertTrue(response.hasBody(), "Response body missing");
			assertEquals(1, response.getBody().getDataSegments().size(), "Unexpected number of data segments");
			assertEquals(restDataSegment.getId(), response.getBody().getDataSegments().get(0).getId(), "Data segment mismatch");

			logger.log(GeneralMessage.UNIT_TEST_OK, "ModifyDownlinkTests.testModifyDownlinkDataSegments");
		}

		/**
		 * Test method for {@link de.dlr.proseo.dtmgr.rest.DownlinkControllerImpl#modifyDownlink(java.lang.Long, de.dlr.proseo.dtmgr.rest.model.RestDownlink)}.
		 */
		@Test
		@DisplayName("modify returns 409 CONFLICT on concurrent modification")
		final void modifyReturnsConflictOnVersionMismatch() {
			Downlink downlink = createTestDownlink(testMissionData[0]);

			ResponseEntity<RestDownlink> response = dlci.getDownlinkById(downlink.getId());

			assertEquals(HttpStatus.OK, response.getStatusCode(), "Unexpected HTTP status code");
			assertTrue(response.hasBody(), "Response body missing");

			RestDownlink restDownlink = response.getBody();
			restDownlink.setDownlinkId("something");
			restDownlink.setVersion(restDownlink.getVersion() + 1);

			response = dlci.modifyDownlink(restDownlink.getId(), restDownlink);

			assertEquals(HttpStatus.CONFLICT, response.getStatusCode(), "Unexpected HTTP status code");
			assertFalse(response.hasBody(), "Unexpected body returned");

			logger.log(GeneralMessage.UNIT_TEST_OK, "ModifyDownlinkTests.modifyReturnsConflictOnVersionMismatch");
		}

		/**
		 * Test method for {@link de.dlr.proseo.dtmgr.rest.DownlinkControllerImpl#modifyDownlink(java.lang.Long, de.dlr.proseo.dtmgr.rest.model.RestDownlink)}.
		 */
		@Test
		@DisplayName("modify returns 400 BAD_REQUEST on changed spacecraft")
		final void modifyReturnsBadRequestOnChangedSpacecraft() {
			Downlink downlink = createTestDownlink(testMissionData[0]);

			ResponseEntity<RestDownlink> response = dlci.getDownlinkById(downlink.getId());

			assertEquals(HttpStatus.OK, response.getStatusCode(), "Unexpected HTTP status code");
			assertTrue(response.hasBody(), "Response body missing");

			RestDownlink restDownlink = response.getBody();
			restDownlink.setSpacecraftCode("OTHER");

			response = dlci.modifyDownlink(restDownlink.getId(), restDownlink);

			assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode(), "Unexpected HTTP status code");
			assertFalse(response.hasBody(), "Unexpected body returned");

			logger.log(GeneralMessage.UNIT_TEST_OK, "ModifyDownlinkTests.modifyReturnsBadRequestOnChangedSpacecraft");
		}

		/**
		 * Test method for {@link de.dlr.proseo.dtmgr.rest.DownlinkControllerImpl#modifyDownlink(java.lang.Long, de.dlr.proseo.dtmgr.rest.model.RestDownlink)}.
		 */
		@Test
		@DisplayName("modify returns 400 BAD_REQUEST on duplicate downlink ID")
		final void modifyReturnsBadRequestOnDuplicateDownlinkId() {
			Downlink downlink = createTestDownlink(testMissionData[0]);
			createTestDownlink(testMissionData[0], TEST_DOWNLINK_ID_OTHER);

			ResponseEntity<RestDownlink> response = dlci.getDownlinkById(downlink.getId());

			assertEquals(HttpStatus.OK, response.getStatusCode(), "Unexpected HTTP status code");
			assertTrue(response.hasBody(), "Response body missing");

			RestDownlink restDownlink = response.getBody();
			restDownlink.setDownlinkId(TEST_DOWNLINK_ID_OTHER);

			response = dlci.modifyDownlink(restDownlink.getId(), restDownlink);

			assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode(), "Unexpected HTTP status code");
			assertFalse(response.hasBody(), "Unexpected body returned");

			logger.log(GeneralMessage.UNIT_TEST_OK, "ModifyDownlinkTests.modifyReturnsBadRequestOnDuplicateDownlinkId");
		}

	}
		
	// ------------------------------------------------------------------
	// addDatasegment
	// ------------------------------------------------------------------

	@Nested
	@DisplayName("addDatasegment(...)")
	class AddDatasegmentTests {
		
		/**
		 * Test method for {@link de.dlr.proseo.dtmgr.rest.DownlinkControllerImpl#addDataSegment(java.lang.Long, java.lang.String, java.lang.String, java.lang.String, java.lang.Long)}.
		 */
		@Test
		@DisplayName("add returns 200 OK with the changed downlink")
		final void testAddDataSegment() {
			Downlink downlink = createTestDownlink(testMissionData[0]);
			Datatake datatake = createTestDatatake(testMissionData[0]);
			
			RestDatatake restDatatake = DatatakeUtil.toRestDatatake(datatake);
			RestDataSegment restDataSegment = restDatatake.getDataSegments().get(0);
			
			ResponseEntity<RestDownlink> response = dlci.addDataSegment(downlink.getId(), restDataSegment.getSpacecraftCode(), 
					restDataSegment.getPayloadName(), restDataSegment.getDatatakeId(), restDataSegment.getSegmentNumber());
			
			assertEquals(HttpStatus.OK, response.getStatusCode(), "Unexpected HTTP status code");
			assertTrue(response.hasBody(), "Response body missing");
			assertEquals(TEST_DOWNLINK_ID, response.getBody().getDownlinkId(), "Downlink ID mismatch");
			assertEquals(1, response.getBody().getDataSegments().size(), "Unexpected number of data segments");
			assertEquals(TEST_DATATAKE_ID, response.getBody().getDataSegments().get(0).getDatatakeId(), "Datatake ID mismatch");
			
			logger.log(GeneralMessage.UNIT_TEST_OK, "AddDatasegmentTests.testAddDataSegment");
		}

		/**
		 * Test method for {@link de.dlr.proseo.dtmgr.rest.DownlinkControllerImpl#addDataSegment(java.lang.Long, java.lang.String, java.lang.String, java.lang.String, java.lang.Long)}.
		 */
		@Test
		@DisplayName("add returns 404 NOT_FOUND on invalid database ID")
		final void addReturnsNotFoundOnInvalidInput() {
			Downlink downlink = createTestDownlink(testMissionData[0]);
			Datatake datatake = createTestDatatake(testMissionData[0]);
			
			RestDatatake restDatatake = DatatakeUtil.toRestDatatake(datatake);
			RestDataSegment restDataSegment = restDatatake.getDataSegments().get(0);
			
			ResponseEntity<RestDownlink> response = dlci.addDataSegment(DOWNLINK_DB_ID_INVALID, restDataSegment.getSpacecraftCode(), 
					restDataSegment.getPayloadName(), restDataSegment.getDatatakeId(), restDataSegment.getSegmentNumber());
			
			assertEquals(HttpStatus.NOT_FOUND, response.getStatusCode(),  "Unexpected HTTP status code");
			assertFalse(response.hasBody(), "Unexpected body returned");
			
			logger.log(GeneralMessage.UNIT_TEST_OK, "AddDatasegmentTests.addReturnsNotFoundOnInvalidInput");
		}

		/**
		 * Test method for {@link de.dlr.proseo.dtmgr.rest.DownlinkControllerImpl#addDataSegment(java.lang.Long, java.lang.String, java.lang.String, java.lang.String, java.lang.Long)}.
		 */
		@Test
		@DisplayName("add returns 403 FORBIDDEN on cross-mission access")
		final void addReturnsForbiddenOnSecurityException() {
			Downlink downlink = createTestDownlink(testMissionData2[0]);
			Datatake datatake = createTestDatatake(testMissionData2[0]);
			
			RestDatatake restDatatake = DatatakeUtil.toRestDatatake(datatake);
			RestDataSegment restDataSegment = restDatatake.getDataSegments().get(0);
			
			ResponseEntity<RestDownlink> response = dlci.addDataSegment(downlink.getId(), restDataSegment.getSpacecraftCode(), 
					restDataSegment.getPayloadName(), restDataSegment.getDatatakeId(), restDataSegment.getSegmentNumber());
			
			assertEquals(HttpStatus.FORBIDDEN, response.getStatusCode(), "Unexpected HTTP status code");
			assertFalse(response.hasBody(), "Unexpected body returned");
			
			logger.log(GeneralMessage.UNIT_TEST_OK, "AddDatasegmentTests.addReturnsForbiddenOnSecurityException");
		}

		/**
		 * Test method for {@link de.dlr.proseo.dtmgr.rest.DownlinkControllerImpl#addDataSegment(java.lang.Long, java.lang.String, java.lang.String, java.lang.String, java.lang.Long)}.
		 */
		@Test
		@DisplayName("add returns 304 NOT_MODIFIED if the downlink already contains the data segment")
		final void addReturnsNotModifiedOnExistingDataSegment() {
			Downlink downlink = createTestDownlink(testMissionData[0]);
			Datatake datatake = createTestDatatake(testMissionData[0]);
			RestDataSegment restDataSegment = DatatakeUtil.toRestDatatake(datatake).getDataSegments().get(0);
			linkTestDataSegment(downlink, datatake.getDataSegments().iterator().next());

			ResponseEntity<RestDownlink> response = dlci.addDataSegment(downlink.getId(), restDataSegment.getSpacecraftCode(),
					restDataSegment.getPayloadName(), restDataSegment.getDatatakeId(), restDataSegment.getSegmentNumber());

			assertEquals(HttpStatus.NOT_MODIFIED, response.getStatusCode(), "Unexpected HTTP status code");
			assertFalse(response.hasBody(), "Unexpected body returned");

			logger.log(GeneralMessage.UNIT_TEST_OK, "AddDatasegmentTests.addReturnsNotModifiedOnExistingDataSegment");
		}

		/**
		 * Test method for {@link de.dlr.proseo.dtmgr.rest.DownlinkControllerImpl#addDataSegment(java.lang.Long, java.lang.String, java.lang.String, java.lang.String, java.lang.Long)}.
		 */
		@Test
		@DisplayName("add returns 404 NOT_FOUND on unknown data segment")
		final void addReturnsNotFoundOnUnknownDataSegment() {
			Downlink downlink = createTestDownlink(testMissionData[0]);
			Datatake datatake = createTestDatatake(testMissionData[0]);
			RestDataSegment restDataSegment = DatatakeUtil.toRestDatatake(datatake).getDataSegments().get(0);

			ResponseEntity<RestDownlink> response = dlci.addDataSegment(downlink.getId(), restDataSegment.getSpacecraftCode(),
					restDataSegment.getPayloadName(), restDataSegment.getDatatakeId(), 99L);

			assertEquals(HttpStatus.NOT_FOUND, response.getStatusCode(), "Unexpected HTTP status code");
			assertFalse(response.hasBody(), "Unexpected body returned");

			logger.log(GeneralMessage.UNIT_TEST_OK, "AddDatasegmentTests.addReturnsNotFoundOnUnknownDataSegment");
		}

		/**
		 * Test method for {@link de.dlr.proseo.dtmgr.rest.DownlinkControllerImpl#addDataSegment(java.lang.Long, java.lang.String, java.lang.String, java.lang.String, java.lang.Long)}.
		 */
		@Test
		@DisplayName("add returns 400 BAD_REQUEST if the data segment belongs to another downlink")
		final void addReturnsBadRequestOnDataSegmentInOtherDownlink() {
			Downlink downlink = createTestDownlink(testMissionData[0]);
			Downlink otherDownlink = createTestDownlink(testMissionData[0], TEST_DOWNLINK_ID_OTHER);
			Datatake datatake = createTestDatatake(testMissionData[0]);
			RestDataSegment restDataSegment = DatatakeUtil.toRestDatatake(datatake).getDataSegments().get(0);
			linkTestDataSegment(otherDownlink, datatake.getDataSegments().iterator().next());

			ResponseEntity<RestDownlink> response = dlci.addDataSegment(downlink.getId(), restDataSegment.getSpacecraftCode(),
					restDataSegment.getPayloadName(), restDataSegment.getDatatakeId(), restDataSegment.getSegmentNumber());

			assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode(), "Unexpected HTTP status code");
			assertFalse(response.hasBody(), "Unexpected body returned");

			logger.log(GeneralMessage.UNIT_TEST_OK, "AddDatasegmentTests.addReturnsBadRequestOnDataSegmentInOtherDownlink");
		}

		/**
		 * Test method for {@link de.dlr.proseo.dtmgr.rest.DownlinkControllerImpl#addDataSegment(java.lang.Long, java.lang.String, java.lang.String, java.lang.String, java.lang.Long)}.
		 */
		@Test
		@DisplayName("add returns 400 BAD_REQUEST on missing segment number")
		final void addReturnsBadRequestOnMissingSegmentNumber() {
			Downlink downlink = createTestDownlink(testMissionData[0]);
			Datatake datatake = createTestDatatake(testMissionData[0]);
			RestDataSegment restDataSegment = DatatakeUtil.toRestDatatake(datatake).getDataSegments().get(0);

			ResponseEntity<RestDownlink> response = dlci.addDataSegment(downlink.getId(), restDataSegment.getSpacecraftCode(),
					restDataSegment.getPayloadName(), restDataSegment.getDatatakeId(), null);

			assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode(), "Unexpected HTTP status code");
			assertFalse(response.hasBody(), "Unexpected body returned");

			logger.log(GeneralMessage.UNIT_TEST_OK, "AddDatasegmentTests.addReturnsBadRequestOnMissingSegmentNumber");
		}

	}
		
	// ------------------------------------------------------------------
	// removeDatasegment
	// ------------------------------------------------------------------

	@Nested
	@DisplayName("removeDatasegment(...)")
	class RemoveDatasegmentTests {
		
		/**
		 * Test method for {@link de.dlr.proseo.dtmgr.rest.DownlinkControllerImpl#removeDataSegment(java.lang.Long, java.lang.String, java.lang.Long)}.
		 */
		@Test
		@DisplayName("remove returns 200 OK with changed downlink")
		final void testRemoveDataSegment() {
			Downlink downlink = createTestDownlink(testMissionData[0]);
			Datatake datatake = createTestDatatake(testMissionData[0]);
			
			RestDatatake restDatatake = DatatakeUtil.toRestDatatake(datatake);
			RestDataSegment restDataSegment = restDatatake.getDataSegments().get(0);
			
			ResponseEntity<RestDownlink> response = dlci.addDataSegment(downlink.getId(), restDataSegment.getSpacecraftCode(), 
					restDataSegment.getPayloadName(), restDataSegment.getDatatakeId(), restDataSegment.getSegmentNumber());
			
			assertEquals(HttpStatus.OK, response.getStatusCode(), "Unexpected HTTP status code");
			assertTrue(response.hasBody(), "Response body missing");
			assertEquals(1, response.getBody().getDataSegments().size(), "Unexpected number of data segments");

			response = dlci.removeDataSegment(restDataSegment.getId(), downlink.getId());
			
			assertEquals(HttpStatus.OK, response.getStatusCode(), "Unexpected HTTP status code");
			assertTrue(response.hasBody(), "Response body missing");
			assertEquals(0, response.getBody().getDataSegments().size(), "Unexpected number of data segments");

			logger.log(GeneralMessage.UNIT_TEST_OK, "RemoveDatasegmentTests.testRemoveDataSegment");
		}

		/**
		 * Test method for {@link de.dlr.proseo.dtmgr.rest.DownlinkControllerImpl#removeDataSegment(java.lang.Long, java.lang.String, java.lang.Long)}.
		 */
		@Test
		@DisplayName("remove returns 404 NOT_FOUND on invalid database ID")
		final void removeReturnsNotFoundOnInvalidInput() {
			Downlink downlink = createTestDownlink(testMissionData[0]);
			Datatake datatake = createTestDatatake(testMissionData[0]);
			
			RestDatatake restDatatake = DatatakeUtil.toRestDatatake(datatake);
			RestDataSegment restDataSegment = restDatatake.getDataSegments().get(0);
			
			ResponseEntity<RestDownlink> response = dlci.addDataSegment(downlink.getId(), restDataSegment.getSpacecraftCode(), 
					restDataSegment.getPayloadName(), restDataSegment.getDatatakeId(), restDataSegment.getSegmentNumber());
			
			assertEquals(HttpStatus.OK, response.getStatusCode(), "Unexpected HTTP status code");
			assertTrue(response.hasBody(), "Response body missing");
			assertEquals(1, response.getBody().getDataSegments().size(), "Unexpected number of data segments");

			response = dlci.removeDataSegment(restDataSegment.getId(), DOWNLINK_DB_ID_INVALID);
			
			assertEquals(HttpStatus.NOT_FOUND, response.getStatusCode(),  "Unexpected HTTP status code");
			assertFalse(response.hasBody(), "Unexpected body returned");

			logger.log(GeneralMessage.UNIT_TEST_OK, "RemoveDatasegmentTests.removeReturnsNotFoundOnInvalidInput");
		}

		/**
		 * Test method for {@link de.dlr.proseo.dtmgr.rest.DownlinkControllerImpl#removeDataSegment(java.lang.Long, java.lang.String, java.lang.Long)}.
		 */
		@Test
		@DisplayName("remove returns 403 FORBIDDEN on cross-mission access")
		final void removeReturnsForbiddenOnSecurityException() {
			Downlink downlink = createTestDownlink(testMissionData2[0]);
			Datatake datatake = createTestDatatake(testMissionData2[0]);
			DataSegment dataSegment = datatake.getDataSegments().iterator().next();

			downlink = linkTestDataSegment(downlink, dataSegment);

			ResponseEntity<RestDownlink> response = dlci.removeDataSegment(dataSegment.getId(), downlink.getId());
			
			assertEquals(HttpStatus.FORBIDDEN, response.getStatusCode(),  "Unexpected HTTP status code");
			assertFalse(response.hasBody(), "Unexpected body returned");

			logger.log(GeneralMessage.UNIT_TEST_OK, "RemoveDatasegmentTests.removeReturnsForbiddenOnSecurityException");
		}

		/**
		 * Test method for {@link de.dlr.proseo.dtmgr.rest.DownlinkControllerImpl#removeDataSegment(java.lang.Long, java.lang.Long)}.
		 */
		@Test
		@DisplayName("remove returns 404 NOT_FOUND if the data segment does not belong to the downlink")
		final void removeReturnsNotFoundOnDataSegmentNotInDownlink() {
			Downlink downlink = createTestDownlink(testMissionData[0]);
			Datatake datatake = createTestDatatake(testMissionData[0]);
			DataSegment dataSegment = datatake.getDataSegments().iterator().next();

			ResponseEntity<RestDownlink> response = dlci.removeDataSegment(dataSegment.getId(), downlink.getId());

			assertEquals(HttpStatus.NOT_FOUND, response.getStatusCode(),  "Unexpected HTTP status code");
			assertFalse(response.hasBody(), "Unexpected body returned");

			logger.log(GeneralMessage.UNIT_TEST_OK, "RemoveDatasegmentTests.removeReturnsNotFoundOnDataSegmentNotInDownlink");
		}

		/**
		 * Test method for {@link de.dlr.proseo.dtmgr.rest.DownlinkControllerImpl#removeDataSegment(java.lang.Long, java.lang.Long)}.
		 */
		@Test
		@DisplayName("remove returns 400 BAD_REQUEST on missing data segment database ID")
		final void removeReturnsBadRequestOnMissingDataSegmentId() {
			Downlink downlink = createTestDownlink(testMissionData[0]);

			ResponseEntity<RestDownlink> response = dlci.removeDataSegment(null, downlink.getId());

			assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode(),  "Unexpected HTTP status code");
			assertFalse(response.hasBody(), "Unexpected body returned");

			logger.log(GeneralMessage.UNIT_TEST_OK, "RemoveDatasegmentTests.removeReturnsBadRequestOnMissingDataSegmentId");
		}

	}
		
}
