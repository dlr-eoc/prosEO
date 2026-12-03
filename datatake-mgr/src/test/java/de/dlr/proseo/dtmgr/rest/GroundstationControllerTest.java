/**
 * GroundstationControllerTest.java
 * 
 * (C) 2026 Dr. Bassler & Co. Managementberatung GmbH
 */
package de.dlr.proseo.dtmgr.rest;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;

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
import de.dlr.proseo.dtmgr.rest.model.RestGroundStation;
import de.dlr.proseo.logging.logger.ProseoLogger;
import de.dlr.proseo.logging.messages.GeneralMessage;
import de.dlr.proseo.model.GroundStation;
import de.dlr.proseo.model.service.RepositoryService;

/**
 * Testing the service methods required to create, modify and delete ground stations
 * in the prosEO database, and to query the database about ground stations
 * 
 * @author Dr. Thomas Bassler
 */
@SpringBootTest(classes = DatatakeManagerApplication.class)
@WithMockUser(username = "UTM-testuser", roles = {})
@Transactional
@TestInstance(Lifecycle.PER_CLASS)
@DisplayName("GroundstationControllerTest")
class GroundstationControllerTest {
	
	// Test data
	private static final String TEST_GS_ID = "GS1";
	private static final String TEST_GS_ID_INVALID = "GS2";
	private static final String TEST_GS_NAME = "Ground Station No. 1";

	// Test query parameters
	private static final Long RECORD_FROM = 0L;
	private static final Long RECORD_TO = 10L;
	private static final String[] ORDER_BY = { "id DESC" };
	private static final long GS_DB_ID_INVALID = 421L;
	
	/** A logger for this class */
	private static ProseoLogger logger = new ProseoLogger(GroundstationControllerTest.class);

	/** The datatake controller under test */
	@Autowired
	GroundstationControllerImpl gsci;

	/**
	 * @throws java.lang.Exception
	 */
	@BeforeAll
	static void setUpBeforeClass() throws Exception {
	}

