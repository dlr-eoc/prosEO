/**
 * DatasegmentControllerTest.java
 * 
 * (C) 2026 Dr. Bassler & Co. Managementberatung GmbH
 */
package de.dlr.proseo.dtmgr.rest;

import static org.junit.jupiter.api.Assertions.*;

import java.time.Duration;
import java.time.Instant;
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
import de.dlr.proseo.dtmgr.rest.model.DataSegmentUtil;
import de.dlr.proseo.dtmgr.rest.model.RestDataSegment;
import de.dlr.proseo.dtmgr.rest.model.RestDatatake;
import de.dlr.proseo.logging.logger.ProseoLogger;
import de.dlr.proseo.logging.messages.GeneralMessage;
import de.dlr.proseo.model.DataSegment;
import de.dlr.proseo.model.Datatake;
import de.dlr.proseo.model.Mission;
import de.dlr.proseo.model.Parameter;
import de.dlr.proseo.model.Payload;
import de.dlr.proseo.model.Spacecraft;
import de.dlr.proseo.model.enums.ParameterType;
import de.dlr.proseo.model.service.RepositoryService;
import de.dlr.proseo.model.util.OrbitTimeFormatter;
import jakarta.persistence.EntityManager;

/**
 * Testing the service methods required to add, modify and delete data segments
 * in the prosEO database
 * 
 * @author Dr. Thomas Bassler
 */
@SpringBootTest(classes = DatatakeManagerApplication.class)
@WithMockUser(username = "UTM-testuser", roles = {})
@Transactional
@TestInstance(Lifecycle.PER_CLASS)
@DisplayName("DatasegmentControllerTest")
class DatasegmentControllerTest {

	// Test data
	private static String[] testMissionData =
			// code, name, processing_mode, file_class, product_file_template
		{ "UTM", "ABCD Testing", "NRTI", "OPER", "test_file_temp" };
	private static String[] testMissionData2 =
			// code, name, processing_mode, file_class, product_file_template
		{ "XYZ", "XYZ Testing", "NTC", "TEST", "test_file_temp" };
	
	private static final String TEST_SC_CODE = "PROSEO";
	private static final String TEST_PAYLOAD = "payloadX";
	private static final String TEST_DATATAKE_ID = "dt-2026-001";
	private static final Instant TEST_START_TIME = Instant.from(OrbitTimeFormatter.parse("2026-01-13T09:23:45.637000"));
	private static final Duration TEST_DURATION = Duration.ofSeconds(10);
	private static final String TEST_PARAM_KEY = "key1";
	private static final String TEST_PARAM_VALUE = "value1";

	private static final Long DATASEGMENT_DB_ID_INVALID = 421L;
	
	/** A logger for this class */
	private static ProseoLogger logger = new ProseoLogger(DatasegmentControllerTest.class);

