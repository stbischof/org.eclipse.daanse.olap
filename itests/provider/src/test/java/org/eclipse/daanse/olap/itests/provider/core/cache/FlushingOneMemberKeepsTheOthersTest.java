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
package org.eclipse.daanse.olap.itests.provider.core.cache;

import static org.eclipse.daanse.olap.testkit.world.LoadAssert.assertThatLoading;

import org.eclipse.daanse.olap.api.cache.CacheControl;
import org.eclipse.daanse.olap.api.element.Cube;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.model.CatalogDef;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;

/**
 * A client that flushes the cells of one member keeps the cells of another.
 *
 * <pre>
 * Store            Amount
 * ├─ DE              30
 * └─ FR              40
 * </pre>
 */
class FlushingOneMemberKeepsTheOthersTest {

    static final String GERMANY = "SELECT {[Measures].[Amount]} ON 0 FROM [Sales] WHERE [Store].[Store].[DE]";
    static final String FRANCE = "SELECT {[Measures].[Amount]} ON 0 FROM [Sales] WHERE [Store].[Store].[FR]";

    static final CatalogDef SHOP = Olap.catalog("Shop")
            .cube("Sales", c -> c
                    .dimension("Store", d -> d.hierarchy(h -> h.level("Country")))
                    .measure("Amount"))
            .build();

    static World shop() {
        return World.of(SHOP, store -> store
                .fact("Sales").at("Store", "DE").value("Amount", 30).add()
                .fact("Sales").at("Store", "FR").value("Amount", 40).add());
    }

    @Test
    void whatWasFlushedIsReadAnewAndWhatWasNotIsKept() {
        try (World world = shop().tracing()) {
            world.run(GERMANY);
            world.run(FRANCE);

            CacheControl control = world.connection().getCacheControl(null);
            Cube sales = world.cube("Sales");
            Member germany = world.member("[Store].[Store].[DE]");
            control.flush(control.createCrossjoinRegion(control.createMemberRegion(germany, true),
                    control.createMeasuresRegion(sales)));

            assertThatLoading(world, FRANCE).fetchedNothing();
            assertThatLoading(world, GERMANY).tookFetches(1);
        }
    }
}
