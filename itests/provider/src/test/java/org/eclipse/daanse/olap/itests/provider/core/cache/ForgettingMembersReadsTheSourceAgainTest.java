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
package org.eclipse.daanse.olap.itests.provider.core.cache;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;

import org.eclipse.daanse.olap.api.cache.CacheControl;
import org.eclipse.daanse.olap.api.connection.Connection;
import org.eclipse.daanse.olap.api.result.Result;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.model.Access;
import org.eclipse.daanse.olap.metadata.model.CatalogDef;
import org.eclipse.daanse.olap.provider.api.spi.ContextHint;
import org.eclipse.daanse.olap.provider.api.spi.HierarchyRef;
import org.eclipse.daanse.olap.provider.api.spi.LevelRef;
import org.eclipse.daanse.olap.provider.api.spi.MemberRef;
import org.eclipse.daanse.olap.provider.api.spi.MemberSource;
import org.eclipse.daanse.olap.provider.api.spi.MemberSpec;
import org.eclipse.daanse.olap.provider.api.spi.QueryContext;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;

/**
 * Forgetting members reads them from the source again, and a member the source no longer has is gone.
 *
 * <pre>
 * Geo   Country > State > City        Time (no all member)
 * A ├─ A1 ├─ a1x                      2024 ├─ Q1
 *   │     └─ a1y                           └─ Q2
 *   └─ A2 └─ a2x
 * B └─ B1 └─ b1x
 * </pre>
 *
 * A source of its own counts how often it was asked and can be told to hide a city. Without a forgetting
 * the second asking is served from what was kept, so the count stands still; after one it moves, and what
 * the source has dropped is no longer seen -- through children, through the members of a level, through a
 * search by name, and through the eyes of a role that may see one subtree.
 */
class ForgettingMembersReadsTheSourceAgainTest {

    private static final String ROLE = "onlyA";

    private static final CatalogDef CATALOG = Olap.catalog("Shop")
            .cube("Sales", c -> c
                    .dimension("Geo", d -> d.hierarchy(h -> h.allMember("All Geo").level("Country").level("State")
                            .level("City")))
                    .dimension("Time", d -> d.hierarchy(h -> h.noAllMember().level("Year").level("Quarter")))
                    .measure("Amount"))
            .role(ROLE, r -> r.cube("Sales", Access.Cube.ALL, c -> c
                    .hierarchy("[Geo].[Geo]", Access.Hierarchy.CUSTOM, h -> h
                            .rollup(Access.Rollup.PARTIAL)
                            .member("[Geo].[Geo].[A]", Access.Member.ALL))))
            .build();

    /** A source that counts what it was asked and may hide one city. */
    static final class Counting implements MemberSource {

        private final MemberSource behind;
        private final AtomicInteger askings = new AtomicInteger();
        private volatile String hidden;

        Counting(MemberSource behind) {
            this.behind = behind;
        }

        int askings() {
            return askings.get();
        }

        void hide(String name) {
            hidden = name;
        }

        private boolean kept(MemberSpec member) {
            return hidden == null || !hidden.equals(member.effectiveName());
        }

        @Override
        public List<MemberSpec> roots(HierarchyRef hierarchy, ContextHint hint, QueryContext context) {
            askings.incrementAndGet();
            return behind.roots(hierarchy, hint, context).stream().filter(this::kept).toList();
        }

        @Override
        public Map<MemberRef, List<MemberSpec>> children(List<MemberRef> parents, ContextHint hint,
                QueryContext context) {
            askings.incrementAndGet();
            Map<MemberRef, List<MemberSpec>> found = behind.children(parents, hint, context);
            return found.entrySet().stream().collect(Collectors.toMap(Map.Entry::getKey,
                    entry -> entry.getValue().stream().filter(this::kept).toList()));
        }

        @Override
        public Optional<List<PlacedMember>> levelMembers(LevelRef level, ContextHint hint, QueryContext context) {
            askings.incrementAndGet();
            return behind.levelMembers(level, hint, context)
                    .map(found -> found.stream().filter(placed -> kept(placed.member())).toList());
        }

        @Override
        public Optional<PlacedMember> byNamePath(HierarchyRef hierarchy, List<String> namePath,
                QueryContext context) {
            askings.incrementAndGet();
            return behind.byNamePath(hierarchy, namePath, context).filter(placed -> kept(placed.member()));
        }
    }

    private static World world() {
        return World.of(CATALOG, store -> {
            store.members("Geo").add("A", "A1", "a1x").add("A", "A1", "a1y").add("A", "A2", "a2x")
                    .add("B", "B1", "b1x");
            store.members("Time").add("2024", "Q1").add("2024", "Q2");
        }).membersThrough(Counting::new);
    }

    private static List<String> namesOf(World world, String mdx, String... roles) {
        Connection connection = roles.length == 0 ? world.connection() : world.connection(roles);
        Result result = connection.execute(connection.parseQuery(mdx));
        return result.getAxes()[1].getPositions().stream().map(p -> p.getFirst().getName()).toList();
    }

