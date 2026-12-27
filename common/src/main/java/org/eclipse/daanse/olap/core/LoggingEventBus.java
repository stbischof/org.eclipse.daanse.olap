/*
* Copyright (c) 2025 Contributors to the Eclipse Foundation.
*
* This program and the accompanying materials are made
* available under the terms of the Eclipse Public License 2.0
* which is available at https://www.eclipse.org/legal/epl-2.0/
*
* SPDX-License-Identifier: EPL-2.0
*
* Contributors:
*   SmartCity Jena - initial
*   Stefan Bischof (bipolis.org) - initial
*/
package org.eclipse.daanse.olap.core;

import org.eclipse.daanse.olap.api.monitor.EventBus;
import org.eclipse.daanse.olap.api.monitor.event.Event;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class LoggingEventBus implements EventBus {
	private final Logger logger;

	public LoggingEventBus() {
		this(LoggerFactory.getLogger(LoggingEventBus.class));
	}

	/** A bus that logs to this logger; the seam a test watches it through. */
	LoggingEventBus(Logger logger) {
		this.logger = logger;
	}

	/**
	 * Logs the event on DEBUG, and builds its text only then. A bus never throws: an event whose text
	 * cannot be built is logged as such, so the engine that sent it goes on.
	 */
	@Override
	public void accept(Event event) {
		try {
			if (logger.isDebugEnabled()) {
				logger.debug(event.toString());
			}
		} catch (RuntimeException e) {
			logger.warn("an event could not be logged: " + event.getClass().getName(), e);
		}
	}

}
