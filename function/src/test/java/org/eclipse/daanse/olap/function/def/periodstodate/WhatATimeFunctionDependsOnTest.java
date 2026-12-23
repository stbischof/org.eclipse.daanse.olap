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
package org.eclipse.daanse.olap.function.def.periodstodate;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.eclipse.daanse.olap.api.calc.Calc;
import org.eclipse.daanse.olap.api.element.Level;
import org.eclipse.daanse.olap.api.element.LevelType;
import org.eclipse.daanse.olap.api.type.MemberType;
import org.eclipse.daanse.olap.api.type.SetType;
import org.eclipse.daanse.olap.function.def.periodstodate.xtd.XtdWithoutMemberCalc;
import org.eclipse.daanse.olap.testkit.core.Calcs;
import org.eclipse.daanse.olap.testkit.core.Fake;
import org.eclipse.daanse.olap.testkit.core.FakeCube;
import org.eclipse.daanse.olap.testkit.core.FakeHierarchy;
import org.junit.jupiter.api.Test;

/**
 * What a time function depends on: compiled without a fixed member it depends on the hierarchy of its
 * level (without a level, on the time hierarchy), with a fixed member on no hierarchy at all.
 */
class WhatATimeFunctionDependsOnTest {

    private static final FakeCube CUBE = Fake.cube("Sales").measures("X")
            .dimension(Fake.dimension("Time").time()
                    .hierarchy(Fake.hierarchy("Time").level("Year", LevelType.TIME_YEARS).members("2025").level("Quarter", LevelType.TIME_QUARTERS).members("Q1", "Q2")))
            .hierarchy(Fake.hierarchy("Geo").level("Country").members("DE").level("City").members("Jena"))
            .hierarchy(Fake.hierarchy("Other").level("Kind").members("K")).build();
    private static final FakeHierarchy TIME = CUBE.hierarchy("Time");
    private static final FakeHierarchy GEO = CUBE.hierarchy("Geo");
    private static final FakeHierarchy OTHER = CUBE.hierarchy("Other");
    private static final Level QUARTER = TIME.getLevels().get(1);

    private static SetType setOf(FakeHierarchy hierarchy) {
        return new SetType(MemberType.forHierarchy(hierarchy));
    }

    /** PeriodsToDate with a fixed member depends on nothing; with the level only, on the level's hierarchy. */
    @Test
    void periodsToDate() {
        Calc<?> fixed = new PeriodsToDateCalc(setOf(TIME), Calcs.of(QUARTER), Calcs.of(TIME.member("2025", "Q2")), null);
        assertThat(fixed.dependsOn(TIME)).isFalse();
        assertThat(fixed.dependsOn(GEO)).isFalse();

        Calc<?> levelOnly = new PeriodsToDateCalc(setOf(TIME), Calcs.of(QUARTER), null, null);
        assertThat(levelOnly.dependsOn(TIME)).isTrue();
        assertThat(levelOnly.dependsOn(GEO)).isFalse();

        Calc<?> nothing = new PeriodsToDateCalc(setOf(TIME), null, null, TIME);
        assertThat(nothing.dependsOn(TIME)).isTrue();
        assertThat(nothing.dependsOn(OTHER)).isFalse();
    }

    /** Ytd without a member depends on every hierarchy of the time dimension and on no other. */
    @Test
    void ytdWithoutAMember() {
        Calc<?> ytd = new XtdWithoutMemberCalc(setOf(TIME), List.of(TIME.getLevels().get(0)));

        assertThat(ytd.dependsOn(TIME)).isTrue();
        assertThat(ytd.dependsOn(GEO)).isFalse();
        assertThat(ytd.dependsOn(OTHER)).isFalse();
    }
}
