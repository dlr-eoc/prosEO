/**
 * NotModifiedException.java
 *
 * (C) 2026 Dr. Bassler & Co. Managementberatung GmbH
 */
package de.dlr.proseo.dtmgr.rest;

/**
 * Exception indicating that a request was not executed, because it would not change any data (e. g. adding an element which
 * is already present); the REST interface returns HTTP status "NOT_MODIFIED" with the exception message as warning
 *
 * @author Dr. Thomas Bassler supported by Claude
 */
public class NotModifiedException extends RuntimeException {

	private static final long serialVersionUID = 1L;

	/**
	 * Creates a new exception with the given (already logged) message
	 *
	 * @param message the message explaining why no data was changed
	 */
	public NotModifiedException(String message) {
		super(message);
	}
}
