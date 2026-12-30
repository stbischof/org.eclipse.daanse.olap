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
package org.eclipse.daanse.olap.itests.common.context;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.on;

import org.eclipse.daanse.olap.common.ConfigConstants;
import org.eclipse.daanse.olap.metadata.Compatibility;
import org.eclipse.daanse.olap.findings.FindingException;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.builder.CatalogBuilder;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;

/**
 * A context holds a catalog that names no compatibility to the one it has in force (catalogCompatibility): under
 * ssas-multidimensional a measure named with a dot is refused when the context starts, as Analysis Services refuses
 * it; a catalog that names Daanse's own keeps it, and so does every catalog of a context left at the default.
 */
class AContextHoldsItsCatalogsToACompatibilityTest {

    private static CatalogBuilder shop() {
        return Olap.catalog("Shop").cube("Sales", c -> c.dimension("Geo", d -> d.hierarchy(h -> h.level("City")))
                .measure("Percentile disc 0.25"));
    }

    private static World world(CatalogBuilder catalog) {
        return World.of(catalog.build(), store -> store.fact("Sales").at("Geo", "Jena")
                .value("Percentile disc 0.25", 3).add());
    }

    @Test
    void aCatalogThatNamesNoneIsHeldToTheContexts() {
        try (World world = world(shop()).config(ConfigConstants.CATALOG_COMPATIBILITY, "ssas-multidimensional")) {
            assertThatThrownBy(() -> world.run("SELECT FROM [Sales]")).isInstanceOf(FindingException.class)
                    .hasMessageContaining("measure Percentile disc 0.25")
                    .hasMessageContaining("cannot contain any of the following characters");
        }
    }

    @Test
    void aCatalogThatNamesItsOwnKeepsIt() {
        try (World world = world(shop().compatibility(Compatibility.DAANSE))
                .config(ConfigConstants.CATALOG_COMPATIBILITY, "ssas-multidimensional")) {
            assertThatMdx(world.run("SELECT {[Measures].[Percentile disc 0.25]} ON 0 FROM [Sales]"))
                    .cell(on("Measures", "Percentile disc 0.25")).hasNumber(3);
        }
    }

    @Test
    void theDefaultIsDaansesOwn() {
        try (World world = world(shop())) {
            assertThatMdx(world.run("SELECT {[Measures].[Percentile disc 0.25]} ON 0 FROM [Sales]"))
                    .cell(on("Measures", "Percentile disc 0.25")).hasNumber(3);
        }
    }
}
