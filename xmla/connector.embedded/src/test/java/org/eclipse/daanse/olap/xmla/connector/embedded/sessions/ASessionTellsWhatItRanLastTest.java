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
 *   SmartCity Jena - initial
 *   Stefan Bischof (bipolis.org) - initial
 */
package org.eclipse.daanse.olap.xmla.connector.embedded.sessions;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.Set;

import org.eclipse.daanse.olap.xmla.connector.embedded.slicer.ShopWorld;
import org.eclipse.daanse.xmla.api.XmlaRequest;
import org.eclipse.daanse.xmla.api.auth.AuthenticatedIdentity;
import org.eclipse.daanse.xmla.api.auth.Claims;
import org.eclipse.daanse.xmla.api.auth.NamedPrincipal;
import org.eclipse.daanse.xmla.model.rowset.server.DiscoverSessionsRow;
import org.eclipse.emf.ecore.EObject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/**
 * Every request of a session is the session's command, as {@code DISCOVER_SESSIONS} reports it: a statement as it
 * was written, a Discover by its request type, as Analysis Services writes it in {@code SESSION_LAST_COMMAND}.
 */
class ASessionTellsWhatItRanLastTest {

    private static final String STATEMENT = "SELECT FROM [Shop]";

    private final ShopWorld shop = ShopWorld.open();

    @AfterEach
    void close() {
        shop.close();
    }

    private static AuthenticatedIdentity ann() {
        return new AuthenticatedIdentity(new NamedPrincipal("ann"), Set.of(), Claims.none());
    }

    /** A session of Ann's, which she can also look at from outside it. */
    private String annsSession() {
        String id = shop.connector().beginSession(XmlaRequest.anonymous()).orElseThrow();
        shop.connector().bindIdentity(id, ann());
        return id;
    }

    private DiscoverSessionsRow rowOf(String sessionId, XmlaRequest caller) {
        List<EObject> rows = shop.discover("DISCOVER_SESSIONS", Map.of(), caller);
        return rows.stream().map(DiscoverSessionsRow.class::cast).filter(row -> sessionId.equals(row.getSessionId()))
                .findFirst().orElseThrow(() -> new AssertionError("no row for the session among " + rows.size()));
    }

    @Test
    void aStatementIsTheLastCommandAsItWasWritten() {
        String id = annsSession();
        shop.answer(STATEMENT, properties -> {
        }, XmlaRequest.anonymous().withSession(id));

        DiscoverSessionsRow row = rowOf(id, XmlaRequest.anonymous().withIdentity(ann()));

        assertThat(row.getSessionLastCommand()).as("the statement the session ran").isEqualTo(STATEMENT);
        assertThat(row.getSessionCommandCount()).as("one command so far").isEqualTo(1);
        assertThat(row.getSessionLastCommandEndTime()).as("it has ended").isNotNull();
    }

    @Test
    void aDiscoverIsTheLastCommandByItsRequestType() {
        String id = annsSession();

        DiscoverSessionsRow row = rowOf(id, XmlaRequest.anonymous().withSession(id));

        assertThat(row.getSessionLastCommand()).as("the request asking, by its request type")
                .isEqualTo("DISCOVER_SESSIONS");
        assertThat(row.getSessionCommandCount()).as("the asking request is the first command").isEqualTo(1);
    }

    @Test
    void aRequestInNoSessionIsNoSessionsCommand() {
        String id = annsSession();
        shop.answer(STATEMENT, properties -> {
        }, XmlaRequest.anonymous());

        DiscoverSessionsRow row = rowOf(id, XmlaRequest.anonymous().withIdentity(ann()));

        assertThat(row.getSessionCommandCount()).as("the statement outside the session").isZero();
        assertThat(row.getSessionLastCommand()).as("nothing ran in the session").isNull();
    }
}
