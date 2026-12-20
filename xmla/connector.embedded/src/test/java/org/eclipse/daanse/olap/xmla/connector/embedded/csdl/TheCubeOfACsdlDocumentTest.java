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
package org.eclipse.daanse.olap.xmla.connector.embedded.csdl;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.provider.memory.MemoryStore;
import org.eclipse.daanse.olap.testkit.world.World;
import org.eclipse.daanse.olap.xmla.connector.embedded.testkit.XmlaWorld;
import org.eclipse.daanse.xmla.api.XmlaRequest;
import org.eclipse.daanse.xmla.server.adapter.emf.EmfXmlaAdapter;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * Which cube a DISCOVER_CSDL_METADATA describes.
 *
 * <p>PERSPECTIVE_NAME names it, else the {@code Cube} property does. DAX Studio sends neither for a cube that is no
 * perspective, and Analysis Services then answers with the database's only cube, or, in a database of several cubes,
 * refuses with 0xC1140231.
 *
 * <pre>
 *  Hiddensee  Ferries                 one cube
 *  Ruegen     Ferries, Harbours       two cubes
 * </pre>
 */
class TheCubeOfACsdlDocumentTest {

    private static final String ENVELOPE = """
            <soap:Envelope xmlns:soap="http://schemas.xmlsoap.org/soap/envelope/">\
            <soap:Body><Discover xmlns="urn:schemas-microsoft-com:xml-analysis">\
            <RequestType>DISCOVER_CSDL_METADATA</RequestType>\
            <Restrictions><RestrictionList><CATALOG_NAME>%1$s</CATALOG_NAME>%2$s<VERSION>2.0</VERSION>\
            </RestrictionList></Restrictions>\
            <Properties><PropertyList><Catalog>%1$s</Catalog>%3$s</PropertyList></Properties>\
            </Discover></soap:Body></soap:Envelope>""";

    private static World hiddensee;
    private static World ruegen;

    private static void fill(MemoryStore store) {
        store.fact("Ferries").at("Port", "Vitte").value("Passengers", 120).add();
    }

    @BeforeAll
    static void start() {
        hiddensee = World.of(Olap.catalog("Hiddensee").cube("Ferries", c -> c
                .dimension("Port", d -> d.hierarchy(h -> h.level("Port"))).measure("Passengers")).build(),
                TheCubeOfACsdlDocumentTest::fill);
        ruegen = World.of(Olap.catalog("Ruegen")
                .cube("Ferries", c -> c.dimension("Port", d -> d.hierarchy(h -> h.level("Port")))
                        .measure("Passengers"))
                .cube("Harbours", c -> c.dimension("Quay", d -> d.hierarchy(h -> h.level("Quay")))
                        .measure("Berths"))
                .build(), store -> {
                    fill(store);
                    store.fact("Harbours").at("Quay", "Sassnitz").value("Berths", 9).add();
                });
    }

    @AfterAll
    static void stop() {
        hiddensee.close();
        ruegen.close();
    }

    private static String answer(World world, String catalog, String perspective, String cube) {
        XmlaWorld xmla = XmlaWorld.of(world);
        EmfXmlaAdapter adapter = new EmfXmlaAdapter(xmla.connector(), xmla.connector(), null);
        String restriction = perspective == null ? "" : "<PERSPECTIVE_NAME>" + perspective + "</PERSPECTIVE_NAME>";
        String property = cube == null ? "" : "<Cube>" + cube + "</Cube>";
        ByteArrayOutputStream answer = new ByteArrayOutputStream();
        adapter.handle(new ByteArrayInputStream(
                ENVELOPE.formatted(catalog, restriction, property).getBytes(StandardCharsets.UTF_8)), answer,
                XmlaRequest.anonymous());
        // the document is the text of a row
        return answer.toString(StandardCharsets.UTF_8).replace("&lt;", "<").replace("&gt;", ">")
                .replace("&quot;", "\"").replace("&amp;", "&");
    }

    private static String set(String catalog, String table) {
        return "EntitySet EntityType=\"" + catalog + "." + table + "\"";
    }

    @Test
    void aCatalogOfOneCubeAskedWithoutANameGivesThatCube() {
        assertThat(answer(hiddensee, "Hiddensee", null, null)).as("the only cube").contains(set("Hiddensee", "Port"))
                .doesNotContain("Fault");
    }

    @Test
    void aCatalogOfSeveralCubesAskedWithoutANameIsRefusedAsAnalysisServicesRefusesIt() {
        assertThat(answer(ruegen, "Ruegen", null, null)).as("the refusal of Analysis Services")
                .contains("XMLAnalysisError.0xc1140231")
                .contains("The database contains more than one cube. You must specify a specific cube or "
                        + "perspective name.")
                .doesNotContain(set("Ruegen", "Port"));
    }

    @Test
    void theCubePropertyNamesTheCubeWhereNoPerspectiveIsGiven() {
        assertThat(answer(ruegen, "Ruegen", null, "Harbours")).as("the cube of the property")
                .contains(set("Ruegen", "Quay")).doesNotContain(set("Ruegen", "Port"));
    }

    @Test
    void thePerspectiveNameComesBeforeTheCubeProperty() {
        assertThat(answer(ruegen, "Ruegen", "Ferries", "Harbours")).as("the cube of PERSPECTIVE_NAME")
                .contains(set("Ruegen", "Port")).doesNotContain(set("Ruegen", "Quay"));
    }
}