	/**
	 * @throws java.lang.Exception
	 */
	@AfterAll
	static void tearDownAfterClass() throws Exception {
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
	 * Create a test ground station
	 * 
	 * @return the newly created ground station
	 */
	private GroundStation createTestGroundStation() {
		
		logger.trace("... creating ground station {}", TEST_GS_ID);
		
		GroundStation groundStation = new GroundStation();
		groundStation.setStationId(TEST_GS_ID);
		groundStation.setStationName(TEST_GS_NAME);
		groundStation = RepositoryService.getGroundStationRepository().save(groundStation);
		
		return groundStation;
	}

	// ------------------------------------------------------------------
	// getGroundStations
	// ------------------------------------------------------------------

	@Nested
	@DisplayName("getGroundStations(...)")
	class GetGroundStationTests {
		
		/**
		 * Test method for {@link de.dlr.proseo.dtmgr.rest.GroundstationControllerImpl#getGroundStations(java.lang.String, java.lang.String, java.lang.Long, java.lang.Long, java.lang.String[])}.
		 */
		@Test
		@DisplayName("get returns 200 OK with the ground station list from the manager")
		final void testGetGroundStations() {
			createTestGroundStation();
			
			ResponseEntity<List<RestGroundStation>> response =
					gsci.getGroundStations(TEST_GS_ID, TEST_GS_NAME, RECORD_FROM, RECORD_TO, ORDER_BY);

			assertEquals(HttpStatus.OK, response.getStatusCode(), "Unexpected HTTP status code");
			assertTrue(response.hasBody(), "Response body missing");
			assertEquals(1, response.getBody().size(), "Unexpected number of datatakes returned");

			logger.log(GeneralMessage.UNIT_TEST_OK, "GetGroundStationTests.testGetGroundStations");
		}

		/**
		 * Test method for {@link de.dlr.proseo.dtmgr.rest.GroundstationControllerImpl#getGroundStations(java.lang.String, java.lang.String, java.lang.Long, java.lang.Long, java.lang.String[])}.
		 */
		@Test
		@DisplayName("get passes null for all optional criteria when no filter is given")
		final void getPassesNullCriteriaToManager() {
			createTestGroundStation();
			
			ResponseEntity<List<RestGroundStation>> response =
					gsci.getGroundStations(null, null, null, null, null);

			assertEquals(HttpStatus.OK, response.getStatusCode(), "Unexpected HTTP status code");
			assertTrue(response.hasBody(), "Response body missing");
			assertEquals(1, response.getBody().size(), "Unexpected number of datatakes returned");

			logger.log(GeneralMessage.UNIT_TEST_OK, "GetGroundStationTests.getPassesNullCriteriaToManager");
		}

		/**
		 * Test method for {@link de.dlr.proseo.dtmgr.rest.GroundstationControllerImpl#getGroundStations(java.lang.String, java.lang.String, java.lang.Long, java.lang.Long, java.lang.String[])}.
		 */
		@Test
		@DisplayName("get returns 400 BAD_REQUEST with error headers on IllegalArgumentException")
		final void getReturnsBadRequestOnIllegalArgumentException() {
			createTestGroundStation();
			
			ResponseEntity<List<RestGroundStation>> response =
					gsci.getGroundStations(TEST_GS_ID, TEST_GS_NAME, RECORD_TO, RECORD_FROM, ORDER_BY);

			assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode(), "Unexpected HTTP status code for bad record numbers");
			assertFalse(response.hasBody(), "Unexpected body returned");

			logger.log(GeneralMessage.UNIT_TEST_OK, "GetGroundStationTests.getReturnsBadRequestOnIllegalArgumentException");
		}

		/**
		 * Test method for {@link de.dlr.proseo.dtmgr.rest.GroundstationControllerImpl#getGroundStations(java.lang.String, java.lang.String, java.lang.Long, java.lang.Long, java.lang.String[])}.
		 */
		@Test
		@DisplayName("get returns 404 NOT_FOUND with error headers on EntityNotFoundException")
		final void getReturnsNotFoundOnEntityNotFoundException() {
			createTestGroundStation();
			
			ResponseEntity<List<RestGroundStation>> response =
					gsci.getGroundStations(TEST_GS_ID_INVALID, TEST_GS_NAME, RECORD_FROM, RECORD_TO, ORDER_BY);

			assertEquals(HttpStatus.OK, response.getStatusCode(), "Unexpected HTTP status code");
			assertTrue(response.hasBody(), "Response body missing");
			assertEquals(1, response.getBody().size(), "Unexpected number of datatakes returned");

			logger.log(GeneralMessage.UNIT_TEST_OK, "GetGroundStationTests.getReturnsNotFoundOnEntityNotFoundException");
		}

	}

	// ------------------------------------------------------------------
	// createGroundStation
	// ------------------------------------------------------------------

	@Nested
	@DisplayName("createGroundStation(...)")
	class CreateGroundStationTests {
		
		/**
		 * Test method for {@link de.dlr.proseo.dtmgr.rest.GroundstationControllerImpl#createGroundStation(de.dlr.proseo.dtmgr.rest.model.RestGroundStation)}.
		 */
		@Test
		@DisplayName("create returns 201 CREATED with the new ground station")
		final void testCreateGroundStation() {
			RestGroundStation restGroundStation = new RestGroundStation();
			restGroundStation.setStationId(TEST_GS_ID);
			restGroundStation.setStationName(TEST_GS_NAME);
			
			ResponseEntity<RestGroundStation> response = gsci.createGroundStation(restGroundStation);
			
			assertEquals(HttpStatus.CREATED, response.getStatusCode(),  "Unexpected HTTP status code");
			assertTrue(response.hasBody(), "Response body missing");
			assertEquals(TEST_GS_ID, response.getBody().getStationId(), "Ground station ID mismatch");

			logger.log(GeneralMessage.UNIT_TEST_OK, "CreateGroundStationTests.testCreateGroundStation");
		}

