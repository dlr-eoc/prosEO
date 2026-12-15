/**
 * DtgroupControllerTest.java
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
import de.dlr.proseo.dtmgr.rest.model.RestDatatake;
import de.dlr.proseo.dtmgr.rest.model.RestDatatakeGroup;
import de.dlr.proseo.logging.logger.ProseoLogger;
import de.dlr.proseo.logging.messages.GeneralMessage;
import de.dlr.proseo.model.DataSegment;
import de.dlr.proseo.model.Datatake;
import de.dlr.proseo.model.DatatakeGroup;
import de.dlr.proseo.model.Mission;
import de.dlr.proseo.model.Parameter;
import de.dlr.proseo.model.Payload;
import de.dlr.proseo.model.Spacecraft;
import de.dlr.proseo.model.enums.ParameterType;
import de.dlr.proseo.model.service.RepositoryService;
import de.dlr.proseo.model.util.OrbitTimeFormatter;
import jakarta.persistence.EntityManager;

/**
 * Testing the service methods required to add, modify and delete datatake groups
 * in the prosEO database
 * 
 * @author Dr. Thomas Bassler
 */
@SpringBootTest(classes = DatatakeManagerApplication.class)
@WithMockUser(username = "UTM-testuser", roles = {})
@Transactional
@TestInstance(Lifecycle.PER_CLASS)
@DisplayName("DtgroupControllerTest")
class DtgroupControllerTest {

	// Test data
	private static String[] testMissionData =
			// code, name, processing_mode, file_class, product_file_template
		{ "UTM", "ABCD Testing", "NRTI", "OPER", "test_file_temp" };
	private static String[] testMissionData2 =
			// code, name, processing_mode, file_class, product_file_template
		{ "XYZ", "XYZ Testing", "NTC", "TEST", "test_file_temp" };

	private static final String TEST_SC_CODE = "PROSEO";
	private static final String TEST_PAYLOAD = "payloadX";
	private static final String TEST_DTGROUP_ID = "dg-2026-001";
	private static final String TEST_DTGROUP_ID_INVALID = "dg-2026-002";
	private static final String TEST_DTGROUP_ID_OTHER = "dg-2026-003";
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
	private static final Long DTGROUP_DB_ID_INVALID = 421L;

	
	/** A logger for this class */
	private static ProseoLogger logger = new ProseoLogger(DtgroupControllerTest.class);
	
	/** The datatake group controller under test */
	@Autowired
	private DtgroupControllerImpl dgci;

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
		RepositoryService.getDatatakeGroupRepository().deleteAll();
		RepositoryService.getSpacecraftRepository().deleteAll();
		RepositoryService.getMissionRepository().deleteAll();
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
	 * Create a datatake group with the standard test identifier for the given mission
	 * 
	 * @param missionCode the mission to create the datatake group for
	 * @return the newly created datatake group
	 */
	private DatatakeGroup createTestDtGroup(String missionCode) {
		return createTestDtGroup(missionCode, TEST_DTGROUP_ID);
	}

	/**
	 * Create a datatake group with the given identifier for the given mission
	 *
	 * @param missionCode the mission to create the datatake group for
	 * @param dtGroupIdentifier the identifier of the datatake group
	 * @return the newly created datatake group
	 */
	private DatatakeGroup createTestDtGroup(String missionCode, String dtGroupIdentifier) {
		
		Mission misson = RepositoryService.getMissionRepository().findByCode(missionCode);
		
		logger.trace("... creating datatake group {}", dtGroupIdentifier);

		DatatakeGroup dtGroup = new DatatakeGroup();
		dtGroup.setMission(misson);
		dtGroup.setDtGroupIdentifier(dtGroupIdentifier);
		
		dtGroup = RepositoryService.getDatatakeGroupRepository().save(dtGroup);
		
		return dtGroup;		
	}
	
	/**
	 * Create a datatake for the given mission and datatake group
	 * 
	 * @param missionCode the mission to create the datatake for
	 * @param dtGroup the datatake group to add the datatake to (optional)
	 * @return the database ID of the newly created datatake
	 */
	private long createTestDatatake(String missionCode, DatatakeGroup dtGroup) {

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
		
		if (null != dtGroup) {
			datatake.setDatatakeGroup(dtGroup);
		}
		
		datatake = RepositoryService.getDatatakeRepository().save(datatake);
		
		if (null != dtGroup) {
			dtGroup.getDatatakes().add(datatake);
			dtGroup = RepositoryService.getDatatakeGroupRepository().save(dtGroup);
		}

		logger.trace("... adding data segments", TEST_DATATAKE_ID);

		DataSegment ds1 = new DataSegment();
		ds1.setSegmentNumber(1);
		ds1.setDatatake(datatake);
		ds1.setSensingStartTime(TEST_START_TIME.plusSeconds(TEST_DURATION.dividedBy(2).getSeconds()));
		ds1.setSegmentDuration(TEST_DURATION.dividedBy(2));
		em.persist(ds1);
		datatake.getDataSegments().add(ds1);

		datatake = RepositoryService.getDatatakeRepository().save(datatake);

		return datatake.getId();
	}

	// ------------------------------------------------------------------
	// getDatatakeGroups
	// ------------------------------------------------------------------

	@Nested
	@DisplayName("getDatatakeGroups(...)")
	class GetDatatakeGroupsTests {
		
		/**
		 * Test method for {@link de.dlr.proseo.dtmgr.rest.DtgroupController#getDatatakeGroups(java.lang.String, java.lang.String, java.lang.String, java.lang.Long, java.lang.Long, java.lang.String[])}.
		 */
		@Test
		@DisplayName("get returns 200 OK with the datatake group list from the manager")
		final void testGetDatatakeGroups() {
			DatatakeGroup dtGroup = createTestDtGroup(testMissionData[0]);
			createTestDatatake(testMissionData[0], dtGroup);
			
			ResponseEntity<List<RestDatatakeGroup>> response = dgci.getDatatakeGroups(TEST_DTGROUP_ID, START_TIME_FROM, START_TIME_TO,
							RECORD_FROM, RECORD_TO, ORDER_BY);
			
			assertEquals(HttpStatus.OK, response.getStatusCode(), "Unexpected HTTP status code");
			assertTrue(response.hasBody(), "Response body missing");
			assertEquals(1, response.getBody().size(), "Unexpected number of datatake groups returned");
			
			logger.log(GeneralMessage.UNIT_TEST_OK, "GetDatatakeGroupsTests.testGetDatatakeGroups");
		}

