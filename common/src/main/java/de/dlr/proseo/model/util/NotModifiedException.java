/**
 * NotModifiedException.java
 *
 * (C) 2026 Dr. Bassler & Co. Managementberatung GmbH
 */
package de.dlr.proseo.model.util;

/**
 * Exception indicating that a request was not executed, because it would not change any data (e. g. a modification request
 * with unchanged data or adding an element which is already present); REST interfaces will usually respond with HTTP status
 * "NOT_MODIFIED" and the exception message as warning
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