		/**
		 * Test method for {@link de.dlr.proseo.dtmgr.rest.GroundstationControllerImpl#createGroundStation(de.dlr.proseo.dtmgr.rest.model.RestGroundStation)}.
		 */
		@Test
		@DisplayName("create returns 400 BAD_REQUEST due to bad input data")
		final void createReturnsBadRequestOnInvalidInput() {
			RestGroundStation restGroundStation = new RestGroundStation();
			restGroundStation.setStationId(null);
			restGroundStation.setStationName(TEST_GS_NAME);
			
			ResponseEntity<RestGroundStation> response = gsci.createGroundStation(restGroundStation);
			
			assertEquals(HttpStatus.CREATED, response.getStatusCode(),  "Unexpected HTTP status code");
			assertTrue(response.hasBody(), "Response body missing");
			assertEquals(TEST_GS_ID, response.getBody().getStationId(), "Ground station ID mismatch");

			logger.log(GeneralMessage.UNIT_TEST_OK, "CreateGroundStationTests.createReturnsBadRequestOnInvalidInput");
		}

	}
		
	// ------------------------------------------------------------------
	// countGroundStations
	// ------------------------------------------------------------------

	@Nested
	@DisplayName("countGroundStations(...)")
	class CountGroundStationTests {
		
		/**
		 * Test method for {@link de.dlr.proseo.dtmgr.rest.GroundstationControllerImpl#countGroundStations(java.lang.String, java.lang.String)}.
		 */
		@Test
		@DisplayName("count returns 200 OK with the number of ground stations")
		final void testCountGroundStations() {
			createTestGroundStation();
			
			ResponseEntity<?> response = gsci.countGroundStations(TEST_GS_ID, TEST_GS_NAME);

			assertEquals(HttpStatus.OK, response.getStatusCode(), "Unexpected HTTP status code");
			assertTrue(response.hasBody(), "Response body missing");
			assertEquals("1", response.getBody().toString(), "Unexpected number of ground stations returned");

			logger.log(GeneralMessage.UNIT_TEST_OK, "GetGroundStationTests.testGetGroundStations");
		}

		/**
		 * Test method for {@link de.dlr.proseo.dtmgr.rest.GroundstationControllerImpl#countGroundStations(java.lang.String, java.lang.String)}.
		 */
		@Test
		@DisplayName("count returns 404 NOT_FOUND due to invalid search criteria")
		final void countReturnsNotFoundOnInvalidInput() {
			createTestGroundStation();
			
			ResponseEntity<?> response = gsci.countGroundStations(TEST_GS_ID_INVALID, TEST_GS_NAME);

			assertEquals(HttpStatus.NOT_FOUND, response.getStatusCode(), "Unexpected HTTP status code");
			assertFalse(response.hasBody(), "Unexpected body returned");

			logger.log(GeneralMessage.UNIT_TEST_OK, "GetGroundStationTests.countReturnsNotFoundOnInvalidInput");
		}

	}
		
	// ------------------------------------------------------------------
	// getGroundStationById
	// ------------------------------------------------------------------

	@Nested
	@DisplayName("getGroundStationById(...)")
	class GetGroundStationByIdTests {
		
		/**
		 * Test method for {@link de.dlr.proseo.dtmgr.rest.GroundstationControllerImpl#getGroundStationById(java.lang.Long)}.
		 */
		@Test
		@DisplayName("getById returns 200 OK with the requested datatake")
		final void testGetGroundStationById() {
			GroundStation groundStation = createTestGroundStation();
			
			ResponseEntity<RestGroundStation> response = gsci.getGroundStationById(groundStation.getId());

			assertEquals(HttpStatus.OK, response.getStatusCode(),  "Unexpected HTTP status code");
			assertTrue(response.hasBody(), "Response body missing");
			assertEquals(groundStation.getId(), response.getBody().getId(), "Ground station database ID mismatch");

			logger.log(GeneralMessage.UNIT_TEST_OK, "GetDatatakeByIddTests.testGetDatatakeById");
		}

