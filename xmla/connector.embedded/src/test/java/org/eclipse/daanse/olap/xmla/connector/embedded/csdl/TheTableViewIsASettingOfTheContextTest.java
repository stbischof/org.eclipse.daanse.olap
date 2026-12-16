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
 */
package org.eclipse.daanse.olap.xmla.connector.embedded.csdl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.model.CatalogDef;
import org.eclipse.daanse.olap.provider.memory.MemoryStore;
import org.eclipse.daanse.olap.testkit.world.World;
import org.eclipse.daanse.olap.xmla.connector.embedded.testkit.XmlaWorld;
import org.eclipse.daanse.xmla.api.XmlaRequest;
import org.eclipse.daanse.xmla.server.adapter.emf.EmfXmlaAdapter;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * How a cube is shown as tables is a setting of the server's context, {@code tableView}, not a property a client
 * sends: the CSDL of a context set to {@code Classes} has a table per member class. The piers of Usedom, by resort.
 */
class TheTableViewIsASettingOfTheContextTest {

    private static final String ENVELOPE = """
            <soap:Envelope xmlns:soap="http://schemas.xmlsoap.org/soap/envelope/">\
            <soap:Body>%s</soap:Body></soap:Envelope>""";

    private static final String CSDL = """
            <Discover xmlns="urn:schemas-microsoft-com:xml-analysis">\
            <RequestType>DISCOVER_CSDL_METADATA</RequestType>\
            <Restrictions><RestrictionList><CATALOG_NAME>Usedom</CATALOG_NAME>\
            <PERSPECTIVE_NAME>Piers</PERSPECTIVE_NAME><VERSION>2.0</VERSION></RestrictionList></Restrictions>\
            <Properties><PropertyList><Catalog>Usedom</Catalog></PropertyList></Properties></Discover>""";

    private static final CatalogDef USEDOM = Olap.catalog("Usedom").cube("Piers", c -> c
            .dimension("Pier", d -> d.hierarchy(h -> h.level("Resort").level("Pier")))
            .measure("Visitors")).build();

    private static World byDimensions;
    private static World byClasses;

    private static void fill(MemoryStore store) {
        store.fact("Piers").at("Pier", "Heringsdorf", "Seebrücke Heringsdorf").value("Visitors", 900).add()
                .fact("Piers").at("Pier", "Ahlbeck", "Seebrücke Ahlbeck").value("Visitors", 700).add();
    }

    @BeforeAll
    static void start() {
        byDimensions = World.of(USEDOM, TheTableViewIsASettingOfTheContextTest::fill);
        byClasses = World.of(USEDOM, TheTableViewIsASettingOfTheContextTest::fill).config("tableView", "Classes");
    }

    @AfterAll
    static void stop() {
        byDimensions.close();
        byClasses.close();
    }

    private static String csdl(World world) {
        XmlaWorld xmla = XmlaWorld.of(world);
        EmfXmlaAdapter adapter = new EmfXmlaAdapter(xmla.connector(), xmla.connector(), null);
        ByteArrayOutputStream answer = new ByteArrayOutputStream();
        adapter.handle(new ByteArrayInputStream(ENVELOPE.formatted(CSDL).getBytes(StandardCharsets.UTF_8)), answer,
                XmlaRequest.anonymous());
        // the document is the text of a row
        return answer.toString(StandardCharsets.UTF_8).replace("&lt;", "<").replace("&gt;", ">")
                .replace("&quot;", "\"").replace("&amp;", "&");
    }

    private static String set(String table) {
        return "EntitySet EntityType=\"Usedom." + table + "\"";
    }

    @Test
    void withoutTheSettingTheCubeIsShownByItsDimensions() {
        assertThat(csdl(byDimensions)).contains(set("Pier")).doesNotContain(set("Resort"));
    }

    @Test
    void aContextSetToClassesShowsATablePerMemberClass() {
        assertThat(csdl(byClasses)).contains(set("Resort")).contains(set("Pier"));
    }

    @Test
    void aContextSetToAViewOfAnotherNameDoesNotStart() {
        try (World cubes = World.of(USEDOM, TheTableViewIsASettingOfTheContextTest::fill).config("tableView",
                "Cubes")) {
            assertThatThrownBy(cubes::reader).isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("tableView").hasMessageContaining("Cubes")
                    .hasMessageContaining("Dimensions").hasMessageContaining("Classes");
        }
    }
}
