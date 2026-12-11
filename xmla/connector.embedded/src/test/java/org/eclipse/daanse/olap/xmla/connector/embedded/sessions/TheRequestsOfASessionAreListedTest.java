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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.stream.XMLStreamException;

import org.eclipse.daanse.olap.xmla.connector.embedded.slicer.ShopWorld;
import org.eclipse.daanse.xmla.api.XmlaRequest;
import org.eclipse.daanse.xmla.model.io.XmlaMessageCodec;
import org.eclipse.daanse.xmla.model.rowset.server.DaanseschemaSessionRequestsRow;
import org.eclipse.daanse.xmla.model.rowset.server.RowsetServerPackage;
import org.eclipse.daanse.xmla.server.adapter.emf.EmfXmlaAdapter;
import org.eclipse.emf.ecore.EObject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.w3c.dom.Element;
import org.w3c.dom.Node;

/**
 * {@code DAANSESCHEMA_SESSION_REQUESTS} lists the requests a caller's session sent and how each was answered, asked
 * over XMLA as a client asks: through the transport, which keeps each request in its session once it is answered.
 */
class TheRequestsOfASessionAreListedTest {

    private static final Pattern SESSION_ID = Pattern.compile("SessionId=\"([^\"]*)\"");

    private static final String ENVELOPE = """
            <soap:Envelope xmlns:soap="http://schemas.xmlsoap.org/soap/envelope/">\
            <soap:Header>%s</soap:Header>\
            <soap:Body>%s</soap:Body></soap:Envelope>""";

    private static final String BEGIN = "<BeginSession xmlns=\"urn:schemas-microsoft-com:xml-analysis\"/>";

    private static final String STATEMENT = "SELECT FROM [Shop]";

    private static final String CUBES = """
            <Discover xmlns="urn:schemas-microsoft-com:xml-analysis">\
            <RequestType>MDSCHEMA_CUBES</RequestType>\
            <Restrictions><RestrictionList><CATALOG_NAME>Shop</CATALOG_NAME><CUBE_NAME>Shop</CUBE_NAME>\
            </RestrictionList></Restrictions>\
            <Properties><PropertyList><Catalog>Shop</Catalog><Format>Tabular</Format>\
            <DbpropMsmdRequestID>call-1</DbpropMsmdRequestID></PropertyList></Properties>\
            </Discover>""";

    private static final String QUERY = """
            <Execute xmlns="urn:schemas-microsoft-com:xml-analysis">\
            <Command><Statement>%s</Statement></Command>\
            <Properties><PropertyList><Catalog>Shop</Catalog><Format>Multidimensional</Format>\
            <Content>SchemaData</Content><DbpropMsmdRequestID>call-2</DbpropMsmdRequestID></PropertyList>\
            </Properties></Execute>""".formatted(STATEMENT);

    private static final String REFUSED = """
            <Execute xmlns="urn:schemas-microsoft-com:xml-analysis">\
            <Command><Statement>%s</Statement></Command>\
            <Properties><PropertyList><Catalog>Shop</Catalog><Content>Everything</Content>\
            <DbpropMsmdRequestID>call-3</DbpropMsmdRequestID></PropertyList></Properties></Execute>"""
            .formatted(STATEMENT);

    private static final String REQUESTS = """
            <Discover xmlns="urn:schemas-microsoft-com:xml-analysis">\
            <RequestType>DAANSESCHEMA_SESSION_REQUESTS</RequestType>\
            <Restrictions><RestrictionList>%s</RestrictionList></Restrictions>\
            <Properties><PropertyList/></Properties></Discover>""";

    /** The number Analysis Services refuses an unknown value of a property with. */
    private static final long INVALID_PROPERTY_VALUE = 0xC10C0023L;

    private final ShopWorld shop = ShopWorld.open();

    @AfterEach
    void close() {
        shop.close();
    }

    private String send(String headers, String body) {
        EmfXmlaAdapter adapter = new EmfXmlaAdapter(shop.connector(), shop.connector(), null);
        ByteArrayOutputStream answer = new ByteArrayOutputStream();
        adapter.handle(new ByteArrayInputStream(ENVELOPE.formatted(headers, body).getBytes(StandardCharsets.UTF_8)),
                answer, XmlaRequest.anonymous());
        return answer.toString(StandardCharsets.UTF_8);
    }

    private static String in(String sessionId) {
        return "<Session xmlns=\"urn:schemas-microsoft-com:xml-analysis\" SessionId=\"" + sessionId + "\"/>";
    }

    /** A session that asked for the cubes, ran a query, and was refused one. */
    private String aSessionThatAskedThreeTimes() {
        Matcher opened = SESSION_ID.matcher(send(BEGIN, CUBES));
        assertThat(opened.find()).as("a session was opened").isTrue();
        String session = opened.group(1);
        send(in(session), QUERY);
        send(in(session), REFUSED);
        return session;
    }

    private List<DaanseschemaSessionRequestsRow> requests(String session, String restrictions) {
        String answer = send(in(session), REQUESTS.formatted(restrictions));
        try {
            List<EObject> rows = XmlaMessageCodec.readDiscoverResponse(
                    new ByteArrayInputStream(answer.getBytes(StandardCharsets.UTF_8)),
                    RowsetServerPackage.Literals.DAANSESCHEMA_SESSION_REQUESTS_ROW);
            return rows.stream().map(DaanseschemaSessionRequestsRow.class::cast).toList();
        } catch (XMLStreamException failed) {
            throw new AssertionError("the answer is no rowset", failed);
        }
    }

