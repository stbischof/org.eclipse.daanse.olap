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
package org.eclipse.daanse.olap.itests.function.time;

import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.on;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.model.Access;
import org.eclipse.daanse.olap.provider.api.spi.MemberSpec;
import org.eclipse.daanse.olap.testkit.world.OlapExtension;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/**
 * OpeningPeriod and ClosingPeriod descending into a hierarchy with hidden or missing members: a target
 * level below a hidden member is reached, the hidden level itself gives the null member, a child without
 * children before the target level gives the null member, and the children come from the role's reader.
 *
 * <pre>
 * Geo (ragged): DE > North > {Jena, Erfurt}; VA > Rome (no region); FR > South (no city)
 * Role NoErfurt hides Erfurt
 * </pre>
 */
class OpeningAndClosingPeriodInARaggedHierarchyTest {

    @RegisterExtension
    static OlapExtension olap = OlapExtension.of(World.of(Olap.catalog("Trade")
            .cube("Sales", c -> c
                    .dimension("Geo", d -> d.hierarchy(h -> h.ragged().level("Country").level("Region").level("City")))
                    .measure("Amount"))
            .role("NoErfurt", r -> r.catalog(Access.Catalog.CUSTOM).cube("Sales", Access.Cube.ALL, g -> g
                    .hierarchy("[Geo].[Geo]", Access.Hierarchy.CUSTOM, a -> a.rollup(Access.Rollup.PARTIAL)
                            .member("[Geo].[Geo].[DE]", Access.Member.ALL).member("[Geo].[Geo].[DE].[North].[Erfurt]", Access.Member.NONE))))
            .build(), store -> {
                store.members("Geo")
                        .addPath(MemberSpec.of("DE"), MemberSpec.of("North"), MemberSpec.of("Jena"))
                        .addPath(MemberSpec.of("DE"), MemberSpec.of("North"), MemberSpec.of("Erfurt"))
                        .addPath(MemberSpec.of("VA"), MemberSpec.of("Rome").onLevel("City"))
                        .addPath(MemberSpec.of("FR"), MemberSpec.of("South"));
                store.fact("Sales").at("Geo", "DE", "North", "Jena").value("Amount", 20).add()
                        .fact("Sales").at("Geo", "DE", "North", "Erfurt").value("Amount", 30).add()
                        .fact("Sales").at("Geo", "VA", "Rome").value("Amount", 40).add();
            }));

    private static String asked(String formula) {
        return "WITH MEMBER [Measures].[Asked] AS '" + formula + ".UniqueName' SELECT {[Measures].[Asked]} ON 0 FROM [Sales]";
    }

    /** Below a hidden member the target level is reached; the hidden level itself is the null member. */
    @Test
    void belowAHiddenMember(World world) {
        assertThatMdx(world.run(asked("OpeningPeriod([Geo].[Geo].[City], [Geo].[Geo].[VA])"))).cell(on("Measures", "Asked")).hasValue("[Geo].[Geo].[VA].[Rome]");
        assertThatMdx(world.run(asked("OpeningPeriod([Geo].[Geo].[Region], [Geo].[Geo].[VA])"))).cell(on("Measures", "Asked")).isEmpty();
    }

    /** A child without children before the target level: the null member. */
    @Test
    void aChildWithoutChildrenBeforeTheTargetLevel(World world) {
        assertThatMdx(world.run(asked("ClosingPeriod([Geo].[Geo].[City], [Geo].[Geo].[FR])"))).cell(on("Measures", "Asked")).isEmpty();
    }

    /** The children come from the role's reader: with the last child hidden, ClosingPeriod gives the last visible one. */
    @Test
    void theChildrenComeFromTheRolesReader(World world) {
        assertThatMdx(world.run(asked("ClosingPeriod([Geo].[Geo].[City], [Geo].[Geo].[DE])"))).cell(on("Measures", "Asked")).hasValue("[Geo].[Geo].[DE].[North].[Erfurt]");
        assertThatMdx(world.run(asked("ClosingPeriod([Geo].[Geo].[City], [Geo].[Geo].[DE])"), "NoErfurt")).cell(on("Measures", "Asked")).hasValue("[Geo].[Geo].[DE].[North].[Jena]");
    }
}
