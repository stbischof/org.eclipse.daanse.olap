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
package org.eclipse.daanse.olap.testkit.world;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.model.Access;
import org.eclipse.daanse.olap.metadata.model.CatalogDef;

/**
 * The world the tests of the helpers share, as its {@link World#tree()} shows it.
 *
 * <pre>
 * Shop
 * └── Sales
 *     ├── [Store].[Store]
 *     │   └── All Store  Amount=70
 *     │       ├── DE  Amount=30
 *     │       │   ├── Berlin  Amount=10
 *     │       │   └── Jena  Amount=20
 *     │       └── FR  Amount=40
 *     │           └── Paris  Amount=40
 *     └── [Measures]
 *         ├── Amount
 *         └── Double = ([Measures].[Amount] * 2)
 * </pre>
 *
 * The role {@code Germany} sees DE only, the cube has the drill-through actions {@code Facts} (default) and
 * {@code Cities}.
 */
final class Shop {

    static final CatalogDef CATALOG = Olap.catalog("Shop")
            .cube("Sales", c -> c
                    .dimension("Store", d -> d.hierarchy(h -> h.level("Country").level("City")))
                    .measure("Amount")
                    .calculatedMember("Double", "[Measures].[Amount] * 2")
                    .drillThrough("Facts", true, "[Store].[Store].[City]", "[Measures].[Amount]")
                    .drillThrough("Cities", false, "[Store].[Store].[City]"))
            .role("Germany", r -> r.cube("Sales", Access.Cube.ALL, c -> c
                    .hierarchy("[Store]", Access.Hierarchy.CUSTOM, h -> h
                            .rollup(Access.Rollup.PARTIAL)
                            .member("[Store].[DE]", Access.Member.ALL))))
            .build();

    /** The catalog without its role, for a world without data: a role may only name members that exist. */
    static final CatalogDef WITHOUT_ROLES = Olap.catalog("Shop")
            .cube("Sales", c -> c
                    .dimension("Store", d -> d.hierarchy(h -> h.level("Country").level("City")))
                    .measure("Amount"))
            .build();

    private Shop() {
    }

    static World world() {
        return World.of(CATALOG, store -> store
                .fact("Sales").at("Store", "DE", "Berlin").value("Amount", 10).add()
                .fact("Sales").at("Store", "DE", "Jena").value("Amount", 20).add()
                .fact("Sales").at("Store", "FR", "Paris").value("Amount", 40).add());
    }
}