		/**
		 * Test method for {@link de.dlr.proseo.dtmgr.rest.GroundstationControllerImpl#getGroundStationById(java.lang.Long)}.
		 */
		@Test
		@DisplayName("getById returns 404 NOT_FOUND due to invalid database ID")
		final void byidReturnsNotFoundOnInvalidId() {
			
			ResponseEntity<RestGroundStation> response = gsci.getGroundStationById(GS_DB_ID_INVALID);

			assertEquals(HttpStatus.NOT_FOUND, response.getStatusCode(),  "Unexpected HTTP status code");
			assertFalse(response.hasBody(), "Unexpected body returned");

			logger.log(GeneralMessage.UNIT_TEST_OK, "GetDatatakeByIddTests.byidReturnsNotFoundOnInvalidId");
		}

	}
		
	// ------------------------------------------------------------------
	// deleteGroundStationById
	// ------------------------------------------------------------------

	@Nested
	@DisplayName("deleteGroundStationById(...)")
	class DeleteGroundStationByIdTests {
		
		/**
		 * Test method for {@link de.dlr.proseo.dtmgr.rest.GroundstationControllerImpl#deleteGroundStationById(java.lang.Long)}.
		 */
		@Test
		@DisplayName("delete returns 204 NO_CONTENT with empty body")
		final void testDeleteGroundStationById() {
			GroundStation groundStation = createTestGroundStation();
			
			ResponseEntity<?> response = gsci.deleteGroundStationById(groundStation.getId());
			
			assertEquals(HttpStatus.NO_CONTENT, response.getStatusCode(),  "Unexpected HTTP status code");
			assertFalse(response.hasBody(), "Unexpected body returned");

			logger.log(GeneralMessage.UNIT_TEST_OK, "DeleteGroundStationByIdTests.testDeleteGroundStationById");
		}

		/**
		 * Test method for {@link de.dlr.proseo.dtmgr.rest.GroundstationControllerImpl#deleteGroundStationById(java.lang.Long)}.
		 */
		@Test
		@DisplayName("delete returns 404 NOT_FOUND on invalid database ID")
		final void deleteReturnsNotFoundOnInvalidInput() {
			
			ResponseEntity<?> response = gsci.deleteGroundStationById(GS_DB_ID_INVALID);
			
			assertEquals(HttpStatus.NOT_FOUND, response.getStatusCode(),  "Unexpected HTTP status code");
			assertFalse(response.hasBody(), "Unexpected body returned");

			logger.log(GeneralMessage.UNIT_TEST_OK, "DeleteGroundStationByIdTests.deleteReturnsNotFoundOnInvalidInput");
		}

	}
		
	// ------------------------------------------------------------------
	// modifyGroundStation
	// ------------------------------------------------------------------

	@Nested
	@DisplayName("modifyGroundStation(...)")
	class ModifyGroundStationTests {
		
		/**
		 * Test method for {@link de.dlr.proseo.dtmgr.rest.GroundstationControllerImpl#modifyGroundStation(java.lang.Long, de.dlr.proseo.dtmgr.rest.model.RestGroundStation)}.
		 */
		@Test
		@DisplayName("modify returns 200 OK with the updated datatake")
		final void testModifyGroundStation() {
			GroundStation groundStation = createTestGroundStation();
			
			ResponseEntity<RestGroundStation> response = gsci.getGroundStationById(groundStation.getId());
			
			assertEquals(HttpStatus.OK, response.getStatusCode(), "Unexpected HTTP status code");
			assertTrue(response.hasBody(), "Response body missing");
			
			RestGroundStation restGroundStation = response.getBody();
			restGroundStation.setStationName("something");
			
			response = gsci.modifyGroundStation(restGroundStation.getId(), restGroundStation);
			
			assertEquals(HttpStatus.OK, response.getStatusCode(), "Unexpected HTTP status code");
			assertTrue(response.hasBody(), "Response body missing");
			assertEquals(restGroundStation.getStationName(), response.getBody().getStationName(), "Station name mismatch");
			
			logger.log(GeneralMessage.UNIT_TEST_OK, "ModifyGroundStationTests.testModifyGroundStation");
		}

