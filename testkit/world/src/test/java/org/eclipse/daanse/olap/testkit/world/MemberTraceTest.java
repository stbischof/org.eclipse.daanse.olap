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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.eclipse.daanse.olap.testkit.world.LoadAssert.assertThatLoading;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.eclipse.daanse.olap.provider.api.spi.ContextHint;
import org.eclipse.daanse.olap.provider.api.spi.HierarchyRef;
import org.eclipse.daanse.olap.provider.api.spi.Invalidation;
import org.eclipse.daanse.olap.provider.api.spi.MemberRef;
import org.eclipse.daanse.olap.provider.api.spi.MemberSource;
import org.eclipse.daanse.olap.provider.api.spi.MemberSpec;
import org.eclipse.daanse.olap.provider.api.spi.QueryContext;
import org.junit.jupiter.api.Test;
import org.opentest4j.AssertionFailedError;

class MemberTraceTest {

    private static final String CITIES = "SELECT {[Measures].[Amount]} ON 0, [Store].[Store].[City].Members ON 1"
            + " FROM [Sales]";

    /** Takes roots and children from the store, says itself that DE has no neighbour, and wants to invalidate. */
    private static final class Alone implements MemberSource, Invalidation.Aware {

        private final MemberSource members;
        private Invalidation invalidation;

        Alone(MemberSource members) {
            this.members = members;
        }

        @Override
        public void bind(Invalidation value) {
            this.invalidation = value;
        }

        @Override
        public List<MemberSpec> roots(HierarchyRef hierarchy, ContextHint hint, QueryContext context) {
            return members.roots(hierarchy, hint, context);
        }

        @Override
        public Map<MemberRef, List<MemberSpec>> children(List<MemberRef> parents, ContextHint hint,
                QueryContext context) {
            return members.children(parents, hint, context);
        }

        @Override
        public Optional<Optional<PlacedMember>> lead(MemberRef member, int places, QueryContext context) {
            return Optional.of(Optional.empty());
        }
    }

    @Test
    void aTracedWorldWritesDownEveryCallForMembersWithWhatItWasAbout() {
        try (World world = Shop.world().tracing()) {
            world.run(CITIES);

            assertThat(world.memberTrace().describe())
                    .contains("#1 ROOTS of [Store].[Store]: 2 members")
                    .contains("CHILDREN of").contains(": 3 members")
                    .contains("LEVEL_MEMBERS of [Store].[Store].[City]: worked out by the runtime");
        }
    }

    @Test
    void aRunAsksOnlyForTheMembersItDoesNotKnowYet() {
        try (World world = Shop.world().tracing()) {
            assertThatLoading(world, CITIES)
                    .askedForRoots(0).askedForChildren(1).askedForLevelMembers(2)
                    .askedForRange(0).askedForNeighbour(0).askedForNamePath(0)
                    .secondRun().askedForNoMembers();
        }
    }

    @Test
    void aWrongCountNamesBothSidesAndListsWhatTheRunAskedFor() {
        try (World world = Shop.world().tracing()) {
            assertThatThrownBy(() -> assertThatLoading(world, CITIES).askedForChildren(7))
                    .isInstanceOf(AssertionFailedError.class)
                    .hasMessageContainingAll("expected 7 calls for CHILDREN, the run made 1", "CHILDREN of", CITIES);
        }
        try (World world = Shop.world().tracing()) {
            assertThatThrownBy(() -> assertThatLoading(world, CITIES).askedForNoMembers())
                    .hasMessageContaining("expected no call for members, the run made 3");
        }
    }

    @Test
    void theMembersComeThroughTheWrapperOfTheStore() {
        String neighbour = "SELECT {[Store].[Store].[DE].NextMember} ON 0 FROM [Sales]";
        try (World world = Shop.world().membersThrough(Alone::new).tracing()) {
            assertThatMdx(world.run(neighbour)).columns().isEmpty();

            assertThatLoading(world, neighbour).askedForNeighbour(2);
            assertThat(world.memberSource(Alone.class).invalidation).isSameAs(world.memberTrace().invalidation());
        }
    }
}
