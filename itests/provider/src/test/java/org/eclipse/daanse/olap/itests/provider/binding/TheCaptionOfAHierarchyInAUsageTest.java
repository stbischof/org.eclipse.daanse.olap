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
package org.eclipse.daanse.olap.itests.provider.binding;

import static org.assertj.core.api.Assertions.assertThat;

import org.eclipse.daanse.olap.api.element.Hierarchy;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;

/**
 * Without a caption of its own a hierarchy shows a name, not a dimension's caption: its own name, or, for the
 * dimension's unnamed hierarchy, the name of the usage. That hierarchy is named after the shared dimension,
 * and the caption shows the usage: [Hired].[Time] shows "Hired".
 */
class TheCaptionOfAHierarchyInAUsageTest {

    private static World hr() {
        return World.of(Olap.catalog("HR")
                .dimension("Time", d -> d
                        .hierarchy("Time", h -> h.allMember("All Time").level("Year"))
                        .hierarchy("Fiscal", h -> h.allMember("All Fiscal").level("Fiscal Year")))
                .cube("HR", c -> c.dimension("Hired", "Time").measure("Salary"))
                .build(), store -> store
                        .fact("HR").at("Hired", "2024").value("Salary", 10).add());
    }

    private static Hierarchy hierarchy(World world, String name) {
        return world.cube("HR").getHierarchies().stream()
                .filter(h -> h.getName().equals(name)).findFirst().orElseThrow();
    }

    @Test
    void theUnnamedHierarchyShowsTheUsage() {
        try (World world = hr()) {
            assertThat(hierarchy(world, "Time").getUniqueName()).isEqualTo("[Hired].[Time]");
            assertThat(hierarchy(world, "Time").getCaption()).isEqualTo("Hired");
        }
    }

    @Test
    void aNamedHierarchyShowsItsOwnName() {
        try (World world = hr()) {
            assertThat(hierarchy(world, "Fiscal").getCaption()).isEqualTo("Fiscal");
        }
    }
}
