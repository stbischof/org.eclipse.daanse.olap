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
package org.eclipse.daanse.olap.provider.core.cache;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;

import org.eclipse.daanse.olap.api.cache.CacheControl;
import org.eclipse.daanse.olap.api.cache.CacheControl.CellRegion;
import org.eclipse.daanse.olap.api.cache.CacheControl.MemberSet;
import org.eclipse.daanse.olap.api.element.Dimension;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.model.CatalogDef;
import org.eclipse.daanse.olap.provider.core.testkit.ProviderProbe;
import org.junit.jupiter.api.Test;

/**
 * What the cache control refuses, and that every refusal says what it was.
 *
 * <p>Members of this provider change where they come from, and the change invalidates them; they are not
 * edited in the cache. Every command that would edit one is therefore refused, with the reason and the way
 * round it in the same sentence. A region or a set of members built somewhere else is refused as well --
 * by name, because a cast that fails tells a caller nothing.
 */
class WhatTheCacheControlRefusesTest {

    private static final CatalogDef CATALOG = Olap.catalog("Shop")
            .cube("Sales", c -> c
                    .dimension("Geo", d -> d.hierarchy(h -> h.allMember("All Geo").level("Country").level("City")))
                    .measure("Amount"))
            .build();

    private static ProviderProbe probe() {
        return ProviderProbe.of(CATALOG)
                .filledWith(store -> store.members("Geo").add("A", "A1").add("B", "B1"));
    }

    /** Every command that would edit a member is refused, and the refusal names reason and way out. */
    @Test
    void everyEditingCommandIsRefusedWithReasonAndWayOut() {
        try (ProviderProbe probe = probe()) {
            CacheControl control = probe.cacheControl();
            Member city = probe.member("[Geo].[Geo].[A].[A1]");
            MemberSet set = control.createMemberSet(city, false);

            for (ThrowingCall call : List.<ThrowingCall>of(
                    () -> control.createAddCommand(city),
                    () -> control.createDeleteCommand(city),
                    () -> control.createDeleteCommand(set),
                    () -> control.createMoveCommand(city, probe.member("[Geo].[Geo].[B]")),
                    () -> control.createSetPropertyCommand(city, "Caption", "other"),
                    () -> control.createCompoundCommand(List.of()),
                    () -> control.createCompoundCommand(),
                    () -> control.execute(null))) {
                assertThatThrownBy(call::run).isInstanceOf(UnsupportedOperationException.class)
                        .hasMessageContaining("source").hasMessageContaining("not edited");
            }
        }
    }

    /** A refusal leaves everything as it was: the children of a member are still there to read. */
    @Test
    void aRefusalLeavesTheMembersAsTheyWere() {
        try (ProviderProbe probe = probe()) {
            CacheControl control = probe.cacheControl();
            Member country = probe.member("[Geo].[Geo].[A]");

            assertThatThrownBy(() -> control.createDeleteCommand(probe.member("[Geo].[Geo].[A].[A1]")))
                    .isInstanceOf(UnsupportedOperationException.class);

            assertThat(probe.member("[Geo].[Geo].[A].[A1]")).isNotNull();
            assertThat(country.getName()).isEqualTo("A");
        }
    }

    /** Forgetting a region no cell was ever read for runs without complaint. */
    @Test
    void forgettingWhatWasNeverReadRunsQuietly() {
        try (ProviderProbe probe = probe()) {
            CacheControl control = probe.cacheControl();
            CellRegion region = control.createCrossjoinRegion(
                    control.createMemberRegion(probe.member("[Geo].[Geo].[A]"), true),
                    control.createMeasuresRegion(probe.cube("Sales")));

            assertThatCode(() -> control.flush(region)).doesNotThrowAnyException();
        }
    }

    /** A region built somewhere else is refused by name, not by a cast that failed. */
    @Test
    void aRegionBuiltElsewhereIsRefusedByName() {
        try (ProviderProbe probe = probe()) {
            CacheControl control = probe.cacheControl();
            CellRegion foreign = new CellRegion() {

                @Override
                public List<Dimension> getDimensionality() {
                    return List.of();
                }

                @Override
                public String toString() {
                    return "a region of someone else";
                }
            };

            assertThatThrownBy(() -> control.flush(foreign)).isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("someone else");
        }
    }

    /** A set of members built somewhere else is refused by name too. */
    @Test
    void aSetOfMembersBuiltElsewhereIsRefusedByName() {
        try (ProviderProbe probe = probe()) {
            CacheControl control = probe.cacheControl();
            MemberSet foreign = new MemberSet() {

                @Override
                public String toString() {
                    return "a set of someone else";
                }
            };

            assertThatThrownBy(() -> control.flush(foreign)).isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("someone else");
            assertThatThrownBy(() -> control.createUnionSet(foreign))
                    .isInstanceOf(IllegalArgumentException.class);
        }
    }

    /** Narrowing a set to a level leaves it as it is, because such a set names hierarchies. */
    @Test
    void narrowingASetToALevelLeavesIt() {
        try (ProviderProbe probe = probe()) {
            CacheControl control = probe.cacheControl();
            MemberSet set = control.createMemberSet(probe.member("[Geo].[Geo].[A]"), true);

            assertThat(control.filter(probe.member("[Geo].[Geo].[A].[A1]").getLevel(), set)).isNotNull();
        }
    }

    /** Writing to the trace is only done where a writer was given. */
    @Test
    void theTraceIsWrittenOnlyWhereAWriterWasGiven() {
        try (ProviderProbe probe = probe()) {
            assertThatCode(() -> probe.cacheControl().trace("nobody reads this")).doesNotThrowAnyException();
        }
    }

    /** A call that may throw, so a table of them can be walked. */
    private interface ThrowingCall {
        void run();
    }
}