		/**
		 * Test method for {@link de.dlr.proseo.dtmgr.rest.DtgroupController#getDatatakeGroups(java.lang.String, java.lang.String, java.lang.String, java.lang.Long, java.lang.Long, java.lang.String[])}.
		 */
		@Test
		@DisplayName("get passes null for all optional criteria when no filter is given")
		final void getPassesNullCriteriaToManager() {
			DatatakeGroup dtGroup = createTestDtGroup(testMissionData[0]);
			createTestDatatake(testMissionData[0], dtGroup);
			
			ResponseEntity<List<RestDatatakeGroup>> response = dgci.getDatatakeGroups(null, null, null, null, null, null);
			
			assertEquals(HttpStatus.OK, response.getStatusCode(), "Unexpected HTTP status code");
			assertTrue(response.hasBody(), "Response body missing");
			assertEquals(1, response.getBody().size(), "Unexpected number of datatake groups returned");
			
			logger.log(GeneralMessage.UNIT_TEST_OK, "GetDatatakeGroupsTests.getPassesNullCriteriaToManager");
		}

		/**
		 * Test method for {@link de.dlr.proseo.dtmgr.rest.DtgroupController#getDatatakeGroups(java.lang.String, java.lang.String, java.lang.String, java.lang.Long, java.lang.Long, java.lang.String[])}.
		 */
		@Test
		@DisplayName("get returns 400 BAD_REQUEST with error headers on IllegalArgumentException")
		final void getReturnsBadRequestOnIllegalArgumentException() {
			DatatakeGroup dtGroup = createTestDtGroup(testMissionData[0]);
			createTestDatatake(testMissionData[0], dtGroup);
			
			// wrong time interval selection
			ResponseEntity<List<RestDatatakeGroup>> response = dgci.getDatatakeGroups(TEST_DTGROUP_ID, START_TIME_TO, START_TIME_FROM,
					RECORD_FROM, RECORD_TO, ORDER_BY);
			
			assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode(), "Unexpected HTTP status code for bad start times");

			// wrong record number selection
			response = dgci.getDatatakeGroups(TEST_DTGROUP_ID, START_TIME_FROM, START_TIME_TO,
					RECORD_TO, RECORD_FROM, ORDER_BY);
			
			assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode(), "Unexpected HTTP status code for bad record numbers");
			assertFalse(response.hasBody(), "Unexpected body returned");
			
