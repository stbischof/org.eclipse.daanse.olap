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
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.eclipse.daanse.olap.xmla.connector.embedded.testkit.RowsetAssert.assertThatRows;

import java.util.Locale;
import java.util.Map;
import java.util.Optional;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.testkit.world.World;
import org.eclipse.daanse.olap.xmla.connector.discover.csdl.CsdlEmitException;
import org.eclipse.daanse.olap.xmla.connector.discover.csdl.CsdlEmitterImpl;
import org.eclipse.daanse.olap.xmla.connector.discover.csdl.CsdlRequest;
import org.eclipse.daanse.olap.xmla.connector.discover.csdl.CsdlVersion;
import org.eclipse.daanse.olap.xmla.connector.discover.csdl.LocalePolicy;
import org.eclipse.daanse.olap.xmla.connector.embedded.testkit.Rowset;
import org.eclipse.daanse.olap.xmla.connector.embedded.testkit.XmlaWorld;
import org.eclipse.daanse.xmla.model.csdl.v2.bi.BiPackage;
import org.eclipse.daanse.xmla.model.csdl.v2.edm.TSchema;
import org.eclipse.emf.ecore.EStructuralFeature;
import org.eclipse.emf.ecore.util.FeatureMap;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * The shape of the document a reporting client reads instead of the metadata rowsets.
 *
 * <pre>
 * Shop
 * ├── Sales  [Measures] Amount · [Grid].[Grid] Country > City
 * └── Bare   [Measures] Amount  (nothing but measures)
 * </pre>
 */
class CsdlSchemaTest {

    private static World shop;
    private static XmlaWorld xmla;

    @BeforeAll
    static void start() {
        shop = World.of(Olap.catalog("Shop")
                .cube("Sales", c -> c
                        .dimension("Grid", d -> d.hierarchy(h -> h.level("Country").level("City")))
                        .measure("Amount"))
                .cube("Bare", c -> c.measure("Amount"))
                .build(), store -> store
                        .fact("Sales").at("Grid", "DE", "Jena").value("Amount", 10).add()
                        .fact("Bare").value("Amount", 5).add());
        xmla = XmlaWorld.of(shop);
    }

    @AfterAll
    static void stop() {
        shop.close();
    }

    private static TSchema emitted(String cube, CsdlVersion version, Locale locale) {
        return new CsdlEmitterImpl().emit(shop.reader(),
                new CsdlRequest(version, Optional.of(cube), new LocalePolicy.FromConnection(locale)));
    }

    /** The attribute {@code bi:Version}, found by its name and namespace: the emitter makes it up once, its own. */
    private static Object versionOf(TSchema schema) {
        for (FeatureMap.Entry entry : schema.getAnyAttribute()) {
            EStructuralFeature feature = entry.getEStructuralFeature();
            if ("Version".equals(feature.getName())
                    && BiPackage.eNS_URI.equals(feature.getEContainingClass().getEPackage().getNsURI())) {
                return entry.getValue();
            }
        }
        return null;
    }

    @Test
    void theNamespaceAndTheContainerAreNamedAfterTheCatalog() {
        TSchema schema = emitted("Sales", CsdlVersion.V2_0, Locale.US);

        assertThat(schema.getNamespace()).isEqualTo("Shop");
        assertThat(schema.getEntityContainer()).singleElement().extracting(container -> container.getName())
                .isEqualTo("Shop");
    }

    /**
     * The container is captioned with the catalog, not with the cube the document was asked for: Analysis Services
     * answers a cube with the caption of its database.
     */
    @Test
    void theContainerIsCaptionedWithTheCatalogNotWithTheCube() {
        assertThat(emitted("Sales", CsdlVersion.V2_0, Locale.US).getEntityContainer().get(0).getBiEntityContainer()
                .getCaption()).isEqualTo("Shop");
    }

    @Test
    void aCubeWithNothingButMeasuresGivesADocumentWithoutAnyRelationship() {
        TSchema schema = emitted("Bare", CsdlVersion.V2_0, Locale.US);

        assertThat(schema.getAssociation()).isEmpty();
        assertThat(schema.getEntityContainer().get(0).getAssociationSet()).isEmpty();
    }

    @Test
    void aCubeTheCatalogDoesNotHaveIsRefusedWithAMessage() {
        assertThatThrownBy(() -> emitted("Warehouse", CsdlVersion.V2_0, Locale.US))
                .isInstanceOf(CsdlEmitException.class).hasMessageContaining("Cube");
    }

    @Test
    void aRequestThatNamesNoCubeIsRefusedWithAMessage() {
        CsdlRequest nothingNamed = new CsdlRequest(CsdlVersion.V2_0, Optional.empty(),
                new LocalePolicy.ServerDefault(Locale.US));

        assertThatThrownBy(() -> new CsdlEmitterImpl().emit(shop.reader(), nothingNamed))
                .isInstanceOf(CsdlEmitException.class).hasMessageContaining("perspective");
    }

    @Test
    void theVersionAttributeIsTheNumberTheClientAskedFor() {
        assertThat(String.valueOf(versionOf(emitted("Sales", CsdlVersion.V2_0, Locale.US)))).isEqualTo("2.0");
        assertThat(String.valueOf(versionOf(emitted("Sales", CsdlVersion.V1_1, Locale.US)))).isEqualTo("1.1");
    }

    @Test
    void theCultureIsTheLanguageTagOfTheConnection() {
        assertThat(emitted("Sales", CsdlVersion.V2_0, Locale.US).getEntityContainer().get(0).getBiEntityContainer()
                .getCulture()).isEqualTo("en-US");
        assertThat(emitted("Sales", CsdlVersion.V2_0, Locale.GERMANY).getEntityContainer().get(0)
                .getBiEntityContainer().getCulture()).isEqualTo("de-DE");
    }

    @Test
    void theRowsetAnswersOneRowHoldingTheWholeDocument() {
        Rowset answer = xmla.discover("DISCOVER_CSDL_METADATA",
                Map.of("CATALOG_NAME", "Shop", "PERSPECTIVE_NAME", "Sales"));

        assertThatRows(answer).hasSize(1);
        assertThat(String.valueOf(answer.row(0).get("METADATA"))).contains("Namespace=\"Shop\"");
    }

    @Test
    void theVersionsThisServerEmitsAreServedAndAnythingElseIsRefused() {
        for (String version : new String[] { "1.1", "2.0", "2.5" }) {
            assertThatRows(xmla.discover("DISCOVER_CSDL_METADATA",
                    Map.of("CATALOG_NAME", "Shop", "PERSPECTIVE_NAME", "Sales", "VERSION", version))).hasSize(1);
        }
        assertThatThrownBy(() -> xmla.discover("DISCOVER_CSDL_METADATA",
                Map.of("CATALOG_NAME", "Shop", "PERSPECTIVE_NAME", "Sales", "VERSION", "9.9")))
                        .hasMessageContaining("9.9");
        assertThatThrownBy(() -> xmla.discover("DISCOVER_CSDL_METADATA",
                Map.of("CATALOG_NAME", "Shop", "PERSPECTIVE_NAME", "Sales", "VERSION", "abc")))
                        .hasMessageContaining("abc");
    }

    @Test
    void aCatalogTheServerDoesNotHaveAnswersNothing() {
        assertThatRows(xmla.discover("DISCOVER_CSDL_METADATA",
                Map.of("CATALOG_NAME", "Warehouse", "PERSPECTIVE_NAME", "Sales"))).isEmpty();
    }
}
