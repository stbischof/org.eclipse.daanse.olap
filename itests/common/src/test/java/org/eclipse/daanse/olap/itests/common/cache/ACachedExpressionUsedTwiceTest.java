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
package org.eclipse.daanse.olap.itests.common.cache;

import static org.assertj.core.api.Assertions.assertThat;

import org.eclipse.daanse.olap.common.ConfigConstants;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.model.CatalogDef;
import org.eclipse.daanse.olap.testkit.world.World;
import org.eclipse.daanse.olap.testkit.result.QueryOutcome;
import org.junit.jupiter.api.Test;

/**
 * A cached expression used twice in the same context (in the filter and in the cells) is served from the
 * expression cache the second time; with the cache switched off the grid is the same.
 */
class ACachedExpressionUsedTwiceTest {

    static final CatalogDef SHOP = Olap.catalog("Shop")
            .cube("Sales", c -> c.dimension("Time", d -> d.hierarchy(h -> h.level("Year").level("Quarter").level("Month")))
                    .dimension("Store", d -> d.hierarchy(h -> h.level("City"))).measure("Amount"))
            .build();

    static World world(boolean expressionCache) {
        return World.of(SHOP, store -> store
                .fact("Sales").at("Time", "2024", "Q1", "Jan").at("Store", "Berlin").value("Amount", 1).add()
                .fact("Sales").at("Time", "2024", "Q1", "Feb").at("Store", "Jena").value("Amount", 2).add()
                .fact("Sales").at("Time", "2024", "Q2", "Apr").at("Store", "Berlin").value("Amount", 3).add()
                .fact("Sales").at("Time", "2024", "Q2", "May").at("Store", "Jena").value("Amount", 4).add())
                .config(ConfigConstants.ENABLE_EXP_CACHE, expressionCache);
    }

    static final String YEAR_TO_DATE = "WITH MEMBER [Measures].[YTD] AS"
            + " 'Cache(Sum(PeriodsToDate([Time].[Time].[Year]), [Measures].[Amount]))'"
            + " SELECT {[Measures].[YTD]} ON 0,"
            + " Filter([Time].[Time].[Month].Members, [Measures].[YTD] > 2) ON 1 FROM [Sales]";

    @Test
    void theSecondUseIsAHitAndTheGridIsTheSameWithoutTheCache() {
        QueryOutcome cached;
        try (World on = world(true)) {
            cached = on.run(YEAR_TO_DATE);
        }
        QueryOutcome plain;
        try (World off = world(false)) {
            plain = off.run(YEAR_TO_DATE);
        }

        assertThat(cached.succeeded()).as(cached.describeFailure()).isTrue();
        assertThat(cached.expCacheHits()).isPresent();
        assertThat(cached.expCacheHits().getAsInt()).as("the cells reuse what the filter computed").isPositive();
        assertThat(cached.view().orElseThrow().cells()).isEqualTo(plain.view().orElseThrow().cells());
        // Feb (3), Apr (6) and May (10) pass the filter, Jan (1) does not
        assertThat(cached.view().orElseThrow().cells()).hasSize(3);
    }
}
