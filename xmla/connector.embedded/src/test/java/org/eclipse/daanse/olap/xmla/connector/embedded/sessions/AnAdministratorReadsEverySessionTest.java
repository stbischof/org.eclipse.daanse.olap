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

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.xml.stream.XMLStreamException;

import org.eclipse.daanse.olap.xmla.connector.embedded.slicer.ShopWorld;
import org.eclipse.daanse.xmla.api.XmlaRequest;
import org.eclipse.daanse.xmla.api.auth.NamedPrincipal;
import org.eclipse.daanse.xmla.model.io.XmlaMessageCodec;
import org.eclipse.daanse.xmla.model.rowset.server.DaanseschemaSessionRequestsRow;
import org.eclipse.daanse.xmla.model.rowset.server.DiscoverSessionsRow;
import org.eclipse.daanse.xmla.model.rowset.server.RowsetServerPackage;
import org.eclipse.daanse.xmla.server.adapter.emf.EmfXmlaAdapter;
import org.eclipse.emf.ecore.EClass;
import org.eclipse.emf.ecore.EObject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/**
 * An administrator of the server, as the configuration names it, reads the sessions, commands and requests of every
 * caller and may restrict them to any session; anyone else reads only those of its own sessions.
 */
class AnAdministratorReadsEverySessionTest {

    private static final Pattern SESSION_ID = Pattern.compile("SessionId=\"([^\"]*)\"");

    private static final String ENVELOPE = """
            <soap:Envelope xmlns:soap="http://schemas.xmlsoap.org/soap/envelope/">\
            <soap:Header>%s</soap:Header>\
            <soap:Body>%s</soap:Body></soap:Envelope>""";

    private static final String BEGIN = "<BeginSession xmlns=\"urn:schemas-microsoft-com:xml-analysis\"/>";

    private static final String QUERY = """
            <Execute xmlns="urn:schemas-microsoft-com:xml-analysis">\
            <Command><Statement>SELECT FROM [Shop]</Statement></Command>\
            <Properties><PropertyList><Catalog>Shop</Catalog><Format>Multidimensional</Format>\
            <Content>SchemaData</Content></PropertyList></Properties></Execute>""";

    private static final String DISCOVER = """
            <Discover xmlns="urn:schemas-microsoft-com:xml-analysis">\
            <RequestType>%s</RequestType>\
            <Restrictions><RestrictionList>%s</RestrictionList></Restrictions>\
            <Properties><PropertyList/></Properties></Discover>""";

    /** The role the configuration names as administering the server. */
    private static final String AUDITOR = "Auditor";

    private static final XmlaRequest ANN = caller("ann");
    private static final XmlaRequest BOB = caller("bob");
    private static final XmlaRequest SCORER = caller("scorer", AUDITOR);

    private final ShopWorld shop = ShopWorld.open();

    @AfterEach
    void close() {
        shop.close();
    }

    private static XmlaRequest caller(String name, String... roles) {
        return new XmlaRequest(new NamedPrincipal(name), Set.of(roles), Map.of(), null, null);
    }

    private String send(XmlaRequest caller, String headers, String body) {
        EmfXmlaAdapter adapter = new EmfXmlaAdapter(shop.connector(), shop.connector(), null);
        ByteArrayOutputStream answer = new ByteArrayOutputStream();
        adapter.handle(new ByteArrayInputStream(ENVELOPE.formatted(headers, body).getBytes(StandardCharsets.UTF_8)),
                answer, caller);
        return answer.toString(StandardCharsets.UTF_8);
    }

    /** A session of the caller that ran one query. */
    private String aSessionOf(XmlaRequest caller) {
        Matcher opened = SESSION_ID.matcher(send(caller, BEGIN, QUERY));
        assertThat(opened.find()).as("a session was opened").isTrue();
        return opened.group(1);
    }

    private <T> List<T> rows(XmlaRequest caller, String requestType, String restrictions, EClass rowClass,
            Class<T> type) {
        String answer = send(caller, "", DISCOVER.formatted(requestType, restrictions));
        try {
            List<EObject> rows = XmlaMessageCodec.readDiscoverResponse(
                    new ByteArrayInputStream(answer.getBytes(StandardCharsets.UTF_8)), rowClass);
            return rows.stream().map(type::cast).toList();
        } catch (XMLStreamException failed) {
            throw new AssertionError("the answer is no rowset: " + answer, failed);
        }
    }

    private List<String> requestsOf(XmlaRequest caller, String restrictions) {
        return rows(caller, "DAANSESCHEMA_SESSION_REQUESTS", restrictions,
                RowsetServerPackage.Literals.DAANSESCHEMA_SESSION_REQUESTS_ROW, DaanseschemaSessionRequestsRow.class)
                .stream().map(DaanseschemaSessionRequestsRow::getSessionId).toList();
    }

    private static String session(String id) {
        return "<SESSION_ID>" + id + "</SESSION_ID>";
    }

    @Test
    void anAdministratorReadsTheRequestsOfAnotherCallersSession() {
        shop.connector().administeredBy(AUDITOR);
        String anns = aSessionOf(ANN);

        assertThat(requestsOf(SCORER, session(anns))).as("the requests of the session named").containsExactly(anns);
    }

    @Test
    void anAdministratorReadsTheRequestsOfEverySession() {
        shop.connector().administeredBy(AUDITOR);
        String anns = aSessionOf(ANN);
        String bobs = aSessionOf(BOB);

        assertThat(requestsOf(SCORER, "")).as("the requests of every session").containsExactlyInAnyOrder(anns, bobs);
    }

    @Test
    void anyoneElseReadsOnlyTheRequestsOfItsOwnSessions() {
        shop.connector().administeredBy(AUDITOR);
        String anns = aSessionOf(ANN);
        String bobs = aSessionOf(BOB);

        assertThat(requestsOf(BOB, session(anns))).as("another caller's session").isEmpty();
        assertThat(requestsOf(BOB, "")).as("its own sessions only").containsExactly(bobs);
    }

    @Test
    void withoutAdministratorsNobodyReadsAnotherCallersSession() {
        String anns = aSessionOf(ANN);

        assertThat(requestsOf(SCORER, session(anns))).as("another caller's session").isEmpty();
    }

    @Test
    void anAdministratorSeesEverySessionAndItsCommand() {
        shop.connector().administeredBy(AUDITOR);
        String anns = aSessionOf(ANN);
        String bobs = aSessionOf(BOB);

        assertThat(rows(SCORER, "DISCOVER_SESSIONS", "", RowsetServerPackage.Literals.DISCOVER_SESSIONS_ROW,
                DiscoverSessionsRow.class)).as("every session").extracting(DiscoverSessionsRow::getSessionId)
                .containsExactlyInAnyOrder(anns, bobs);
        assertThat(rows(BOB, "DISCOVER_SESSIONS", "", RowsetServerPackage.Literals.DISCOVER_SESSIONS_ROW,
                DiscoverSessionsRow.class)).as("its own session").extracting(DiscoverSessionsRow::getSessionId)
                .containsExactly(bobs);
        assertThat(rows(SCORER, "DISCOVER_COMMANDS", "", RowsetServerPackage.Literals.DISCOVER_COMMANDS_ROW,
                EObject.class)).as("the command of every session").hasSize(2);
        assertThat(rows(BOB, "DISCOVER_COMMANDS", "", RowsetServerPackage.Literals.DISCOVER_COMMANDS_ROW,
                EObject.class)).as("the command of its own session").hasSize(1);
    }
}