			logger.log(GeneralMessage.UNIT_TEST_OK, "GetDatatakeGroupsTests.getReturnsBadRequestOnIllegalArgumentException");
		}

		/**
		 * Test method for {@link de.dlr.proseo.dtmgr.rest.DtgroupController#getDatatakeGroups(java.lang.String, java.lang.String, java.lang.String, java.lang.Long, java.lang.Long, java.lang.String[])}.
		 */
		@Test
		@DisplayName("get returns 404 NOT_FOUND with error headers on EntityNotFoundException")
		final void getReturnsNotFoundOnEntityNotFoundException() {
			DatatakeGroup dtGroup = createTestDtGroup(testMissionData[0]);
			createTestDatatake(testMissionData[0], dtGroup);
			
			ResponseEntity<List<RestDatatakeGroup>> response = dgci.getDatatakeGroups(TEST_DTGROUP_ID_INVALID, START_TIME_FROM, START_TIME_TO,
							null, null, null);
			
			assertEquals(HttpStatus.NOT_FOUND, response.getStatusCode(), "Unexpected HTTP status code for bad record numbers");
			assertFalse(response.hasBody(), "Unexpected body returned");
			
			logger.log(GeneralMessage.UNIT_TEST_OK, "GetDatatakeGroupsTests.getReturnsNotFoundOnEntityNotFoundException");
		}

		/**
		 * Test method for {@link de.dlr.proseo.dtmgr.rest.DtgroupController#getDatatakeGroups(java.lang.String, java.lang.String, java.lang.String, java.lang.Long, java.lang.Long, java.lang.String[])}.
		 */
		@Test
		@DisplayName("get returns 400 BAD_REQUEST on invalid sort criteria")
		final void getReturnsBadRequestOnInvalidSortCriterion() {
			DatatakeGroup dtGroup = createTestDtGroup(testMissionData[0]);
			createTestDatatake(testMissionData[0], dtGroup);

			// unknown attribute, invalid sort direction, too many tokens, attempted SQL injection
			String[][] invalidOrderBys = { { "unknownAttribute" }, { "id SIDEWAYS" }, { "id ASC extra" },
					{ "id; DROP TABLE datatake_group" } };

			for (String[] invalidOrderBy: invalidOrderBys) {
				ResponseEntity<List<RestDatatakeGroup>> response = dgci.getDatatakeGroups(TEST_DTGROUP_ID, START_TIME_FROM,
						START_TIME_TO, RECORD_FROM, RECORD_TO, invalidOrderBy);

				assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode(), "Unexpected HTTP status code for " + invalidOrderBy[0]);
				assertFalse(response.hasBody(), "Unexpected body returned");
			}

			logger.log(GeneralMessage.UNIT_TEST_OK, "GetDatatakeGroupsTests.getReturnsBadRequestOnInvalidSortCriterion");
		}

	}
		
	// ------------------------------------------------------------------
	// createDatatakeGroup
	// ------------------------------------------------------------------

	@Nested
	@DisplayName("createDatatakeGroup(...)")
	class CreateDatatakeGroupTests {
		
		/**
		 * Test method for {@link de.dlr.proseo.dtmgr.rest.DtgroupController#createDatatakeGroup(de.dlr.proseo.dtmgr.rest.model.RestDatatakeGroup)}.
		 */
		@Test
		@DisplayName("create returns 201 CREATED with the new datatake group")
		final void testCreateDatatakeGroup() {

			RestDatatakeGroup restDtGroup = new RestDatatakeGroup();
			restDtGroup.setMissionCode(testMissionData[0]);
			restDtGroup.setDtGroupIdentifier(TEST_DTGROUP_ID);
			
			ResponseEntity<RestDatatakeGroup> response = dgci.createDatatakeGroup(restDtGroup);
			
			assertEquals(HttpStatus.CREATED, response.getStatusCode(),  "Unexpected HTTP status code");
			assertTrue(response.hasBody(), "Response body missing");
			assertEquals(TEST_DTGROUP_ID, response.getBody().getDtGroupIdentifier(), "Datatake group ID mismatch");

			logger.log(GeneralMessage.UNIT_TEST_OK, "CreateDatatakeGroupTests.testCreateDatatakeGroup");
		}

		/**
		 * Test method for {@link de.dlr.proseo.dtmgr.rest.DtgroupController#createDatatakeGroup(de.dlr.proseo.dtmgr.rest.model.RestDatatakeGroup)}.
		 */
		@Test
		@DisplayName("create returns 400 BAD_REQUEST due to bad input data")
		final void createReturnsBadRequestOnInvalidInput() {

			RestDatatakeGroup restDtGroup = new RestDatatakeGroup();
			restDtGroup.setMissionCode(testMissionData[0]);
			restDtGroup.setDtGroupIdentifier(null);
			
			ResponseEntity<RestDatatakeGroup> response = dgci.createDatatakeGroup(restDtGroup);
			
			assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode(),  "Unexpected HTTP status code");
			assertFalse(response.hasBody(), "Unexpected body returned");

			logger.log(GeneralMessage.UNIT_TEST_OK, "CreateDatatakeGroupTests.createReturnsBadRequestOnInvalidInput");
		}

		/**
		 * Test method for {@link de.dlr.proseo.dtmgr.rest.DtgroupController#createDatatakeGroup(de.dlr.proseo.dtmgr.rest.model.RestDatatakeGroup)}.
		 */
		@Test
		@DisplayName("create returns 403 FORBIDDEN on cross-mission access")
		final void createReturnsForbiddenOnCrossMissionAccess() {
			
			RestDatatakeGroup restDtGroup = new RestDatatakeGroup();
			restDtGroup.setMissionCode(testMissionData2[0]);
			restDtGroup.setDtGroupIdentifier(TEST_DTGROUP_ID);
			
			ResponseEntity<RestDatatakeGroup> response = dgci.createDatatakeGroup(restDtGroup);
			
			assertEquals(HttpStatus.FORBIDDEN, response.getStatusCode(),  "Unexpected HTTP status code");
			assertFalse(response.hasBody(), "Unexpected body returned");

			logger.log(GeneralMessage.UNIT_TEST_OK, "CreateDatatakeGroupTests.createReturnsForbiddenOnCrossMissionAccess");
		}

		/**
		 * Test method for {@link de.dlr.proseo.dtmgr.rest.DtgroupController#createDatatakeGroup(de.dlr.proseo.dtmgr.rest.model.RestDatatakeGroup)}.
		 */
		@Test
		@DisplayName("create returns 201 CREATED with the given datatakes assigned")
		final void testCreateDatatakeGroupWithDatatakes() {
			createTestDatatake(testMissionData[0], null);

			RestDatatake restDatatake = new RestDatatake();
			restDatatake.setMissionCode(testMissionData[0]);
			restDatatake.setSpacecraftCode(TEST_SC_CODE);
			restDatatake.setPayloadName(TEST_PAYLOAD);
			restDatatake.setDatatakeId(TEST_DATATAKE_ID);

			RestDatatakeGroup restDtGroup = new RestDatatakeGroup();
			restDtGroup.setMissionCode(testMissionData[0]);
			restDtGroup.setDtGroupIdentifier(TEST_DTGROUP_ID);
			restDtGroup.getDatatakes().add(restDatatake);

			ResponseEntity<RestDatatakeGroup> response = dgci.createDatatakeGroup(restDtGroup);

			assertEquals(HttpStatus.CREATED, response.getStatusCode(), "Unexpected HTTP status code");
			assertTrue(response.hasBody(), "Response body missing");
			assertEquals(1, response.getBody().getDatatakes().size(), "Unexpected number of datatakes");
			assertEquals(TEST_DATATAKE_ID, response.getBody().getDatatakes().get(0).getDatatakeId(), "Datatake ID mismatch");
			assertEquals(TEST_DTGROUP_ID, response.getBody().getDatatakes().get(0).getDtGroupIdentifier(),
					"Datatake group not set in datatake");

			logger.log(GeneralMessage.UNIT_TEST_OK, "CreateDatatakeGroupTests.testCreateDatatakeGroupWithDatatakes");
		}

		/**
		 * Test method for {@link de.dlr.proseo.dtmgr.rest.DtgroupController#createDatatakeGroup(de.dlr.proseo.dtmgr.rest.model.RestDatatakeGroup)}.
		 */
		@Test
		@DisplayName("create returns 400 BAD_REQUEST on duplicate datatake group identifier")
		final void createReturnsBadRequestOnDuplicateIdentifier() {
			createTestDtGroup(testMissionData[0]);

			RestDatatakeGroup restDtGroup = new RestDatatakeGroup();
			restDtGroup.setMissionCode(testMissionData[0]);
			restDtGroup.setDtGroupIdentifier(TEST_DTGROUP_ID);

			ResponseEntity<RestDatatakeGroup> response = dgci.createDatatakeGroup(restDtGroup);

			assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode(), "Unexpected HTTP status code");
			assertFalse(response.hasBody(), "Unexpected body returned");

			logger.log(GeneralMessage.UNIT_TEST_OK, "CreateDatatakeGroupTests.createReturnsBadRequestOnDuplicateIdentifier");
		}

		/**
		 * Test method for {@link de.dlr.proseo.dtmgr.rest.DtgroupController#createDatatakeGroup(de.dlr.proseo.dtmgr.rest.model.RestDatatakeGroup)}.
		 */
		@Test
		@DisplayName("create returns 400 BAD_REQUEST if a datatake belongs to another group")
		final void createReturnsBadRequestOnDatatakeInOtherGroup() {
			DatatakeGroup otherDtGroup = createTestDtGroup(testMissionData[0], TEST_DTGROUP_ID_OTHER);
			createTestDatatake(testMissionData[0], otherDtGroup);

			RestDatatake restDatatake = new RestDatatake();
			restDatatake.setMissionCode(testMissionData[0]);
			restDatatake.setSpacecraftCode(TEST_SC_CODE);
			restDatatake.setPayloadName(TEST_PAYLOAD);
			restDatatake.setDatatakeId(TEST_DATATAKE_ID);

			RestDatatakeGroup restDtGroup = new RestDatatakeGroup();
			restDtGroup.setMissionCode(testMissionData[0]);
			restDtGroup.setDtGroupIdentifier(TEST_DTGROUP_ID);
			restDtGroup.getDatatakes().add(restDatatake);

			ResponseEntity<RestDatatakeGroup> response = dgci.createDatatakeGroup(restDtGroup);

			assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode(), "Unexpected HTTP status code");
			assertFalse(response.hasBody(), "Unexpected body returned");

			logger.log(GeneralMessage.UNIT_TEST_OK, "CreateDatatakeGroupTests.createReturnsBadRequestOnDatatakeInOtherGroup");
		}

	}
		
	// ------------------------------------------------------------------
	// countDatatakeGroups
	// ------------------------------------------------------------------

	@Nested
	@DisplayName("countDatatakeGroups(...)")
	class CountDatatakeGroupsTests {
		
		/**
		 * Test method for {@link de.dlr.proseo.dtmgr.rest.DtgroupController#countDatatakeGroups(java.lang.String, java.lang.String, java.lang.String)}.
		 */
		@Test
		@DisplayName("count returns 200 OK with the number of datatake groups")
		final void testCountDatatakeGroups() {
			DatatakeGroup dtGroup = createTestDtGroup(testMissionData[0]);
			createTestDatatake(testMissionData[0], dtGroup);
			
			ResponseEntity<?> response = dgci.countDatatakeGroups(TEST_DTGROUP_ID, START_TIME_FROM, START_TIME_TO);
			
			assertEquals(HttpStatus.OK, response.getStatusCode(), "Unexpected HTTP status code");
			assertTrue(response.hasBody(), "Response body missing");
			assertEquals("1", response.getBody().toString(), "Unexpected number of datatake groups returned");
			
			logger.log(GeneralMessage.UNIT_TEST_OK, "GetDatatakeGroupsTests.testCountDatatakeGroups");
		}

		/**
		 * Test method for {@link de.dlr.proseo.dtmgr.rest.DtgroupController#countDatatakeGroups(java.lang.String, java.lang.String, java.lang.String)}.
		 */
		@Test
		@DisplayName("count returns 404 NOT_FOUND due to invalid search criteria")
		final void countReturnsNotFoundOnInvalidInput() {
			DatatakeGroup dtGroup = createTestDtGroup(testMissionData[0]);
			createTestDatatake(testMissionData[0], dtGroup);
			
			ResponseEntity<?> response = dgci.countDatatakeGroups(TEST_DTGROUP_ID_INVALID, START_TIME_FROM, START_TIME_TO);
			
			assertEquals(HttpStatus.NOT_FOUND, response.getStatusCode(), "Unexpected HTTP status code");
			assertFalse(response.hasBody(), "Unexpected body returned");
			
			logger.log(GeneralMessage.UNIT_TEST_OK, "GetDatatakeGroupsTests.countReturnsNotFoundOnInvalidInput");
		}

		/**
		 * Test method for {@link de.dlr.proseo.dtmgr.rest.DtgroupController#countDatatakeGroups(java.lang.String, java.lang.String, java.lang.String)}.
		 */
		@Test
		@DisplayName("count returns 400 BAD_REQUEST on invalid start times")
		final void countReturnsBadRequestOnInvalidStartTimes() {
			DatatakeGroup dtGroup = createTestDtGroup(testMissionData[0]);
			createTestDatatake(testMissionData[0], dtGroup);

			// wrong time interval selection
			ResponseEntity<?> response = dgci.countDatatakeGroups(TEST_DTGROUP_ID, START_TIME_TO, START_TIME_FROM);

			assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode(), "Unexpected HTTP status code for bad start times");
			assertFalse(response.hasBody(), "Unexpected body returned");

			// unparseable start time
			response = dgci.countDatatakeGroups(TEST_DTGROUP_ID, "not-a-time", START_TIME_TO);

			assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode(), "Unexpected HTTP status code for unparseable start time");
			assertFalse(response.hasBody(), "Unexpected body returned");

			logger.log(GeneralMessage.UNIT_TEST_OK, "CountDatatakeGroupsTests.countReturnsBadRequestOnInvalidStartTimes");
		}

	}
		
	// ------------------------------------------------------------------
	// getDatatakeGroupById
	// ------------------------------------------------------------------

	@Nested
	@DisplayName("getDatatakeGroupById(...)")
	class GetDatatakeGroupByIdTests {
		
		/**
		 * Test method for {@link de.dlr.proseo.dtmgr.rest.DtgroupController#getDatatakeGroupById(java.lang.Long)}.
		 */
		@Test
		@DisplayName("getById returns 200 OK with the requested datatake group")
		final void testGetDatatakeGroupById() {
			DatatakeGroup dtGroup = createTestDtGroup(testMissionData[0]);
			createTestDatatake(testMissionData[0], dtGroup);
			
			ResponseEntity<RestDatatakeGroup> response = dgci.getDatatakeGroupById(dtGroup.getId());
			
			assertEquals(HttpStatus.OK, response.getStatusCode(), "Unexpected HTTP status code");
			assertTrue(response.hasBody(), "Response body missing");
			assertEquals(TEST_DTGROUP_ID, response.getBody().getDtGroupIdentifier(), "Datatake group ID mismatch");
			
			logger.log(GeneralMessage.UNIT_TEST_OK, "GetDatatakeGroupByIdTests.testGetDatatakeGroupById");
		}

		/**
		 * Test method for {@link de.dlr.proseo.dtmgr.rest.DtgroupController#getDatatakeGroupById(java.lang.Long)}.
		 */
		@Test
		@DisplayName("getById returns 404 NOT_FOUND due to invalid database ID")
		final void byidReturnsNotFoundOnInvalidId() {
			
			ResponseEntity<RestDatatakeGroup> response = dgci.getDatatakeGroupById(DTGROUP_DB_ID_INVALID);
			
			assertEquals(HttpStatus.NOT_FOUND, response.getStatusCode(),  "Unexpected HTTP status code");
			assertFalse(response.hasBody(), "Unexpected body returned");
			
			logger.log(GeneralMessage.UNIT_TEST_OK, "GetDatatakeGroupByIdTests.byidReturnsNotFoundOnInvalidId");
		}

		/**
		 * Test method for {@link de.dlr.proseo.dtmgr.rest.DtgroupController#getDatatakeGroupById(java.lang.Long)}.
		 */
		@Test
		@DisplayName("getById returns 403 FORBIDDEN due to cross-mission access")
		final void byidReturnsForbiddenOnSecurityException() {

			DatatakeGroup dtGroup = createTestDtGroup(testMissionData2[0]);
			createTestDatatake(testMissionData2[0], dtGroup);
			
			ResponseEntity<RestDatatakeGroup> response = dgci.getDatatakeGroupById(dtGroup.getId());
			
			assertEquals(HttpStatus.FORBIDDEN, response.getStatusCode(),  "Unexpected HTTP status code");
			assertFalse(response.hasBody(), "Unexpected body returned");
			
			logger.log(GeneralMessage.UNIT_TEST_OK, "GetDatatakeGroupByIdTests.byidReturnsForbiddenOnSecurityException");
		}

		/**
		 * Test method for {@link de.dlr.proseo.dtmgr.rest.DtgroupController#getDatatakeGroupById(java.lang.Long)}.
		 */
		@Test
		@DisplayName("get by ID returns 400 BAD_REQUEST on missing database ID")
		final void byidReturnsBadRequestOnMissingId() {
			ResponseEntity<RestDatatakeGroup> response = dgci.getDatatakeGroupById(null);

			assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode(),  "Unexpected HTTP status code");
			assertFalse(response.hasBody(), "Unexpected body returned");

			logger.log(GeneralMessage.UNIT_TEST_OK, "GetDatatakeGroupByIdTests.byidReturnsBadRequestOnMissingId");
		}

	}
		
	// ------------------------------------------------------------------
	// deleteDatatakeGroupById
	// ------------------------------------------------------------------

	@Nested
	@DisplayName("deleteDatatakeGroupById(...)")
	class DeleteDatatakeGroupByIdTests {
		
		/**
		 * Test method for {@link de.dlr.proseo.dtmgr.rest.DtgroupController#deleteDatatakeGroupById(java.lang.Long)}.
		 */
		@Test
		@DisplayName("delete returns 204 NO_CONTENT with empty body")
		final void testDeleteDatatakeGroupById() {
			DatatakeGroup dtGroup = createTestDtGroup(testMissionData[0]);
			createTestDatatake(testMissionData[0], dtGroup);
			
			ResponseEntity<?> response = dgci.deleteDatatakeGroupById(dtGroup.getId());
			
			assertEquals(HttpStatus.NO_CONTENT, response.getStatusCode(), "Unexpected HTTP status code");
			assertFalse(response.hasBody(), "Unexpected body returned");
			
			logger.log(GeneralMessage.UNIT_TEST_OK, "DeleteDatatakeGroupByIdTests.testDeleteDatatakeGroupById");
		}

		/**
		 * Test method for {@link de.dlr.proseo.dtmgr.rest.DtgroupController#deleteDatatakeGroupById(java.lang.Long)}.
		 */
		@Test
		@DisplayName("delete returns 404 NOT_FOUND on invalid database ID")
		final void deleteReturnsNotFoundOnInvalidInput() {

			ResponseEntity<?> response = dgci.deleteDatatakeGroupById(DTGROUP_DB_ID_INVALID);
			
			assertEquals(HttpStatus.NOT_FOUND, response.getStatusCode(),  "Unexpected HTTP status code");
			assertFalse(response.hasBody(), "Unexpected body returned");
			
			logger.log(GeneralMessage.UNIT_TEST_OK, "DeleteDatatakeGroupByIdTests.deleteReturnsNotFoundOnInvalidInput");
		}

		/**
		 * Test method for {@link de.dlr.proseo.dtmgr.rest.DtgroupController#deleteDatatakeGroupById(java.lang.Long)}.
		 */
		@Test
		@DisplayName("delete returns 403 FORBIDDEN on cross-mission access")
		final void deleteReturnsForbiddenOnSecurityException() {

			DatatakeGroup dtGroup = createTestDtGroup(testMissionData2[0]);
			createTestDatatake(testMissionData2[0], dtGroup);
			
			ResponseEntity<?> response = dgci.deleteDatatakeGroupById(dtGroup.getId());
			
			assertEquals(HttpStatus.FORBIDDEN, response.getStatusCode(),  "Unexpected HTTP status code");
			assertFalse(response.hasBody(), "Unexpected body returned");
			
			logger.log(GeneralMessage.UNIT_TEST_OK, "DeleteDatatakeGroupByIdTests.deleteReturnsForbiddenOnSecurityException");
		}

		/**
		 * Test method for {@link de.dlr.proseo.dtmgr.rest.DtgroupController#deleteDatatakeGroupById(java.lang.Long)}.
		 */
		@Test
		@DisplayName("delete removes the datatakes from the group without deleting them")
		final void deleteKeepsDatatakes() {
			DatatakeGroup dtGroup = createTestDtGroup(testMissionData[0]);
			long datatakeDbid = createTestDatatake(testMissionData[0], dtGroup);

			ResponseEntity<?> response = dgci.deleteDatatakeGroupById(dtGroup.getId());

			assertEquals(HttpStatus.NO_CONTENT, response.getStatusCode(), "Unexpected HTTP status code");

			Optional<Datatake> datatake = RepositoryService.getDatatakeRepository().findById(datatakeDbid);
			assertTrue(datatake.isPresent(), "Datatake deleted");
			assertNull(datatake.get().getDatatakeGroup(), "Datatake still assigned to datatake group");

			logger.log(GeneralMessage.UNIT_TEST_OK, "DeleteDatatakeGroupByIdTests.deleteKeepsDatatakes");
		}

		/**
		 * Test method for {@link de.dlr.proseo.dtmgr.rest.DtgroupController#deleteDatatakeGroupById(java.lang.Long)}.
		 */
		@Test
		@DisplayName("delete returns 400 BAD_REQUEST on missing database ID")
		final void deleteReturnsBadRequestOnMissingId() {
			ResponseEntity<?> response = dgci.deleteDatatakeGroupById(null);

			assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode(),  "Unexpected HTTP status code");
			assertFalse(response.hasBody(), "Unexpected body returned");

			logger.log(GeneralMessage.UNIT_TEST_OK, "DeleteDatatakeGroupByIdTests.deleteReturnsBadRequestOnMissingId");
		}

	}
		
	// ------------------------------------------------------------------
	// modifyDatatakeGroup
	// ------------------------------------------------------------------

	@Nested
	@DisplayName("modifyDatatakeGroup(...)")
	class ModifyDatatakeGroupTests {
		
		/**
		 * Test method for {@link de.dlr.proseo.dtmgr.rest.DtgroupController#modifyDatatakeGroup(java.lang.Long, de.dlr.proseo.dtmgr.rest.model.RestDatatakeGroup)}.
		 */
		@Test
		@DisplayName("modify returns 200 OK with the updated datatake")
		final void testModifyDatatakeGroup() {
			DatatakeGroup dtGroup = createTestDtGroup(testMissionData[0]);
			createTestDatatake(testMissionData[0], dtGroup);
			
			ResponseEntity<RestDatatakeGroup> response = dgci.getDatatakeGroupById(dtGroup.getId());
			
			assertEquals(HttpStatus.OK, response.getStatusCode(), "Unexpected HTTP status code");
			assertTrue(response.hasBody(), "Response body missing");
			
			RestDatatakeGroup restDtGroup = response.getBody();
			restDtGroup.setDtGroupIdentifier("something");
			
			response = dgci.modifyDatatakeGroup(restDtGroup.getId(), restDtGroup);
			
			assertEquals(HttpStatus.OK, response.getStatusCode(), "Unexpected HTTP status code");
			assertTrue(response.hasBody(), "Response body missing");
			assertEquals(restDtGroup.getDtGroupIdentifier(), response.getBody().getDtGroupIdentifier(), "Datatake group ID mismatch");
			
			logger.log(GeneralMessage.UNIT_TEST_OK, "ModifyDatatakeGroupTests.testModifyDatatakeGroup");
		}
		
		/**
		 * Test method for {@link de.dlr.proseo.dtmgr.rest.DtgroupController#modifyDatatakeGroup(java.lang.Long, de.dlr.proseo.dtmgr.rest.model.RestDatatakeGroup)}.
		 */
		@Test
		@DisplayName("modify returns 304 NOT MODIFIED on unchanged datatake")
		final void modifyReturnsNotModifiedOnUnchangedData() {
			DatatakeGroup dtGroup = createTestDtGroup(testMissionData[0]);
			createTestDatatake(testMissionData[0], dtGroup);
			
			ResponseEntity<RestDatatakeGroup> response = dgci.getDatatakeGroupById(dtGroup.getId());
			
			assertEquals(HttpStatus.OK, response.getStatusCode(), "Unexpected HTTP status code");
			assertTrue(response.hasBody(), "Response body missing");
			
			RestDatatakeGroup restDtGroup = response.getBody();
			
			response = dgci.modifyDatatakeGroup(restDtGroup.getId(), restDtGroup);
			
			assertEquals(HttpStatus.NOT_MODIFIED, response.getStatusCode(), "Unexpected HTTP status code");
			assertFalse(response.hasBody(), "Unexpected body returned");
			
			logger.log(GeneralMessage.UNIT_TEST_OK, "ModifyDatatakeGroupTests.modifyReturnsNotModifiedOnUnchangedData");
		}
		
		/**
		 * Test method for {@link de.dlr.proseo.dtmgr.rest.DtgroupController#modifyDatatakeGroup(java.lang.Long, de.dlr.proseo.dtmgr.rest.model.RestDatatakeGroup)}.
		 */
		@Test
		@DisplayName("modify returns 400 BAD_REQUEST on unprocessable input")
		final void modifyReturnsBadRequestOnInvalidInput() {
			DatatakeGroup dtGroup = createTestDtGroup(testMissionData[0]);
			createTestDatatake(testMissionData[0], dtGroup);
			
			ResponseEntity<RestDatatakeGroup> response = dgci.getDatatakeGroupById(dtGroup.getId());
			
			assertEquals(HttpStatus.OK, response.getStatusCode(), "Unexpected HTTP status code");
			assertTrue(response.hasBody(), "Response body missing");
			
			RestDatatakeGroup restDtGroup = response.getBody();
			restDtGroup.setDtGroupIdentifier(null);
			
			response = dgci.modifyDatatakeGroup(restDtGroup.getId(), restDtGroup);
			
			assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode(), "Unexpected HTTP status code");
			assertFalse(response.hasBody(), "Unexpected body returned");
			
			logger.log(GeneralMessage.UNIT_TEST_OK, "ModifyDatatakeGroupTests.modifyReturnsBadRequestOnInvalidInput");
		}
		
		/**
		 * Test method for {@link de.dlr.proseo.dtmgr.rest.DtgroupController#modifyDatatakeGroup(java.lang.Long, de.dlr.proseo.dtmgr.rest.model.RestDatatakeGroup)}.
		 */
		@Test
		@DisplayName("modify returns 404 NOT_FOUND on invalid database ID")
		final void modifyReturnsNotFoundOnInvalidInput() {
			DatatakeGroup dtGroup = createTestDtGroup(testMissionData[0]);
			createTestDatatake(testMissionData[0], dtGroup);
			
			ResponseEntity<RestDatatakeGroup> response = dgci.getDatatakeGroupById(dtGroup.getId());
			
			assertEquals(HttpStatus.OK, response.getStatusCode(), "Unexpected HTTP status code");
			assertTrue(response.hasBody(), "Response body missing");
			
			RestDatatakeGroup restDtGroup = response.getBody();
			restDtGroup.setDtGroupIdentifier("something");
			
			response = dgci.modifyDatatakeGroup(DTGROUP_DB_ID_INVALID, restDtGroup);
			
			assertEquals(HttpStatus.NOT_FOUND, response.getStatusCode(), "Unexpected HTTP status code");
			assertFalse(response.hasBody(), "Unexpected body returned");
			
			logger.log(GeneralMessage.UNIT_TEST_OK, "ModifyDatatakeGroupTests.modifyReturnsNotFoundOnInvalidInput");
		}
		
		/**
		 * Test method for {@link de.dlr.proseo.dtmgr.rest.DtgroupController#modifyDatatakeGroup(java.lang.Long, de.dlr.proseo.dtmgr.rest.model.RestDatatakeGroup)}.
		 */
		@Test
		@DisplayName("modify returns 403 FORBIDDEN on cross-mission access")
		final void modifyReturnsForbiddenOnSecurityException() {
			DatatakeGroup dtGroup = createTestDtGroup(testMissionData2[0]);
			createTestDatatake(testMissionData2[0], dtGroup);
						
			RestDatatakeGroup restDtGroup = new RestDatatakeGroup();
			restDtGroup.setId(dtGroup.getId());
			restDtGroup.setVersion(Long.valueOf(dtGroup.getVersion()));
			restDtGroup.setDtGroupIdentifier(dtGroup.getDtGroupIdentifier());
			
			ResponseEntity<RestDatatakeGroup> response = dgci.modifyDatatakeGroup(restDtGroup.getId(), restDtGroup);
			
			assertEquals(HttpStatus.FORBIDDEN, response.getStatusCode(), "Unexpected HTTP status code");
			assertFalse(response.hasBody(), "Unexpected body returned");
			
			logger.log(GeneralMessage.UNIT_TEST_OK, "ModifyDatatakeGroupTests.modifyReturnsForbiddenOnSecurityException");
		}
		

		/**
		 * Test method for {@link de.dlr.proseo.dtmgr.rest.DtgroupController#modifyDatatakeGroup(java.lang.Long, de.dlr.proseo.dtmgr.rest.model.RestDatatakeGroup)}.
		 */
		@Test
		@DisplayName("modify returns 409 CONFLICT on concurrent modification")
		final void modifyReturnsConflictOnVersionMismatch() {
			DatatakeGroup dtGroup = createTestDtGroup(testMissionData[0]);
			createTestDatatake(testMissionData[0], dtGroup);

			ResponseEntity<RestDatatakeGroup> response = dgci.getDatatakeGroupById(dtGroup.getId());

			assertEquals(HttpStatus.OK, response.getStatusCode(), "Unexpected HTTP status code");
			assertTrue(response.hasBody(), "Response body missing");

			RestDatatakeGroup restDtGroup = response.getBody();
			restDtGroup.setDtGroupIdentifier("something");
			restDtGroup.setVersion(restDtGroup.getVersion() + 1);

			response = dgci.modifyDatatakeGroup(restDtGroup.getId(), restDtGroup);

			assertEquals(HttpStatus.CONFLICT, response.getStatusCode(), "Unexpected HTTP status code");
			assertFalse(response.hasBody(), "Unexpected body returned");

			logger.log(GeneralMessage.UNIT_TEST_OK, "ModifyDatatakeGroupTests.modifyReturnsConflictOnVersionMismatch");
		}

		/**
		 * Test method for {@link de.dlr.proseo.dtmgr.rest.DtgroupController#modifyDatatakeGroup(java.lang.Long, de.dlr.proseo.dtmgr.rest.model.RestDatatakeGroup)}.
		 */
		@Test
		@DisplayName("modify returns 400 BAD_REQUEST on duplicate datatake group identifier")
		final void modifyReturnsBadRequestOnDuplicateIdentifier() {
			DatatakeGroup dtGroup = createTestDtGroup(testMissionData[0]);
			createTestDtGroup(testMissionData[0], TEST_DTGROUP_ID_OTHER);

			ResponseEntity<RestDatatakeGroup> response = dgci.getDatatakeGroupById(dtGroup.getId());

			assertEquals(HttpStatus.OK, response.getStatusCode(), "Unexpected HTTP status code");
			assertTrue(response.hasBody(), "Response body missing");

			RestDatatakeGroup restDtGroup = response.getBody();
			restDtGroup.setDtGroupIdentifier(TEST_DTGROUP_ID_OTHER);

			response = dgci.modifyDatatakeGroup(restDtGroup.getId(), restDtGroup);

			assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode(), "Unexpected HTTP status code");
			assertFalse(response.hasBody(), "Unexpected body returned");

			logger.log(GeneralMessage.UNIT_TEST_OK, "ModifyDatatakeGroupTests.modifyReturnsBadRequestOnDuplicateIdentifier");
		}

	}
		
	// ------------------------------------------------------------------
	// addDatatake
	// ------------------------------------------------------------------

	@Nested
	@DisplayName("addDatatake(...)")
	class AddDatatakeTests {
		
		/**
		 * Test method for {@link de.dlr.proseo.dtmgr.rest.DtgroupController#addDatatake(java.lang.Long, java.lang.String, java.lang.String, java.lang.String)}.
		 */
		@Test
		@DisplayName("add returns 200 OK with the changed datatake group")
		final void testAddDatatake() {
			DatatakeGroup dtGroup = createTestDtGroup(testMissionData[0]);
			createTestDatatake(testMissionData[0], null);
			
			ResponseEntity<RestDatatakeGroup> response = dgci.addDatatake(dtGroup.getId(), TEST_SC_CODE, TEST_PAYLOAD, TEST_DATATAKE_ID);
			
			assertEquals(HttpStatus.OK, response.getStatusCode(), "Unexpected HTTP status code");
			assertTrue(response.hasBody(), "Response body missing");
			assertEquals(TEST_DTGROUP_ID, response.getBody().getDtGroupIdentifier(), "Datatake group ID mismatch");
			assertEquals(1, response.getBody().getDatatakes().size(), "Unexpected number of datatakes");
			assertEquals(TEST_DATATAKE_ID, response.getBody().getDatatakes().get(0).getDatatakeId(), "Datatake ID mismatch");
			
			logger.log(GeneralMessage.UNIT_TEST_OK, "AddDatatakeTests.testAddDatatake");
		}

		/**
		 * Test method for {@link de.dlr.proseo.dtmgr.rest.DtgroupController#addDatatake(java.lang.Long, java.lang.String, java.lang.String, java.lang.String)}.
		 */
		@Test
		@DisplayName("add returns 404 NOT_FOUND on invalid database ID")
		final void addReturnsNotFoundOnInvalidInput() {
			createTestDatatake(testMissionData[0], null);
			
			ResponseEntity<RestDatatakeGroup> response = dgci.addDatatake(DTGROUP_DB_ID_INVALID, TEST_SC_CODE, TEST_PAYLOAD, TEST_DATATAKE_ID);
			
			assertEquals(HttpStatus.NOT_FOUND, response.getStatusCode(),  "Unexpected HTTP status code");
			assertFalse(response.hasBody(), "Unexpected body returned");
			
			logger.log(GeneralMessage.UNIT_TEST_OK, "AddDatatakeTests.addReturnsNotFoundOnInvalidInput");
		}

		/**
		 * Test method for {@link de.dlr.proseo.dtmgr.rest.DtgroupController#addDatatake(java.lang.Long, java.lang.String, java.lang.String, java.lang.String)}.
		 */
		@Test
		@DisplayName("add returns 403 FORBIDDEN on cross-mission access")
		final void addReturnsForbiddenOnSecurityException() {

			DatatakeGroup dtGroup = createTestDtGroup(testMissionData2[0]);
			createTestDatatake(testMissionData2[0], null);
			
			ResponseEntity<RestDatatakeGroup> response = dgci.addDatatake(dtGroup.getId(), TEST_SC_CODE, TEST_PAYLOAD, TEST_DATATAKE_ID);
			
			assertEquals(HttpStatus.FORBIDDEN, response.getStatusCode(), "Unexpected HTTP status code");
			assertFalse(response.hasBody(), "Unexpected body returned");
			
			logger.log(GeneralMessage.UNIT_TEST_OK, "AddDatatakeTests.addReturnsForbiddenOnSecurityException");
		}

		/**
		 * Test method for {@link de.dlr.proseo.dtmgr.rest.DtgroupController#addDatatake(java.lang.Long, java.lang.String, java.lang.String, java.lang.String)}.
		 */
		@Test
		@DisplayName("add returns 304 NOT_MODIFIED if the group already contains the datatake ID")
		final void addReturnsNotModifiedOnExistingDatatakeId() {
			DatatakeGroup dtGroup = createTestDtGroup(testMissionData[0]);
			createTestDatatake(testMissionData[0], dtGroup);

			ResponseEntity<RestDatatakeGroup> response = dgci.addDatatake(dtGroup.getId(), TEST_SC_CODE, TEST_PAYLOAD, TEST_DATATAKE_ID);

			assertEquals(HttpStatus.NOT_MODIFIED, response.getStatusCode(), "Unexpected HTTP status code");
			assertFalse(response.hasBody(), "Unexpected body returned");

			logger.log(GeneralMessage.UNIT_TEST_OK, "AddDatatakeTests.addReturnsNotModifiedOnExistingDatatakeId");
		}

		/**
		 * Test method for {@link de.dlr.proseo.dtmgr.rest.DtgroupController#addDatatake(java.lang.Long, java.lang.String, java.lang.String, java.lang.String)}.
		 */
		@Test
		@DisplayName("add returns 404 NOT_FOUND on unknown datatake")
		final void addReturnsNotFoundOnUnknownDatatake() {
			DatatakeGroup dtGroup = createTestDtGroup(testMissionData[0]);

			ResponseEntity<RestDatatakeGroup> response = dgci.addDatatake(dtGroup.getId(), TEST_SC_CODE, TEST_PAYLOAD, TEST_DATATAKE_ID);

			assertEquals(HttpStatus.NOT_FOUND, response.getStatusCode(),  "Unexpected HTTP status code");
			assertFalse(response.hasBody(), "Unexpected body returned");

			logger.log(GeneralMessage.UNIT_TEST_OK, "AddDatatakeTests.addReturnsNotFoundOnUnknownDatatake");
		}

		/**
		 * Test method for {@link de.dlr.proseo.dtmgr.rest.DtgroupController#addDatatake(java.lang.Long, java.lang.String, java.lang.String, java.lang.String)}.
		 */
		@Test
		@DisplayName("add returns 400 BAD_REQUEST if the datatake belongs to another group")
		final void addReturnsBadRequestOnDatatakeInOtherGroup() {
			DatatakeGroup dtGroup = createTestDtGroup(testMissionData[0]);
			DatatakeGroup otherDtGroup = createTestDtGroup(testMissionData[0], TEST_DTGROUP_ID_OTHER);
			createTestDatatake(testMissionData[0], otherDtGroup);

			ResponseEntity<RestDatatakeGroup> response = dgci.addDatatake(dtGroup.getId(), TEST_SC_CODE, TEST_PAYLOAD, TEST_DATATAKE_ID);

			assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode(),  "Unexpected HTTP status code");
			assertFalse(response.hasBody(), "Unexpected body returned");

			logger.log(GeneralMessage.UNIT_TEST_OK, "AddDatatakeTests.addReturnsBadRequestOnDatatakeInOtherGroup");
		}

		/**
		 * Test method for {@link de.dlr.proseo.dtmgr.rest.DtgroupController#addDatatake(java.lang.Long, java.lang.String, java.lang.String, java.lang.String)}.
		 */
		@Test
		@DisplayName("add returns 400 BAD_REQUEST on missing datatake identification")
		final void addReturnsBadRequestOnMissingDatatakeId() {
			DatatakeGroup dtGroup = createTestDtGroup(testMissionData[0]);
			createTestDatatake(testMissionData[0], null);

			ResponseEntity<RestDatatakeGroup> response = dgci.addDatatake(dtGroup.getId(), TEST_SC_CODE, TEST_PAYLOAD, null);

			assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode(),  "Unexpected HTTP status code");
			assertFalse(response.hasBody(), "Unexpected body returned");

			logger.log(GeneralMessage.UNIT_TEST_OK, "AddDatatakeTests.addReturnsBadRequestOnMissingDatatakeId");
		}

	}
		
	// ------------------------------------------------------------------
	// removeDatatake
	// ------------------------------------------------------------------

	@Nested
	@DisplayName("removeDatatake(...)")
	class RemoveDatatakeTests {
		
		/**
		 * Test method for {@link de.dlr.proseo.dtmgr.rest.DtgroupController#removeDatatake(java.lang.Long, java.lang.Long)}.
		 */
		@Test
		@DisplayName("remove returns 200 OK with changed datatake group")
		final void testRemoveDatatake() {
			DatatakeGroup dtGroup = createTestDtGroup(testMissionData[0]);
			long datatakeDbid = createTestDatatake(testMissionData[0], dtGroup);
			
			ResponseEntity<RestDatatakeGroup> response = dgci.removeDatatake(datatakeDbid, dtGroup.getId());
			
			assertEquals(HttpStatus.OK, response.getStatusCode(), "Unexpected HTTP status code");
			assertTrue(response.hasBody(), "Response body missing");
			assertEquals(0, response.getBody().getDatatakes().size(), "Unexpected number of datatakes in group");
			
			logger.log(GeneralMessage.UNIT_TEST_OK, "RemoveDatatakeTests.testRemoveDatatake");
		}

		/**
		 * Test method for {@link de.dlr.proseo.dtmgr.rest.DtgroupController#removeDatatake(java.lang.Long, java.lang.Long)}.
		 */
		@Test
		@DisplayName("remove returns 404 NOT_FOUND on invalid database ID")
		final void removeReturnsNotFoundOnInvalidInput() {
			DatatakeGroup dtGroup = createTestDtGroup(testMissionData[0]);
			long datatakeDbid = createTestDatatake(testMissionData[0], dtGroup);
			
			ResponseEntity<?> response = dgci.removeDatatake(datatakeDbid, DTGROUP_DB_ID_INVALID);
			
			assertEquals(HttpStatus.NOT_FOUND, response.getStatusCode(),  "Unexpected HTTP status code");
			assertFalse(response.hasBody(), "Unexpected body returned");
			
			logger.log(GeneralMessage.UNIT_TEST_OK, "RemoveDatatakeTests.removeReturnsNotFoundOnInvalidInput");
		}

		/**
		 * Test method for {@link de.dlr.proseo.dtmgr.rest.DtgroupController#removeDatatake(java.lang.Long, java.lang.Long)}.
		 */
		@Test
		@DisplayName("remove returns 403 FORBIDDEN on cross-mission access")
		final void removeReturnsForbiddenOnSecurityException() {

			DatatakeGroup dtGroup = createTestDtGroup(testMissionData2[0]);
			long datatakeDbid = createTestDatatake(testMissionData2[0], dtGroup);
			
			ResponseEntity<?> response = dgci.removeDatatake(datatakeDbid, dtGroup.getId());
			
			assertEquals(HttpStatus.FORBIDDEN, response.getStatusCode(),  "Unexpected HTTP status code");
			assertFalse(response.hasBody(), "Unexpected body returned");
			
			logger.log(GeneralMessage.UNIT_TEST_OK, "RemoveDatatakeTests.removeReturnsNotFoundOnInvalidInput");
		}

		/**
		 * Test method for {@link de.dlr.proseo.dtmgr.rest.DtgroupController#removeDatatake(java.lang.Long, java.lang.Long)}.
		 */
		@Test
		@DisplayName("remove returns 404 NOT_FOUND if the datatake does not belong to the group")
		final void removeReturnsNotFoundOnDatatakeNotInGroup() {
			DatatakeGroup dtGroup = createTestDtGroup(testMissionData[0]);
			long datatakeDbid = createTestDatatake(testMissionData[0], null);

			ResponseEntity<RestDatatakeGroup> response = dgci.removeDatatake(datatakeDbid, dtGroup.getId());

			assertEquals(HttpStatus.NOT_FOUND, response.getStatusCode(),  "Unexpected HTTP status code");
			assertFalse(response.hasBody(), "Unexpected body returned");

			logger.log(GeneralMessage.UNIT_TEST_OK, "RemoveDatatakeTests.removeReturnsNotFoundOnDatatakeNotInGroup");
		}

		/**
		 * Test method for {@link de.dlr.proseo.dtmgr.rest.DtgroupController#removeDatatake(java.lang.Long, java.lang.Long)}.
		 */
		@Test
		@DisplayName("remove returns 400 BAD_REQUEST on missing datatake database ID")
		final void removeReturnsBadRequestOnMissingDatatakeId() {
			DatatakeGroup dtGroup = createTestDtGroup(testMissionData[0]);
			createTestDatatake(testMissionData[0], dtGroup);

			ResponseEntity<RestDatatakeGroup> response = dgci.removeDatatake(null, dtGroup.getId());

			assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode(),  "Unexpected HTTP status code");
			assertFalse(response.hasBody(), "Unexpected body returned");

			logger.log(GeneralMessage.UNIT_TEST_OK, "RemoveDatatakeTests.removeReturnsBadRequestOnMissingDatatakeId");
		}

	}
		
}