    private static final String CITIES_OF_A1 =
            "SELECT {[Measures].[Amount]} ON 0, [Geo].[Geo].[A].[A1].Children ON 1 FROM [Sales]";
    private static final String EVERY_CITY =
            "SELECT {[Measures].[Amount]} ON 0, [Geo].[Geo].[City].Members ON 1 FROM [Sales]";

    private static CacheControl control(World world) {
        return world.connection().getCacheControl(null);
    }

    /** Asked twice without a forgetting, the source is asked once: the second reading was kept. */
    @Test
    void withoutAForgettingTheSecondReadingIsKept() {
        try (World world = world()) {
            Counting source = world.memberSource(Counting.class);
            namesOf(world, CITIES_OF_A1);
            int afterFirst = source.askings();

            namesOf(world, CITIES_OF_A1);

            assertThat(source.askings()).isEqualTo(afterFirst);
        }
    }

    /** Forgetting from the member that stands for everything downward sends the next reading to the source. */
    @Test
    void forgettingEverythingSendsTheNextReadingToTheSource() {
        try (World world = world()) {
            Counting source = world.memberSource(Counting.class);
            namesOf(world, CITIES_OF_A1);
            int afterFirst = source.askings();

            CacheControl control = control(world);
            control.flush(control.createMemberSet(world.member("[Geo].[Geo].[All Geo]"), true));

            namesOf(world, CITIES_OF_A1);
            assertThat(source.askings()).isGreaterThan(afterFirst);
        }
    }

    /** Forgetting one subtree sends its reading to the source, and the reading keeps its members. */
    @Test
    void forgettingOneSubtreeStillReadsTheSameMembers() {
        try (World world = world()) {
            Counting source = world.memberSource(Counting.class);
            assertThat(namesOf(world, CITIES_OF_A1)).containsExactly("a1x", "a1y");
            int afterFirst = source.askings();

            CacheControl control = control(world);
            control.flush(control.createMemberSet(world.member("[Geo].[Geo].[A].[A1]"), true));

            assertThat(namesOf(world, CITIES_OF_A1)).containsExactly("a1x", "a1y");
            assertThat(source.askings()).isGreaterThan(afterFirst);
        }
    }

    /** Forgetting a single member, without what lies under it, is allowed and reads anew. */
    @Test
    void forgettingASingleMemberReadsAnew() {
        try (World world = world()) {
            Counting source = world.memberSource(Counting.class);
            namesOf(world, CITIES_OF_A1);
            int afterFirst = source.askings();

            CacheControl control = control(world);
            control.flush(control.createMemberSet(world.member("[Geo].[Geo].[A].[A1].[a1x]"), false));

            namesOf(world, CITIES_OF_A1);
            assertThat(source.askings()).isGreaterThan(afterFirst);
        }
    }

    /** A hierarchy with no member standing for everything is forgotten through its own members. */
    @Test
    void aHierarchyWithoutSuchAMemberIsForgottenThroughItsOwn() {
        try (World world = world()) {
            Counting source = world.memberSource(Counting.class);
            String quarters = "SELECT {[Measures].[Amount]} ON 0, [Time].[Time].[2024].Children ON 1 FROM [Sales]";
            assertThat(namesOf(world, quarters)).containsExactly("Q1", "Q2");
            int afterFirst = source.askings();

            CacheControl control = control(world);
            control.flush(control.createMemberSet(world.member("[Time].[Time].[2024]"), true));

            assertThat(namesOf(world, quarters)).containsExactly("Q1", "Q2");
            assertThat(source.askings()).isGreaterThan(afterFirst);
        }
    }

    /** A city the source has dropped is gone from children, from a level and from a search by name. */
    @Test
    void aCityTheSourceDroppedIsGoneEverywhere() {
        try (World world = world()) {
            Counting source = world.memberSource(Counting.class);
            assertThat(namesOf(world, CITIES_OF_A1)).containsExactly("a1x", "a1y");
            assertThat(namesOf(world, EVERY_CITY)).contains("a1y");

            source.hide("a1y");
            CacheControl control = control(world);
            control.flush(control.createMemberSet(world.member("[Geo].[Geo].[All Geo]"), true));

            assertThat(namesOf(world, CITIES_OF_A1)).containsExactly("a1x");
            assertThat(namesOf(world, EVERY_CITY)).doesNotContain("a1y");
        }
    }

    /** A role that may see one subtree sees the dropped city no longer either. */
    @Test
    void aRoleSeesTheDroppedCityNoLongerEither() {
        try (World world = world()) {
            Counting source = world.memberSource(Counting.class);
            assertThat(namesOf(world, CITIES_OF_A1, ROLE)).containsExactly("a1x", "a1y");

            source.hide("a1y");
            CacheControl control = control(world);
            control.flush(control.createMemberSet(world.member("[Geo].[Geo].[All Geo]"), true));

            assertThat(namesOf(world, CITIES_OF_A1, ROLE)).containsExactly("a1x");
        }
    }
}
