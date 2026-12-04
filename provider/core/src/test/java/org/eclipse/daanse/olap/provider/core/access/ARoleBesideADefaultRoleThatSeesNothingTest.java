/*
 * Copyright (c) 2026 Contributors to the Eclipse Foundation.
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 * SPDX-License-Identifier: EPL-2.0
 *
 * Contributors:
 *   Stefan Bischof (bipolis.org) - initial
 */
package org.eclipse.daanse.olap.provider.core.access;

import static org.assertj.core.api.Assertions.assertThat;

import org.eclipse.daanse.olap.api.DataType;
import org.eclipse.daanse.olap.api.catalog.CatalogReader;
import org.eclipse.daanse.olap.api.element.Cube;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.element.OlapElement;
import org.eclipse.daanse.olap.common.Util;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.model.Access;
import org.eclipse.daanse.olap.metadata.model.CatalogDef;
import org.eclipse.daanse.olap.provider.core.testkit.ProviderProbe;
import org.junit.jupiter.api.Test;

/**
 * The default role is what a connection naming no role sees, not what the engine reads with: a role of its
 * own sees what it was granted even where the default role sees nothing.
 *
 * <pre>
 * Geo              Amount
 * All Geo            30
 * └─ DE              30
 *    ├─ Berlin       10
 *    └─ Jena         20
 * </pre>
 */
class ARoleBesideADefaultRoleThatSeesNothingTest {

    /** Nobody, the default, sees no cube; Everybody sees every cube. */
    static final CatalogDef SHOP = Olap.catalog("Shop")
            .cube("Sales", c -> c
                    .dimension("Geo", d -> d.hierarchy(h -> h.allMember("All Geo").level("Country").level("City")))
                    .measure("Amount"))
            .role("Nobody", r -> r.cube("Sales", Access.Cube.NONE))
            .role("Everybody", r -> r.cube("Sales", Access.Cube.ALL))
            .defaultRole("Nobody")
            .build();

    static ProviderProbe probe() {
        return ProviderProbe.of(SHOP).filledWith(store -> store
                .fact("Sales").at("Geo", "DE", "Berlin").value("Amount", 10).add()
                .fact("Sales").at("Geo", "DE", "Jena").value("Amount", 20).add());
    }

    @Test
    void aMeasureIsFoundByName() {
        try (ProviderProbe probe = probe()) {
            Cube sales = probe.reader("Everybody").getCubes().getFirst();

            assertThat(amountIn(sales, probe.reader("Everybody"))).isNotNull();
        }
    }

    /** A cube's reader for no role is the engine's own: it resolves names without access control. */
    @Test
    void aMeasureIsFoundByNameWithoutARole() {
        try (ProviderProbe probe = probe()) {
            Cube sales = probe.reader("Everybody").getCubes().getFirst();

            assertThat(amountIn(sales, sales.getCatalogReader(null))).isNotNull();
        }
    }

    private static OlapElement amountIn(Cube cube, CatalogReader reader) {
        return reader.lookupCompound(cube, Util.parseIdentifier("[Measures].[Amount]"), false, DataType.MEMBER);
    }

    @Test
    void theCatalogsOwnReaderSeesEveryCube() {
        try (ProviderProbe probe = probe()) {
            assertThat(probe.connection("Everybody").getCatalog().getCatalogReaderWithDefaultRole().getCubes())
                    .extracting(Cube::getName).containsExactly("Sales");
        }
    }

    /** A member finds its ancestors through the catalog's own reader. */
    @Test
    @SuppressWarnings("deprecation")
    void theAncestorsOfAMemberAreThere() {
        try (ProviderProbe probe = probe()) {
            Member berlin = probe.reader("Everybody").getMemberByUniqueName(
                    Util.parseIdentifier("[Geo].[DE].[Berlin]"), true);

            assertThat(berlin.getAncestorMembers()).extracting(Member::getName).containsExactly("DE", "All Geo");
        }
    }

    @Test
    void aConnectionWithoutARoleStillSeesNothing() {
        try (ProviderProbe probe = probe()) {
            assertThat(probe.connection().getCatalogReader().getCubes()).isEmpty();
            assertThat(probe.reader().getCubes()).isEmpty();
        }
    }
}