	/** The datasegment controller under test */
	@Autowired
	DatasegmentControllerImpl dsci;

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
	}
	
	/**
	 * Create a datatake for the given mission
	 * 
	 * @param missionCode the mission to create the datatake for
	 * @return the newly created datatake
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
		ds1.setSegmentNumber(2); // adding in wrong order!
		ds1.setDatatake(datatake);
		ds1.setSensingStartTime(TEST_START_TIME.plusSeconds(TEST_DURATION.dividedBy(2).getSeconds()));
		ds1.setSegmentDuration(TEST_DURATION.dividedBy(2));
		em.persist(ds1);
		datatake.getDataSegments().add(ds1);

		DataSegment ds2 = new DataSegment();
		ds2.setSegmentNumber(1); // adding in wrong order!
		ds2.setDatatake(datatake);
		ds2.setSensingStartTime(TEST_START_TIME);
		ds2.setSegmentDuration(TEST_DURATION.dividedBy(2));
		em.persist(ds2);
		datatake.getDataSegments().add(ds2);

		datatake = RepositoryService.getDatatakeRepository().save(datatake);

		return datatake;
	}
	
	// ------------------------------------------------------------------
	// addDataSegment
	// ------------------------------------------------------------------

	@Nested
	@DisplayName("addDataSegment(...)")
	class AddDataSegmentTests {
		
		/**
		 * Test method for {@link de.dlr.proseo.dtmgr.rest.DatasegmentControllerImpl#addDataSegment(de.dlr.proseo.dtmgr.rest.model.RestDataSegment)}.
		 */
		@Test
		@DisplayName("add returns 201 CREATED with the changed datatake")
		final void testAddDataSegment() {
			Datatake datatake = createTestDatatake(testMissionData[0]);
			assertNotNull(datatake, "Datatake not created");
			assertEquals(2, datatake.getDataSegments().size(), "Not all segments created");
			
			RestDataSegment restDataSegment = new RestDataSegment();
			restDataSegment.setMissionCode(datatake.getSpacecraft().getMission().getCode());
			restDataSegment.setSpacecraftCode(datatake.getSpacecraft().getCode());
			restDataSegment.setPayloadName(datatake.getSpacecraft().getPayloads().get(0).getName());
			restDataSegment.setDatatakeId(datatake.getDatatakeId());
			restDataSegment.setSegmentNumber(3L);
			restDataSegment.setSensingStartTime(OrbitTimeFormatter.format(TEST_START_TIME.plus(TEST_DURATION)));
			restDataSegment.setSegmentDuration(TEST_DURATION.dividedBy(2).toMillis());
			
			ResponseEntity<RestDatatake> response = dsci.addDataSegment(restDataSegment);
			
			assertEquals(HttpStatus.CREATED, response.getStatusCode(), "Unexpected HTTP status code");
			assertTrue(response.hasBody(), "Response body missing");
			
			RestDatatake responseDatatake = response.getBody();
			assertEquals(datatake.getId(), responseDatatake.getId(), "Database ID mismatch");
			
			assertEquals(3, responseDatatake.getDataSegments().size(), "Unexpected number of data segments");
			RestDataSegment responseSegment = responseDatatake.getDataSegments().get(2);
			assertEquals(3, responseSegment.getSegmentNumber(), "Segment number mismatch"); // Note: Segments should be ordered!
			assertEquals(TEST_DURATION.dividedBy(2).toMillis(), responseSegment.getSegmentDuration(), "Segment duration mismatch");
			
			logger.log(GeneralMessage.UNIT_TEST_OK, "AddDataSegmentTests.testAddDataSegment");
		}
		
		/**
		 * Test method for {@link de.dlr.proseo.dtmgr.rest.DatasegmentControllerImpl#addDataSegment(de.dlr.proseo.dtmgr.rest.model.RestDataSegment)}.
		 */
		@Test
		@DisplayName("add returns 400 BAD_REQUEST on unprocessable input")
		final void addReturnsBadRequestOnInvalidInput() {
			Datatake datatake = createTestDatatake(testMissionData[0]);
			assertNotNull(datatake, "Datatake not created");
			assertEquals(2, datatake.getDataSegments().size(), "Not all segments created");
			
			RestDataSegment restDataSegment = new RestDataSegment();
			restDataSegment.setMissionCode(datatake.getSpacecraft().getMission().getCode());
			restDataSegment.setSpacecraftCode(datatake.getSpacecraft().getCode());
			restDataSegment.setPayloadName(datatake.getSpacecraft().getPayloads().get(0).getName());
			restDataSegment.setDatatakeId(datatake.getDatatakeId());
			restDataSegment.setSegmentNumber(3L);
			restDataSegment.setSensingStartTime(null); // <-- mandatory attribute!
			restDataSegment.setSegmentDuration(TEST_DURATION.dividedBy(2).toMillis());
			
			ResponseEntity<RestDatatake> response = dsci.addDataSegment(restDataSegment);
			
			assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode(), "Unexpected HTTP status code");
			assertFalse(response.hasBody(), "Unexpected body returned");
			
			logger.log(GeneralMessage.UNIT_TEST_OK, "AddDataSegmentTests.addReturnsBadRequestOnInvalidInput");
		}
		
		/**
		 * Test method for {@link de.dlr.proseo.dtmgr.rest.DatasegmentControllerImpl#addDataSegment(de.dlr.proseo.dtmgr.rest.model.RestDataSegment)}.
		 */
		@Test
		@DisplayName("add returns 403 FORBIDDEN on cross-mission access")
		final void addReturnsForbiddenOnSecurityException() {
			
			Datatake datatake = createTestDatatake(testMissionData[0]);
			assertNotNull(datatake, "Datatake not created");
			assertEquals(2, datatake.getDataSegments().size(), "Not all segments created");
			
			RestDataSegment restDataSegment = new RestDataSegment();
			restDataSegment.setMissionCode(testMissionData2[0]); // <-- wrong mission code!
			restDataSegment.setSpacecraftCode(datatake.getSpacecraft().getCode());
			restDataSegment.setPayloadName(datatake.getSpacecraft().getPayloads().get(0).getName());
			restDataSegment.setDatatakeId(datatake.getDatatakeId());
			restDataSegment.setSegmentNumber(3L);
			restDataSegment.setSensingStartTime(OrbitTimeFormatter.format(TEST_START_TIME.plus(TEST_DURATION)));
			restDataSegment.setSegmentDuration(TEST_DURATION.dividedBy(2).toMillis());
			
			ResponseEntity<RestDatatake> response = dsci.addDataSegment(restDataSegment);
			
			assertEquals(HttpStatus.FORBIDDEN, response.getStatusCode(), "Unexpected HTTP status code");
			assertFalse(response.hasBody(), "Unexpected body returned");
			
			logger.log(GeneralMessage.UNIT_TEST_OK, "AddDataSegmentTests.addReturnsForbiddenOnSecurityException");
		}
	}

	// ------------------------------------------------------------------
	// deleteDataSegmentById
	// ------------------------------------------------------------------

	@Nested
	@DisplayName("deleteDataSegmentById(...)")
	class DeleteDataSegmentTests {

		/**
		 * Test method for {@link de.dlr.proseo.dtmgr.rest.DatasegmentControllerImpl#deleteDataSegmentById(java.lang.Long)}.
		 */
		@Test
		@DisplayName("delete returns 204 NO_CONTENT with empty body")
		final void testDeleteDataSegmentById() {
			
			Datatake datatake = createTestDatatake(testMissionData[0]);
			
			assertNotNull(datatake, "Datatake not created");
			assertEquals(2, datatake.getDataSegments().size(), "Not all segments created");
			
			ResponseEntity<?> response = dsci.deleteDataSegmentById(datatake.getDataSegments().iterator().next().getId());

			assertEquals(HttpStatus.NO_CONTENT, response.getStatusCode(),  "Unexpected HTTP status code");
			assertFalse(response.hasBody(), "Unexpected body returned");
			
			Optional<Datatake> optDatatake = RepositoryService.getDatatakeRepository().findById(datatake.getId());
			
			assertTrue(optDatatake.isPresent(), "Datatake not found");
			assertEquals(1, optDatatake.get().getDataSegments().size(), "Segment not deleted");
			assertEquals(2, optDatatake.get().getDataSegments().iterator().next().getSegmentNumber(), "Wrong segment deleted");

			logger.log(GeneralMessage.UNIT_TEST_OK, "DeleteDatatakeByIdTests.testDeleteDatatakeById");
		}

		/**
		 * Test method for {@link de.dlr.proseo.dtmgr.rest.DatasegmentControllerImpl#deleteDataSegmentById(java.lang.Long)}.
		 */
		@Test
		@DisplayName("delete returns 404 NOT_FOUND on invalid database ID")
		final void deleteReturnsNotFoundOnInvalidInput() {
			
			Datatake datatake = createTestDatatake(testMissionData[0]);
			
			assertNotNull(datatake, "Datatake not created");
			assertEquals(2, datatake.getDataSegments().size(), "Not all segments created");
			
			ResponseEntity<?> response = dsci.deleteDataSegmentById(DATASEGMENT_DB_ID_INVALID);

			assertEquals(HttpStatus.NOT_FOUND, response.getStatusCode(),  "Unexpected HTTP status code");
			assertFalse(response.hasBody(), "Unexpected body returned");

			logger.log(GeneralMessage.UNIT_TEST_OK, "DeleteDatatakeByIdTests.deleteReturnsNotFoundOnInvalidInput");
		}

		/**
		 * Test method for {@link de.dlr.proseo.dtmgr.rest.DatasegmentControllerImpl#deleteDataSegmentById(java.lang.Long)}.
		 */
		@Test
		@DisplayName("delete returns 403 FORBIDDEN on cross-mission access")
		final void deleteReturnsForbiddenOnSecurityException() {
			
			Datatake datatake = createTestDatatake(testMissionData2[0]);
			
			assertNotNull(datatake, "Datatake not created");
			assertEquals(2, datatake.getDataSegments().size(), "Not all segments created");
			
			ResponseEntity<?> response = dsci.deleteDataSegmentById(datatake.getDataSegments().iterator().next().getId());

			assertEquals(HttpStatus.FORBIDDEN, response.getStatusCode(),  "Unexpected HTTP status code");
			assertFalse(response.hasBody(), "Unexpected body returned");

			logger.log(GeneralMessage.UNIT_TEST_OK, "DeleteDatatakeByIdTests.deleteReturnsForbiddenOnSecurityException");
		}
	}
		
	// ------------------------------------------------------------------
	// modifyDataSegment
	// ------------------------------------------------------------------

	@Nested
	@DisplayName("modifyDataSegment(...)")
	class ModifyDataSegmentTests {
		
		/**
		 * Test method for {@link de.dlr.proseo.dtmgr.rest.DatasegmentControllerImpl#modifyDataSegment(java.lang.Long, de.dlr.proseo.dtmgr.rest.model.RestDataSegment)}.
		 */
		@Test
		@DisplayName("modify returns 200 OK with the updated datatake")
		final void testModifyDataSegment() {
			
			Datatake datatake = createTestDatatake(testMissionData[0]);
			
			assertNotNull(datatake, "Datatake not created");
			assertEquals(2, datatake.getDataSegments().size(), "Not all segments created");
			
			RestDataSegment restDataSegment = DataSegmentUtil.toRestDataSegment(
					datatake.getDataSegments().iterator().next());
			restDataSegment.setDownlinkStart(OrbitTimeFormatter.format(TEST_START_TIME.plus(TEST_DURATION.plusMinutes(5))));
			
			ResponseEntity<RestDatatake> response = dsci.modifyDataSegment(restDataSegment.getId(), restDataSegment);
			
			assertEquals(HttpStatus.OK, response.getStatusCode(), "Unexpected HTTP status code");
			assertTrue(response.hasBody(), "Response body missing");
			
			RestDatatake responseDatatake = response.getBody();
			assertEquals(datatake.getId(), responseDatatake.getId(), "Database ID mismatch");
			
			RestDataSegment responseSegment = responseDatatake.getDataSegments().get(0);
			assertEquals(1, responseSegment.getSegmentNumber(), "Segment number mismatch"); // Note: Segments should be ordered!
			assertEquals(OrbitTimeFormatter.format(TEST_START_TIME.plus(TEST_DURATION.plusMinutes(5))), responseSegment.getDownlinkStart(), 
					"Segment downlink start mismatch");
			
			logger.log(GeneralMessage.UNIT_TEST_OK, "ModifyDataSegmentTests.testModifyDataSegment");
		}
		
		/**
		 * Test method for {@link de.dlr.proseo.dtmgr.rest.DatasegmentControllerImpl#modifyDataSegment(java.lang.Long, de.dlr.proseo.dtmgr.rest.model.RestDataSegment)}.
		 */
		@Test
		@DisplayName("modify returns 304 NOT MODIFIED on unchanged data segment")
		final void modifyReturnsNotModifiedOnUnchangedData() {
			
			Datatake datatake = createTestDatatake(testMissionData[0]);
			
			assertNotNull(datatake, "Datatake not created");
			assertEquals(2, datatake.getDataSegments().size(), "Not all segments created");
			
			RestDataSegment restDataSegment = DataSegmentUtil.toRestDataSegment(
					datatake.getDataSegments().iterator().next());
			
			ResponseEntity<RestDatatake> response = dsci.modifyDataSegment(restDataSegment.getId(), restDataSegment);
			
			assertEquals(HttpStatus.NOT_MODIFIED, response.getStatusCode(), "Unexpected HTTP status code");
			assertFalse(response.hasBody(), "Unexpected body returned");
			
			logger.log(GeneralMessage.UNIT_TEST_OK, "ModifyDataSegmentTests.modifyReturnsNotModifiedOnUnchangedData");
		}
		
		/**
		 * Test method for {@link de.dlr.proseo.dtmgr.rest.DatasegmentControllerImpl#modifyDataSegment(java.lang.Long, de.dlr.proseo.dtmgr.rest.model.RestDataSegment)}.
		 */
		@Test
		@DisplayName("modify returns 400 BAD_REQUEST on unprocessable input")
		final void modifyReturnsBadRequestOnInvalidInput() {
			
			Datatake datatake = createTestDatatake(testMissionData[0]);
			
			assertNotNull(datatake, "Datatake not created");
			assertEquals(2, datatake.getDataSegments().size(), "Not all segments created");
			
			RestDataSegment restDataSegment = DataSegmentUtil.toRestDataSegment(
					datatake.getDataSegments().iterator().next());
			
			// Delete mandatory attribute
			restDataSegment.setSensingStartTime(null);
			
			ResponseEntity<RestDatatake> response = dsci.modifyDataSegment(restDataSegment.getId(), restDataSegment);
			
			assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode(), "Unexpected HTTP status code");
			assertFalse(response.hasBody(), "Unexpected body returned");
			
			logger.log(GeneralMessage.UNIT_TEST_OK, "ModifyDataSegmentTests.modifyReturnsBadRequestOnInvalidInput");
		}
		
		/**
		 * Test method for {@link de.dlr.proseo.dtmgr.rest.DatasegmentControllerImpl#modifyDataSegment(java.lang.Long, de.dlr.proseo.dtmgr.rest.model.RestDataSegment)}.
		 */
		@Test
		@DisplayName("modify returns 404 NOT_FOUND on invalid database ID")
		final void modifyReturnsNotFoundOnInvalidInput() {
			
			Datatake datatake = createTestDatatake(testMissionData[0]);
			
			assertNotNull(datatake, "Datatake not created");
			assertEquals(2, datatake.getDataSegments().size(), "Not all segments created");
			
			RestDataSegment restDataSegment = DataSegmentUtil.toRestDataSegment(
					datatake.getDataSegments().iterator().next());
			
			ResponseEntity<RestDatatake> response = dsci.modifyDataSegment(DATASEGMENT_DB_ID_INVALID, restDataSegment);
			
			assertEquals(HttpStatus.NOT_FOUND, response.getStatusCode(), "Unexpected HTTP status code");
			assertFalse(response.hasBody(), "Unexpected body returned");
			
			logger.log(GeneralMessage.UNIT_TEST_OK, "ModifyDataSegmentTests.modifyReturnsBadRequestOnInvalidInput");
		}
		
		/**
		 * Test method for {@link de.dlr.proseo.dtmgr.rest.DatasegmentControllerImpl#modifyDataSegment(java.lang.Long, de.dlr.proseo.dtmgr.rest.model.RestDataSegment)}.
		 */
		@Test
		@DisplayName("modify returns 403 FORBIDDEN on cross-mission access")
		final void modifyReturnsForbiddenOnSecurityException() {
			
			Datatake datatake = createTestDatatake(testMissionData2[0]);
			
			assertNotNull(datatake, "Datatake not created");
			assertEquals(2, datatake.getDataSegments().size(), "Not all segments created");
			
			RestDataSegment restDataSegment = DataSegmentUtil.toRestDataSegment(
					datatake.getDataSegments().iterator().next());
			restDataSegment.setDownlinkStart(OrbitTimeFormatter.format(TEST_START_TIME.plus(TEST_DURATION.plusMinutes(5))));
			
			ResponseEntity<RestDatatake> response = dsci.modifyDataSegment(restDataSegment.getId(), restDataSegment);
			
			assertEquals(HttpStatus.FORBIDDEN, response.getStatusCode(), "Unexpected HTTP status code");
			assertFalse(response.hasBody(), "Unexpected body returned");
			
			logger.log(GeneralMessage.UNIT_TEST_OK, "ModifyDataSegmentTests.modifyReturnsForbiddenOnSecurityException");
		}
	}
}
