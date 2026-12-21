/*
 * Copyright (c) 2026 Contributors to the Eclipse Foundation.
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 *
 * Contributors:
 *   Stefan Bischof (bipolis.org) - initial
 */
package org.eclipse.daanse.olap.xmla.connector.execute;

import java.sql.SQLException;
import java.util.Collection;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

import org.eclipse.daanse.olap.api.execution.Statement;
import org.eclipse.daanse.xmla.model.xmla.Cancel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The statements this connector has running, so that a later request can cancel one.
 *
 * <p>A cancel arrives on a request of its own, with nothing of the running query in hand; it reaches the statement
 * only through what is written down here. An entry is removed when its statement ends, however it ends.
 */
final class RunningStatements {

    private static final Logger LOGGER = LoggerFactory.getLogger(RunningStatements.class);

    /**
     * One running statement.
     *
     * @param sessionId    the session of the request, or {@code null} when it had none
     * @param connectionId the connection the statement runs on
     * @param statement    the statement itself
     */
    record Running(String sessionId, long connectionId, Statement statement) {
    }

    private final Collection<Running> running = ConcurrentHashMap.newKeySet();

    /** Writes down a statement and answers the entry that takes it off the list again. */
    Running add(String sessionId, long connectionId, Statement statement) {
        Running entry = new Running(sessionId, connectionId, Objects.requireNonNull(statement, "statement"));
        running.add(entry);
        return entry;
    }

    void remove(Running entry) {
        running.remove(entry);
    }

    /**
     * Cancels what a Cancel command names, within the caller's own session: the statements of a connection it names,
     * else of the session it names, else of the caller's session.
     * <p>
     * What runs in another session is left alone; this server knows no right to cancel the commands of others. A
     * cancel by SPID names a number this server does not give and cancels nothing.
     *
     * @param own the caller's session, or {@code null} when the request has none
     * @return how many were cancelled
     */
    int cancel(Cancel command, String own) {
        String session = command.getSessionID() != null ? command.getSessionID() : own;
        Integer connectionId = command.getConnectionID();
        Predicate<Running> choice;
        if (connectionId != null && connectionId >= 0) {
            choice = entry -> entry.connectionId() == connectionId.longValue();
        } else if (command.getSPID() != null) {
            LOGGER.debug("a cancel by SPID {} names a number this server does not give", command.getSPID());
            return 0;
        } else if (session != null) {
            choice = entry -> session.equals(entry.sessionId());
        } else {
            LOGGER.debug("a cancel outside a session names nothing to cancel");
            return 0;
        }
        Predicate<Running> ownSession = entry -> own != null && own.equals(entry.sessionId());
        if (running.stream().anyMatch(choice.and(ownSession.negate()))) {
            LOGGER.warn("a cancel in session {} names commands of another session; those are left running", own);
        }
        return cancel(choice.and(ownSession));
    }

    /**
     * Cancels every statement the choice picks out.
     *
     * @return how many were cancelled; nothing running is not a failure
     */
    private int cancel(Predicate<Running> choice) {
        int cancelled = 0;
        for (Running entry : running) {
            if (!choice.test(entry)) {
                continue;
            }
            try {
                entry.statement().cancel();
                cancelled++;
            } catch (SQLException over) {
                // a statement that is already over refuses to be cancelled; the query it named runs no more
                LOGGER.debug("statement of session {} is no longer cancellable: {}", entry.sessionId(),
                        over.getMessage());
            }
        }
        return cancelled;
    }
}
