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
import org.eclipse.daanse.xmla.model.rowset.server.DiscoverCommandsRow;
import org.eclipse.emf.ecore.EObject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/**
 * {@code DISCOVER_COMMANDS} tells the command each of the caller's sessions ran last, or runs now, as Analysis
 * Services does: a running command has no end time, an ended one has; a session that ran nothing has no row.
 */
class DiscoverCommandsTellsTheCommandOfEachSessionTest {

    private static final String STATEMENT = "SELECT FROM [Shop]";

    private final ShopWorld shop = ShopWorld.open();

    @AfterEach
    void close() {
        shop.close();
    }

    private static AuthenticatedIdentity named(String name) {
        return new AuthenticatedIdentity(new NamedPrincipal(name), Set.of(), Claims.none());
    }

    private String sessionOf(String name) {
        String id = shop.connector().beginSession(XmlaRequest.anonymous()).orElseThrow();
        shop.connector().bindIdentity(id, named(name));
        return id;
    }

    private List<DiscoverCommandsRow> commands(XmlaRequest caller) {
        List<EObject> rows = shop.discover("DISCOVER_COMMANDS", Map.of(), caller);
        return rows.stream().map(DiscoverCommandsRow.class::cast).toList();
    }

    @Test
    void aSessionThatRanNothingHasNoRow() {
        sessionOf("ann");

        assertThat(commands(XmlaRequest.anonymous().withIdentity(named("ann")))).as("nothing ran in the session")
                .isEmpty();
    }

    @Test
    void anEndedCommandIsTheStatementWithItsEnd() {
        String id = sessionOf("ann");
        shop.answer(STATEMENT, properties -> {
        }, XmlaRequest.anonymous().withSession(id));

        List<DiscoverCommandsRow> rows = commands(XmlaRequest.anonymous().withIdentity(named("ann")));

        assertThat(rows).as("one row for the one session").hasSize(1);
        DiscoverCommandsRow row = rows.getFirst();
        assertThat(row.getCommandText()).as("the statement as written").isEqualTo(STATEMENT);
        assertThat(row.getSessionCommandCount()).as("one command so far").isEqualTo(1);
        assertThat(row.getCommandStartTime()).as("when it began").isNotNull();
        assertThat(row.getCommandEndTime()).as("when it ended").isNotNull();
        assertThat(row.getCommandElapsedTimeMs()).as("how long it ran").isNotNegative();
        assertThat(row.getCommandReads()).as("a cost this server does not measure").isZero();
    }

    @Test
    void theRunningCommandIsTheQuestionWithoutAnEnd() {
        String id = sessionOf("ann");

        List<DiscoverCommandsRow> rows = commands(XmlaRequest.anonymous().withSession(id));

        assertThat(rows).as("the asking session").hasSize(1);
        assertThat(rows.getFirst().getCommandText()).as("the request asking, by its request type")
                .isEqualTo("DISCOVER_COMMANDS");
        assertThat(rows.getFirst().getCommandEndTime()).as("it still runs").isNull();
    }

    @Test
    void somebodyElsesCommandIsNotTold() {
        String id = sessionOf("ann");
        shop.answer(STATEMENT, properties -> {
        }, XmlaRequest.anonymous().withSession(id));

        assertThat(commands(XmlaRequest.anonymous().withIdentity(named("bob")))).as("Ann's session, asked by Bob")
                .isEmpty();
    }
}