		/**
		 * Test method for {@link de.dlr.proseo.dtmgr.rest.GroundstationControllerImpl#modifyGroundStation(java.lang.Long, de.dlr.proseo.dtmgr.rest.model.RestGroundStation)}.
		 */
		@Test
		@DisplayName("modify returns 304 NOT MODIFIED on unchanged datatake")
		final void modifyReturnsNotModifiedOnUnchangedData() {
			GroundStation groundStation = createTestGroundStation();
			
			ResponseEntity<RestGroundStation> response = gsci.getGroundStationById(groundStation.getId());
			
			assertEquals(HttpStatus.OK, response.getStatusCode(), "Unexpected HTTP status code");
			assertTrue(response.hasBody(), "Response body missing");
			
			RestGroundStation restGroundStation = response.getBody();
			
			response = gsci.modifyGroundStation(restGroundStation.getId(), restGroundStation);
			
			assertEquals(HttpStatus.NOT_MODIFIED, response.getStatusCode(), "Unexpected HTTP status code");
			assertFalse(response.hasBody(), "Unexpected body returned");
			
			logger.log(GeneralMessage.UNIT_TEST_OK, "ModifyGroundStationTests.modifyReturnsNotModifiedOnUnchangedData");
		}

		/**
		 * Test method for {@link de.dlr.proseo.dtmgr.rest.GroundstationControllerImpl#modifyGroundStation(java.lang.Long, de.dlr.proseo.dtmgr.rest.model.RestGroundStation)}.
		 */
		@Test
		@DisplayName("modify returns 400 BAD_REQUEST on unprocessable input")
		final void modifyReturnsBadRequestOnInvalidInput() {
			GroundStation groundStation = createTestGroundStation();
			
			ResponseEntity<RestGroundStation> response = gsci.getGroundStationById(groundStation.getId());
			
			assertEquals(HttpStatus.OK, response.getStatusCode(), "Unexpected HTTP status code");
			assertTrue(response.hasBody(), "Response body missing");
			
			RestGroundStation restGroundStation = response.getBody();
			restGroundStation.setStationId(null);
			
			response = gsci.modifyGroundStation(restGroundStation.getId(), restGroundStation);
			
			assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode(), "Unexpected HTTP status code");
			assertFalse(response.hasBody(), "Unexpected body returned");
			
			logger.log(GeneralMessage.UNIT_TEST_OK, "ModifyGroundStationTests.modifyReturnsBadRequestOnInvalidInput");
		}

		/**
		 * Test method for {@link de.dlr.proseo.dtmgr.rest.GroundstationControllerImpl#modifyGroundStation(java.lang.Long, de.dlr.proseo.dtmgr.rest.model.RestGroundStation)}.
		 */
		@Test
		@DisplayName("modify returns 404 NOT_FOUND on invalid database ID")
		final void modifyReturnsNotFoundOnInvalidInput() {
			GroundStation groundStation = createTestGroundStation();
			
			ResponseEntity<RestGroundStation> response = gsci.getGroundStationById(groundStation.getId());
			
			assertEquals(HttpStatus.OK, response.getStatusCode(), "Unexpected HTTP status code");
			assertTrue(response.hasBody(), "Response body missing");
			
			RestGroundStation restGroundStation = response.getBody();
			restGroundStation.setStationName("something");
			
			response = gsci.modifyGroundStation(GS_DB_ID_INVALID, restGroundStation);
			
			assertEquals(HttpStatus.NOT_FOUND, response.getStatusCode(), "Unexpected HTTP status code");
			assertFalse(response.hasBody(), "Unexpected body returned");
			
			logger.log(GeneralMessage.UNIT_TEST_OK, "ModifyGroundStationTests.modifyReturnsNotFoundOnInvalidInput");
		}

	}
		
}