    /** The names and values of a RestrictionList or PropertyList as the rowset writes it. */
    private static Map<String, String> entries(String xml) {
        Map<String, String> entries = new LinkedHashMap<>();
        try {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setNamespaceAware(true);
            Element list = factory.newDocumentBuilder()
                    .parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8))).getDocumentElement();
            for (Node child = list.getFirstChild(); child != null; child = child.getNextSibling()) {
                if (child instanceof Element entry) {
                    entries.put(entry.getLocalName(), entry.getTextContent());
                }
            }
        } catch (Exception unreadable) {
            throw new AssertionError("not a list of entries: " + xml, unreadable);
        }
        return entries;
    }

    @Test
    void theRequestsOfTheSessionAreListedInTheOrderTheyCame() {
        String session = aSessionThatAskedThreeTimes();

        List<DaanseschemaSessionRequestsRow> rows = requests(session, "");

        assertThat(rows).as("the three requests before the asking one")
                .extracting(DaanseschemaSessionRequestsRow::getRequestOrdinal).containsExactly(1L, 2L, 3L);
        assertThat(rows).extracting(DaanseschemaSessionRequestsRow::getSessionId).containsOnly(session);
        assertThat(rows).extracting(DaanseschemaSessionRequestsRow::getMethod)
                .containsExactly("Discover", "Execute", "Execute");
        assertThat(rows).extracting(DaanseschemaSessionRequestsRow::getRequestType)
                .containsExactly("MDSCHEMA_CUBES", "Statement", "Statement");
        assertThat(rows).extracting(DaanseschemaSessionRequestsRow::getRequestId)
                .containsExactly("call-1", "call-2", "call-3");
        assertThat(rows).extracting(DaanseschemaSessionRequestsRow::getCatalogName).containsOnly("Shop");
    }

    @Test
    void aDiscoverIsListedWithItsRestrictionsAndProperties() {
        DaanseschemaSessionRequestsRow cubes = requests(aSessionThatAskedThreeTimes(), "").getFirst();

        assertThat(entries(cubes.getRestrictions())).as("the restrictions as sent")
                .containsExactly(Map.entry("CATALOG_NAME", "Shop"), Map.entry("CUBE_NAME", "Shop"));
        assertThat(entries(cubes.getProperties())).as("the properties that shape the answer")
                .containsExactly(Map.entry("Format", "Tabular"));
        assertThat(cubes.getSucceeded()).as("it was answered").isTrue();
        assertThat(cubes.getErrorCode()).as("with no error").isNull();
        assertThat(cubes.getStartTime()).as("it began").isNotNull();
        assertThat(cubes.getEndTime()).as("no earlier than it began").isAfterOrEqualTo(cubes.getStartTime());
        assertThat(cubes.getElapsedTimeMs()).as("how long it took").isNotNull();
    }

    @Test
    void aStatementIsListedWithItsText() {
        DaanseschemaSessionRequestsRow query = requests(aSessionThatAskedThreeTimes(), "").get(1);

        assertThat(query.getCommandText()).as("the statement as written").isEqualTo(STATEMENT);
        assertThat(query.getRestrictions()).as("an Execute has no restrictions").isNull();
        assertThat(entries(query.getProperties())).as("the properties that shape the answer")
                .containsEntry("Format", "Multidimensional").containsEntry("Content", "SchemaData");
        assertThat(query.getSucceeded()).as("it was answered").isTrue();
    }

    @Test
    void aRefusalIsListedWithItsNumberAndWords() {
        DaanseschemaSessionRequestsRow refused = requests(aSessionThatAskedThreeTimes(), "").get(2);

        assertThat(refused.getSucceeded()).as("it was refused").isFalse();
        assertThat(refused.getErrorCode()).as("the number it was refused with").isEqualTo(INVALID_PROPERTY_VALUE);
        assertThat(refused.getErrorDescription()).as("the words it was refused with").isNotBlank();
    }

    @Test
    void theRequestsOfOneCallAreFoundByItsRequestId() {
        List<DaanseschemaSessionRequestsRow> rows = requests(aSessionThatAskedThreeTimes(),
                "<REQUEST_ID>call-2</REQUEST_ID>");

        assertThat(rows).as("the one request sent as call-2")
                .extracting(DaanseschemaSessionRequestsRow::getRequestOrdinal).containsExactly(2L);
    }

    @Test
    void anotherSessionsRequestsAreNotListed() {
        String theirs = aSessionThatAskedThreeTimes();
        Matcher opened = SESSION_ID.matcher(send(BEGIN, CUBES));
        assertThat(opened.find()).as("a second session was opened").isTrue();
        String mine = opened.group(1);

        assertThat(requests(mine, "<SESSION_ID>" + theirs + "</SESSION_ID>"))
                .as("the other session, asked for by its id").isEmpty();
        assertThat(requests(mine, "")).as("only the asking session's own")
                .extracting(DaanseschemaSessionRequestsRow::getSessionId).containsOnly(mine);
    }

    @Test
    void theRowsetIsAnnouncedWithItsRestrictions() {
        List<EObject> rows = shop.discover("DISCOVER_SCHEMA_ROWSETS",
                Map.of("SchemaName", "DAANSESCHEMA_SESSION_REQUESTS"), XmlaRequest.anonymous());

        assertThat(rows).as("one row announces the rowset").hasSize(1);
        EObject row = rows.getFirst();
        @SuppressWarnings("unchecked")
        List<EObject> restrictions = (List<EObject>) row.eGet(row.eClass().getEStructuralFeature("restrictions"));
        assertThat(restrictions).as("what may restrict it, in mask order")
                .extracting(each -> each.eGet(each.eClass().getEStructuralFeature("name")))
                .containsExactly("SESSION_ID", "REQUEST_ID");
        assertThat(((Number) row.eGet(row.eClass().getEStructuralFeature("restrictionsMask"))).longValue())
                .as("the mask over both").isEqualTo(3L);
    }
}
