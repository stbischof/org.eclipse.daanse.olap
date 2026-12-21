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
package org.eclipse.daanse.olap.itests.common.slicer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.on;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.testkit.world.World;
import org.eclipse.daanse.olap.testkit.result.MemberRef;
import org.junit.jupiter.api.Test;

/**
 * What a slicer of one member or one tuple sets before anything else is evaluated.
 *
 * <pre>
 * Geo (All Geo) > Country DE, FR;  Year (All Year) > 2023, 2024;  Amount, Units
 *   DE/2023 10/1, DE/2024 30/3, FR/2023 25/2
 * </pre>
 */
class WhatTheSlicerSetsTest {

    private static World world() {
        return World.of(Olap.catalog("Shop").cube("Sales", c -> c
                .dimension("Geo", d -> d.hierarchy(h -> h.allMember("All Geo").level("Country")))
                .dimension("Year", d -> d.hierarchy(h -> h.allMember("All Year").level("Year")))
                .measure("Amount").measure("Units")).build(), store -> store
                        .fact("Sales").at("Geo", "DE").at("Year", "2023").value("Amount", 10).value("Units", 1).add()
                        .fact("Sales").at("Geo", "DE").at("Year", "2024").value("Amount", 30).value("Units", 3).add()
                        .fact("Sales").at("Geo", "FR").at("Year", "2023").value("Amount", 25).value("Units", 2).add());
    }

    @Test
    void aTupleSlicerOfSeveralHierarchiesAndAMeasureReadsThatCell() {
        try (World world = world()) {
            assertThatMdx(world.run("SELECT FROM [Sales] WHERE ([Geo].[Geo].[DE], [Year].[Year].[2024], [Measures].[Units])"))
                    .cell(new MemberRef[0]).hasValue(3);
        }
    }

    @Test
    void theSlicerIsTheCurrentMemberOfItsHierarchyOnEveryAxis() {
        try (World world = world()) {
            var result = world.run("WITH MEMBER [Measures].[Y] AS '[Year].[Year].CurrentMember.Name' "
                    + "SELECT {[Measures].[Y], [Measures].[Amount]} ON 0, [Geo].[Geo].[Country].Members ON 1 FROM [Sales] WHERE [Year].[Year].[2023]");
            assertThatMdx(result).cell(on("Geo", "DE"), on("Measures", "Y")).hasValue("2023");
            assertThatMdx(result).cell(on("Geo", "DE"), on("Measures", "Amount")).hasValue(10);
        }
    }

    @Test
    void aHierarchyWithoutAMemberInTheSlicerStandsOnItsDefault() {
        try (World world = world()) {
            assertThatMdx(world.run("SELECT {[Measures].[Amount]} ON 0 FROM [Sales] WHERE ([Geo].[Geo].[DE], [Year].[Year])"))
                    .cell(on("Measures", "Amount")).hasValue(40);
        }
    }

    @Test
    void aMemberNamedInAFormulaOverridesTheSlicerForThatEvaluation() {
        try (World world = world()) {
            var result = world.run("WITH MEMBER [Measures].[Other] AS '([Measures].[Amount], [Year].[Year].[2024])' "
                    + "SELECT {[Measures].[Amount], [Measures].[Other]} ON 0 FROM [Sales] WHERE ([Geo].[Geo].[DE], [Year].[Year].[2023])");
            assertThatMdx(result).cell(on("Measures", "Amount")).hasValue(10);
            assertThatMdx(result).cell(on("Measures", "Other")).hasValue(30);
        }
    }

    @Test
    void aQueryOfOnlyASlicerHasOneCellAndOneAxisOneCellPerPosition() {
        try (World world = world()) {
            var noAxis = world.run("SELECT FROM [Sales] WHERE ([Geo].[Geo].[FR], [Measures].[Amount])");
            assertThat(noAxis.view().orElseThrow().axis(0)).isEmpty();
            assertThatMdx(noAxis).cell(new MemberRef[0]).hasValue(25);
            var oneAxis = world.run("SELECT [Year].[Year].[Year].Members ON 0 FROM [Sales] WHERE ([Geo].[Geo].[DE], [Measures].[Units])");
            assertThatMdx(oneAxis).cell(on("Year", "2023")).hasValue(1);
            assertThatMdx(oneAxis).cell(on("Year", "2024")).hasValue(3);
        }
    }
}
