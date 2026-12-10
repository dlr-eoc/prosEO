/**
 * DatatakeMgrHelperTest.java
 *
 * (C) 2026 Dr. Bassler & Co. Managementberatung GmbH
 */
package de.dlr.proseo.dtmgr.rest;

import static org.junit.jupiter.api.Assertions.*;

import java.time.Instant;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.dlr.proseo.logging.logger.ProseoLogger;
import de.dlr.proseo.logging.messages.GeneralMessage;

/**
 * Unit tests for the helper methods of the Datatake Manager, which do not require database access (and hence no Spring
 * application context)
 *
 * @author Dr. Thomas Bassler supported by Claude
 */
@DisplayName("DatatakeMgrHelperTest")
class DatatakeMgrHelperTest {

	// Test data
	private static final String TIME_FROM = "2026-01-01T00:00:00";
	private static final String TIME_TO = "2026-01-31T23:59:59.999999";
	private static final String CONTEXT = "test objects";

	/** The helper under test (no injected dependencies are needed for the tested methods) */
	private DatatakeMgrHelper helper = new DatatakeMgrHelper();

	/** A logger for this class */
	private static ProseoLogger logger = new ProseoLogger(DatatakeMgrHelperTest.class);

	/**
	 * Test method for {@link de.dlr.proseo.dtmgr.rest.DatatakeMgrHelper#parseTimeInterval(String, String, String)}.
	 */
	@Test
	@DisplayName("parseTimeInterval returns the limits of valid time intervals")
	final void testParseTimeInterval() {
		// Closed interval
		Instant[] interval = helper.parseTimeInterval(TIME_FROM, TIME_TO, CONTEXT);
		assertEquals(2, interval.length, "Unexpected array length");
		assertEquals(Instant.parse(TIME_FROM + "Z"), interval[0], "Lower limit mismatch");
		assertEquals(Instant.parse(TIME_TO + "Z"), interval[1], "Upper limit mismatch");

		// Equal limits
		interval = helper.parseTimeInterval(TIME_FROM, TIME_FROM, CONTEXT);
		assertEquals(interval[0], interval[1], "Equal limits not accepted");

		// Half-open intervals
		interval = helper.parseTimeInterval(null, TIME_TO, CONTEXT);
		assertNull(interval[0], "Lower limit not null");
		assertEquals(Instant.parse(TIME_TO + "Z"), interval[1], "Upper limit mismatch for open lower limit");

		interval = helper.parseTimeInterval(TIME_FROM, null, CONTEXT);
		assertEquals(Instant.parse(TIME_FROM + "Z"), interval[0], "Lower limit mismatch for open upper limit");
		assertNull(interval[1], "Upper limit not null");

		// Unlimited interval
		interval = helper.parseTimeInterval(null, null, CONTEXT);
		assertNull(interval[0], "Lower limit not null for unlimited interval");
		assertNull(interval[1], "Upper limit not null for unlimited interval");

		logger.log(GeneralMessage.UNIT_TEST_OK, "DatatakeMgrHelperTest.testParseTimeInterval");
	}

	/**
	 * Test method for {@link de.dlr.proseo.dtmgr.rest.DatatakeMgrHelper#parseTimeInterval(String, String, String)}.
	 */
	@Test
	@DisplayName("parseTimeInterval throws IllegalArgumentException on invalid time intervals")
	final void parseTimeIntervalThrowsOnInvalidInput() {
		assertThrows(IllegalArgumentException.class, () -> helper.parseTimeInterval(TIME_TO, TIME_FROM, CONTEXT),
				"IllegalArgumentException expected for lower limit after upper limit");
		assertThrows(IllegalArgumentException.class, () -> helper.parseTimeInterval("not-a-time", TIME_TO, CONTEXT),
				"IllegalArgumentException expected for unparseable lower limit");
		assertThrows(IllegalArgumentException.class, () -> helper.parseTimeInterval(TIME_FROM, "2026-13-01T00:00:00", CONTEXT),
				"IllegalArgumentException expected for invalid upper limit");

		logger.log(GeneralMessage.UNIT_TEST_OK, "DatatakeMgrHelperTest.parseTimeIntervalThrowsOnInvalidInput");
	}
}
