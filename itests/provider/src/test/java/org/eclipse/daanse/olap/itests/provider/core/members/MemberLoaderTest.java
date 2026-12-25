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
package org.eclipse.daanse.olap.itests.provider.core.members;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.on;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.common.Util;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.model.CatalogDef;
import org.eclipse.daanse.olap.provider.api.spi.ContextHint;
import org.eclipse.daanse.olap.provider.api.spi.HierarchyRef;
import org.eclipse.daanse.olap.provider.api.spi.LevelRef;
import org.eclipse.daanse.olap.provider.api.spi.MemberRef;
import org.eclipse.daanse.olap.provider.api.spi.MemberSource;
import org.eclipse.daanse.olap.provider.api.spi.MemberSource.PlacedMember;
import org.eclipse.daanse.olap.provider.api.spi.MemberSpec;
import org.eclipse.daanse.olap.provider.api.spi.QueryContext;
import org.eclipse.daanse.olap.testkit.world.MdxAssert;
import org.eclipse.daanse.olap.testkit.world.MemberTrace;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;

/**
 * How the runtime reads members from a member source: once per list, by name path or level by level, in
 * source order, and what a failing source does to the queries around it.
 *
 * <pre>
 * Geo (All) > Country > City         Amount
 *   DE: Berlin 10, Jena 20, Kiel 5
 *   FR: Paris 40, Lyon 3
 * Time (All) > Year: 2023, 2024 (facts all in 2024)
 * </pre>
 */
class MemberLoaderTest {

    static final CatalogDef SHOP = Olap.catalog("Shop")
            .cube("Sales", c -> c
                    .dimension("Geo", d -> d.hierarchy(h -> h.allMember("All Geo").level("Country").level("City")))
                    .dimension("Time", d -> d.hierarchy(h -> h.allMember("All Time").level("Year")))
                    .measure("Amount"))
            .build();

    static World shop() {
        return World.of(SHOP, store -> {
            store.fact("Sales").at("Geo", "DE", "Berlin").at("Time", 2024).value("Amount", 10).add()
                    .fact("Sales").at("Geo", "DE", "Jena").at("Time", 2024).value("Amount", 20).add()
                    .fact("Sales").at("Geo", "DE", "Kiel").at("Time", 2024).value("Amount", 5).add()
                    .fact("Sales").at("Geo", "FR", "Paris").at("Time", 2024).value("Amount", 40).add()
                    .fact("Sales").at("Geo", "FR", "Lyon").at("Time", 2024).value("Amount", 3).add();
            store.members("Time").add(2023);
        });
    }

    /** A member source that answers roots and children only, so the runtime works out the rest itself. */
    static class RootsAndChildren implements MemberSource {
        final MemberSource inner;

        RootsAndChildren(MemberSource inner) {
            this.inner = inner;
        }

        @Override
        public List<MemberSpec> roots(HierarchyRef hierarchy, ContextHint hint, QueryContext context) {
            return inner.roots(hierarchy, hint, context);
        }

        @Override
        public Map<MemberRef, List<MemberSpec>> children(List<MemberRef> parents, ContextHint hint, QueryContext context) {
            return inner.children(parents, hint, context);
        }
    }

    /** A source that also answers a name path, walking its own roots and children (Geo: Country > City). */
    static class AnsweringNamePaths extends RootsAndChildren {
        AnsweringNamePaths(MemberSource inner) {
            super(inner);
        }

        @Override
        public Optional<PlacedMember> byNamePath(HierarchyRef hierarchy, List<String> namePath, QueryContext context) {
            List<String> levels = List.of("Country", "City");
            List<Object> keys = new ArrayList<>();
            List<MemberSpec> candidates = inner.roots(hierarchy, ContextHint.NONE, context);
            for (int i = 0; i < namePath.size(); i++) {
                String name = namePath.get(i);
                MemberSpec found = candidates.stream().filter(m -> m.effectiveName().equals(name)).findFirst().orElse(null);
                if (found == null) {
                    return Optional.empty();
                }
                if (i == namePath.size() - 1) {
                    return Optional.of(new PlacedMember(keys, found));
                }
                keys.add(found.key());
                MemberRef parent = new MemberRef(hierarchy.level(levels.get(i)), keys);
                candidates = inner.children(List.of(parent), ContextHint.NONE, context).getOrDefault(parent, List.of());
            }
            return Optional.empty();
        }
    }

    /** A source that also answers ranges and leads on a level itself, from its roots and children (Geo). */
    static class AnsweringRangesAndLeads extends AnsweringNamePaths {
        AnsweringRangesAndLeads(MemberSource inner) {
            super(inner);
        }

        /** Every member of the level the reference stands on, in source order. */
        private List<PlacedMember> level(MemberRef member, QueryContext context) {
            HierarchyRef hierarchy = member.level().hierarchy();
            List<PlacedMember> level = new ArrayList<>();
            for (MemberSpec root : inner.roots(hierarchy, ContextHint.NONE, context)) {
                if (member.keyPath().size() == 1) {
                    level.add(new PlacedMember(List.of(), root));
                    continue;
                }
                MemberRef parent = new MemberRef(hierarchy.level("Country"), List.of(root.key()));
                for (MemberSpec child : inner.children(List.of(parent), ContextHint.NONE, context)
                        .getOrDefault(parent, List.of())) {
                    level.add(new PlacedMember(List.of(root.key()), child));
                }
            }
            return level;
        }

        private static int indexOf(List<PlacedMember> level, MemberRef member) {
            for (int i = 0; i < level.size(); i++) {
                List<Object> path = new ArrayList<>(level.get(i).parentKeyPath());
                path.add(level.get(i).member().key());
                if (path.equals(member.keyPath())) {
                    return i;
                }
            }
            return -1;
        }

        @Override
        public Optional<List<PlacedMember>> range(MemberRef from, MemberRef to, QueryContext context) {
            List<PlacedMember> level = level(from, context);
            int a = indexOf(level, from);
            int b = indexOf(level, to);
            return Optional.of(a < 0 || b < 0 || a > b ? List.of() : level.subList(a, b + 1));
        }

        @Override
        public Optional<Optional<PlacedMember>> lead(MemberRef member, int places, QueryContext context) {
            List<PlacedMember> level = level(member, context);
            int at = indexOf(level, member) + places;
            return Optional.of(at >= 0 && at < level.size() ? Optional.of(level.get(at))
                    : Optional.empty());
        }
    }

    static long asked(World world, int since, MemberTrace.Ask ask) {
        return world.memberTrace().callsSince(since).stream().filter(c -> c.ask() == ask).count();
    }

    static Member byUniqueName(World world, String uniqueName) {
        return world.reader().getMemberByUniqueName(Util.parseIdentifier(uniqueName), true);
    }

    static List<String> names(List<? extends Member> members) {
        return members.stream().map(Member::getName).toList();
    }

    // ---- 001 what is loaded answers names ----------------------------------------------------------------

    @Test
    void loadedLevelMembersAndChildrenAnswerNamesWithoutAskingAgain() {
        try (World world = shop().membersThrough(RootsAndChildren::new).tracing()) {
            world.run("SELECT {[Measures].[Amount]} ON 0, [Geo].[Geo].[City].Members ON 1 FROM [Sales]");
            int done = world.memberTrace().calls().size();
            assertThat(world.member("[Geo].[Geo].[DE].[Jena]").getName()).isEqualTo("Jena");
            assertThat(world.member("[Geo].[Geo].[FR].[Lyon]").getName()).isEqualTo("Lyon");
            assertThat(world.memberTrace().callsSince(done)).as("names among the loaded members cost no call").isEmpty();
            assertThatMdx(world.run("SELECT {[Measures].[Amount]} ON 0, {[Geo].[Geo].[DE].[Kiel], [Geo].[Geo].[DE].[Berlin]} ON 1 FROM [Sales]"))
                    .rows().hasNames("Kiel", "Berlin");
            assertThat(world.memberTrace().callsSince(done)).isEmpty();
        }
    }

    @Test
    void aMemberFoundByNameDoesNotStandForTheListOfItsSiblings() {
        try (World world = shop().membersThrough(AnsweringNamePaths::new).tracing()) {
            assertThat(byUniqueName(world, "[Geo].[Geo].[DE].[Jena]").getName()).isEqualTo("Jena");
            int done = world.memberTrace().calls().size();
            assertThatMdx(world.run("SELECT {[Measures].[Amount]} ON 0, [Geo].[Geo].[DE].Children ON 1 FROM [Sales]"))
                    .rows().hasNames("Berlin", "Jena", "Kiel");
            assertThat(world.memberTrace().callsSince(done)).as("the children are asked for").isNotEmpty();
        }
    }

    @Test
    void aNameMissingAmongTheLoadedMembersIsAnErrorNotAGap() {
        try (World world = shop().membersThrough(RootsAndChildren::new).tracing()) {
            world.run("SELECT {[Measures].[Amount]} ON 0, [Geo].[Geo].[City].Members ON 1 FROM [Sales]");
            MdxAssert.that(world, "SELECT {[Measures].[Amount]} ON 0, {[Geo].[Geo].[DE].[Jena], [Geo].[Geo].[DE].[Erfurt]} ON 1 FROM [Sales]")
                    .fails().withMessageContaining("Erfurt");
        }
    }

    // ---- 002 by name path, then the siblings in source order -------------------------------------------------

    @Test
    void aSourceThatKnowsNamePathsIsAskedOnceAndTheSiblingsFollowInSourceOrder() {
        try (World world = shop().membersThrough(AnsweringNamePaths::new).tracing()) {
            int done = world.memberTrace().calls().size();
            // by unique name: the reader asks the source for the path (MDX resolution walks the levels)
            assertThat(byUniqueName(world, "[Geo].[Geo].[DE].[Kiel]").getName()).isEqualTo("Kiel");
            assertThat(asked(world, done, MemberTrace.Ask.NAME_PATH)).isEqualTo(1);
            assertThat(asked(world, done, MemberTrace.Ask.CHILDREN)).as(world.memberTrace().describe()).isZero();
            assertThatMdx(world.run("SELECT {[Measures].[Amount]} ON 0, [Geo].[Geo].[DE].Children ON 1 FROM [Sales]"))
                    .rows().hasNames("Berlin", "Jena", "Kiel");
        }
    }

    @Test
    void withoutNamePathsOnlyTheAncestorsOfThePathAreAskedForChildren() {
        try (World world = shop().membersThrough(RootsAndChildren::new).tracing()) {
            int done = world.memberTrace().calls().size();
            assertThat(world.member("[Geo].[Geo].[DE].[Kiel]").getName()).isEqualTo("Kiel");
            List<String> about = world.memberTrace().callsSince(done).stream()
                    .filter(c -> c.ask() == MemberTrace.Ask.CHILDREN).map(MemberTrace.Call::about).toList();
            assertThat(about.toString()).contains("DE").doesNotContain("FR");
            assertThatMdx(world.run("SELECT {[Measures].[Amount]} ON 0, [Geo].[Geo].[DE].Children ON 1 FROM [Sales]"))
                    .rows().hasNames("Berlin", "Jena", "Kiel");
        }
    }

    // ---- 003 siblings of the same name ---------------------------------------------------------------------

    @Test
    void siblingsOfOneNameButTwoKeysStayTwoMembers() {
        CatalogDef catalog = Olap.catalog("Twins")
                .cube("Sales", c -> c.dimension("Item", d -> d.hierarchy(h -> h.allMember("All Item").level("Item"))).measure("Amount"))
                .build();
        try (World world = World.of(catalog, store -> {
            store.members("Item").addPath(MemberSpec.of(1, "One")).addPath(MemberSpec.of("1", "One"));
            store.fact("Sales").at("Item", 1).value("Amount", 5).add().fact("Sales").at("Item", "1").value("Amount", 7).add();
        })) {
            var children = world.run("SELECT {[Measures].[Amount]} ON 0, [Item].[Item].[All Item].Children ON 1 FROM [Sales]");
            assertThatMdx(children).rows().hasNames("One", "One");
            assertThat(children.view().orElseThrow().cells().stream().map(c -> c.value()).toList()).containsExactly(5.0, 7.0);
            assertThatMdx(world.run("SELECT {[Measures].[Amount]} ON 0 FROM [Sales] WHERE [Item].[Item].[One]"))
                    .cell(on("Measures", "Amount")).hasValue(5);   // the first in hierarchy order
            MdxAssert.that(world, "SELECT {[Measures].[Amount]} ON 0, {[Item].[Item].[One], [Item].[Item].[Two]} ON 1 FROM [Sales]")
                    .fails().withMessageContaining("Two");
        }
    }

    // ---- 004 concurrent first reads -------------------------------------------------------------------------

    @Test
    void concurrentQueriesReadAListOnceAndSeeTheSameMembers() throws Exception {
        AtomicInteger levelReads = new AtomicInteger();
        try (World world = shop().membersThrough(store -> new RootsAndChildren(store) {
            @Override
            public Map<MemberRef, List<MemberSpec>> children(List<MemberRef> parents, ContextHint hint, QueryContext context) {
                levelReads.incrementAndGet();
                try {
                    Thread.sleep(20);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                return super.children(parents, hint, context);
            }
        })) {
            ExecutorService pool = Executors.newFixedThreadPool(6);
            try {
                CountDownLatch start = new CountDownLatch(1);
                List<Future<List<Member>>> lists = new ArrayList<>();
                for (int i = 0; i < 6; i++) {
                    lists.add(pool.submit(() -> {
                        start.await();
                        return new ArrayList<>(world.reader().getLevelMembers(
                                world.member("[Geo].[Geo].[DE].[Jena]").getLevel(), false));
                    }));
                }
                start.countDown();
                List<Member> first = lists.get(0).get();
                for (Future<List<Member>> list : lists) {
                    List<Member> other = list.get();
                    assertThat(other).hasSize(5);
                    for (int i = 0; i < other.size(); i++) {
                        assertThat(other.get(i)).isSameAs(first.get(i));
                    }
                }
            } finally {
                pool.shutdownNow();
            }
            assertThat(levelReads.get()).as("each parent's children read once").isLessThanOrEqualTo(2);
        }
        AtomicBoolean broken = new AtomicBoolean(true);
        try (World world = shop().membersThrough(store -> new RootsAndChildren(store) {
            @Override
            public Map<MemberRef, List<MemberSpec>> children(List<MemberRef> parents, ContextHint hint, QueryContext context) {
                if (broken.get()) {
                    throw new IllegalStateException("the city table is locked");
                }
                return super.children(parents, hint, context);
            }
        })) {
            MdxAssert.that(world, "SELECT {[Measures].[Amount]} ON 0, [Geo].[Geo].[City].Members ON 1 FROM [Sales]")
                    .fails().withMessageContaining("the city table is locked");
            broken.set(false);
            assertThatMdx(world.run("SELECT {[Measures].[Amount]} ON 0, [Geo].[Geo].[City].Members ON 1 FROM [Sales]"))
                    .rows().hasNames("Berlin", "Jena", "Kiel", "Paris", "Lyon");
        }
    }

    // ---- 005 each list once, forgetting reads anew ------------------------------------------------------------

    @Test
    void eachListIsReadOnceAndAForgettingReadsItAnew() {
        try (World world = shop().membersThrough(RootsAndChildren::new).tracing()) {
            String cities = "SELECT {[Measures].[Amount]} ON 0, [Geo].[Geo].[City].Members ON 1 FROM [Sales]";
            world.run(cities);
            int done = world.memberTrace().calls().size();
            world.run(cities);
            world.run("SELECT {[Measures].[Amount]} ON 0, [Geo].[Geo].[Country].Members ON 1 FROM [Sales]");
            assertThat(world.memberTrace().callsSince(done)).isEmpty();
            Member jena = world.member("[Geo].[Geo].[DE].[Jena]");
            world.store().members("Geo").add("DE", "Erfurt");
            world.memberTrace().invalidation().membersChanged(new HierarchyRef("Sales", "Geo", "Geo"));
            assertThatMdx(world.run(cities)).rows().hasNames("Berlin", "Jena", "Kiel", "Erfurt", "Paris", "Lyon");
            assertThat(world.memberTrace().callsSince(done)).as("the forgotten lists are read anew").isNotEmpty();
            assertThat(world.member("[Geo].[Geo].[DE].[Jena]")).as("a new instance after forgetting").isNotSameAs(jena);
        }
    }

    // ---- 007 a partial earlier load does not disturb a full listing --------------------------------------------

    @Test
    void aPartlyLoadedBranchListsEveryMemberOnceInHierarchyOrder() {
        try (World world = shop().tracing()) {
            world.run("SELECT {[Measures].[Amount]} ON 0 FROM [Sales] WHERE [Geo].[Geo].[FR].[Lyon]");
            world.run("SELECT {[Measures].[Amount]} ON 0 FROM [Sales] WHERE [Geo].[Geo].[DE].[Kiel]");
            assertThatMdx(world.run("SELECT {[Measures].[Amount]} ON 0, [Geo].[Geo].Members ON 1 FROM [Sales]"))
                    .rows().hasNames("All Geo", "DE", "Berlin", "Jena", "Kiel", "FR", "Paris", "Lyon");
            assertThatMdx(world.run("SELECT {[Measures].[Amount]} ON 0, [Geo].[Geo].[City].Members ON 1 FROM [Sales]"))
                    .rows().hasNames("Berlin", "Jena", "Kiel", "Paris", "Lyon");
            var descendants = world.run("SELECT {[Measures].[Amount]} ON 0, Descendants([Geo].[Geo].[FR], [Geo].[Geo].[City]) ON 1 FROM [Sales]");
            assertThatMdx(descendants).rows().hasNames("Paris", "Lyon");
            assertThatMdx(descendants).cell(on("Geo", "Lyon"), on("Measures", "Amount")).hasValue(3);
        }
    }

    @Test
    void someThousandLeavesComeOnceEachAfterAPartialLoad() {
        CatalogDef catalog = Olap.catalog("Many")
                .cube("Sales", c -> c.dimension("Part", d -> d.hierarchy(h -> h.allMember("All Part").level("Group").level("Part"))).measure("Amount"))
                .build();
        try (World world = World.of(catalog, store -> {
            for (int g = 0; g < 4; g++) {
                for (int p = 0; p < 750; p++) {
                    store.fact("Sales").at("Part", "G" + g, String.format("P%04d", p)).value("Amount", 1).add();
                }
            }
        })) {
            world.run("SELECT {[Measures].[Amount]} ON 0 FROM [Sales] WHERE [Part].[Part].[G2].[P0500]");
            var all = world.run("SELECT {[Measures].[Amount]} ON 0, [Part].[Part].[Part].Members ON 1 FROM [Sales]");
            List<String> rows = all.view().orElseThrow().axis(1).orElseThrow().uniqueNames();
            assertThat(rows).hasSize(3000).doesNotHaveDuplicates();
            assertThat(rows.get(1500)).isEqualTo("[Part].[Part].[G2].[P0000]");
            assertThat(rows.get(2000)).isEqualTo("[Part].[Part].[G2].[P0500]");
        }
    }

    // ---- 008 order keys --------------------------------------------------------------------------------------

    @Test
    void anOrderedLevelListsByOrderKeyWithinEachParentAndATieKeepsTheKeyOrder() {
        CatalogDef catalog = Olap.catalog("Ordered")
                .cube("Sales", c -> c.dimension("Month", d -> d.hierarchy(h -> h.allMember("All Month").level("Month", l -> l.ordered())))
                        .measure("Amount"))
                .build();
        try (World world = World.of(catalog, store -> {
            store.members("Month").addPath(MemberSpec.of("Mar").orderKey(3)).addPath(MemberSpec.of("Jan").orderKey(1))
                    .addPath(MemberSpec.of("Feb").orderKey(2)).addPath(MemberSpec.of("Feb2").orderKey(2));
            store.fact("Sales").at("Month", "Jan").value("Amount", 1).add().fact("Sales").at("Month", "Mar").value("Amount", 3).add();
        })) {
            assertThatMdx(world.run("SELECT {[Measures].[Amount]} ON 0, [Month].[Month].[Month].Members ON 1 FROM [Sales]"))
                    .rows().hasNames("Jan", "Feb", "Feb2", "Mar");
            assertThatMdx(world.run("SELECT {[Measures].[Amount]} ON 0, [Month].[Month].[All Month].Children ON 1 FROM [Sales]"))
                    .rows().hasNames("Jan", "Feb", "Feb2", "Mar");
            assertThatMdx(world.run("SELECT {[Measures].[Amount]} ON 0, TopCount([Month].[Month].[Month].Members, 2) ON 1 FROM [Sales]"))
                    .rows().hasNames("Jan", "Feb");
        }
    }

    /**
     * An upper level whose key, name and order are one value (Year without All, ordered by its key) above a level of
     * its own members: Filter(NOT IsEmpty) over the lower level runs without error and keeps exactly the members with
     * facts.
     */
    @Test
    void filterNotIsEmptyBelowALevelWhoseKeyIsItsNameAndOrderKeepsTheMembersWithFacts() {
        CatalogDef catalog = Olap.catalog("Years")
                .cube("Sales", c -> c.dimension("Time", d -> d.hierarchy(h -> h.noAllMember().level("Year", l -> l.ordered())
                        .level("Quarter"))).measure("Amount"))
                .build();
        try (World world = World.of(catalog, store -> {
            store.members("Time").addPath(MemberSpec.of(2024).orderKey(2024), MemberSpec.of("Q1"))
                    .addPath(MemberSpec.of(2024).orderKey(2024), MemberSpec.of("Q2"))
                    .addPath(MemberSpec.of(2023).orderKey(2023), MemberSpec.of("Q1"))
                    .addPath(MemberSpec.of(2023).orderKey(2023), MemberSpec.of("Q2"));
            store.fact("Sales").at("Time", 2023, "Q2").value("Amount", 5).add()
                    .fact("Sales").at("Time", 2024, "Q1").value("Amount", 7).add();
        })) {
            var result = world.run("SELECT {[Measures].[Amount]} ON 0, "
                    + "Filter([Time].[Time].[Quarter].Members, NOT IsEmpty([Measures].[Amount])) ON 1 FROM [Sales]");
            assertThatMdx(result).rows().hasUniqueNames("[Time].[Time].[2023].[Q2]", "[Time].[Time].[2024].[Q1]");
        }
    }

    // ---- 009 what a member description gives ------------------------------------------------------------------

    @Test
    void aDescriptionWithoutNameCaptionOrPropertyValueStillGivesAMember() {
        Map<String, Object> withAHole = new HashMap<>();
        withAHole.put("Note", null);
        withAHole.put("Size", "L");
        assertThatCode(() -> MemberSpec.of(7).properties(withAHole)).as("a property without value is no error").doesNotThrowAnyException();
        assertThat(MemberSpec.of(7).properties(withAHole).properties()).containsOnlyKeys("Size");
        CatalogDef catalog = Olap.catalog("Specs")
                .cube("Sales", c -> c.dimension("Item", d -> d.hierarchy(h -> h.allMember("All Item").level("Group").level("Item")))
                        .measure("Amount"))
                .build();
        try (World world = World.of(catalog, store -> {
            store.members("Item").addPath(MemberSpec.of("G").caption("Group G"), MemberSpec.of(42))
                    .addPath(MemberSpec.of("G").caption("Group G"), MemberSpec.of(43, "Named").properties(withAHole));
            store.fact("Sales").at("Item", "G", 42).value("Amount", 2).add().fact("Sales").at("Item", "G", 43).value("Amount", 3).add();
        })) {
            for (String axis : List.of("[Item].[Item].[G].Children", "[Item].[Item].[Item].Members")) {
                assertThatMdx(world.run("SELECT " + axis + " ON 0 FROM [Sales]")).columns().hasNames("42", "Named");
            }
            assertThatMdx(world.run("SELECT NON EMPTY CrossJoin([Item].[Item].[Item].Members, {[Measures].[Amount]}) ON 0 FROM [Sales]"))
                    .columns().hasUniqueNames("[Item].[Item].[G].[42] / [Measures].[Amount]", "[Item].[Item].[G].[Named] / [Measures].[Amount]");
            Member group = world.member("[Item].[Item].[G]");
            assertThat(group.getCaption()).isEqualTo("Group G");
            assertThat(group.getPropertyValue("CAPTION")).isEqualTo("Group G");
            Member named = world.member("[Item].[Item].[G].[Named]");
            assertThat(named.getCaption()).as("without caption the caption is the name").isEqualTo("Named");
        }
    }

    // ---- 012 a failing member source --------------------------------------------------------------------------

    @Test
    void aFailingHierarchyFailsOnlyTheQueriesThatTouchItAndIsAskedAgainLater() {
        AtomicBoolean broken = new AtomicBoolean(true);
        try (World world = shop().membersThrough(store -> new RootsAndChildren(store) {
            @Override
            public List<MemberSpec> roots(HierarchyRef hierarchy, ContextHint hint, QueryContext context) {
                if (broken.get() && hierarchy.dimension().equals("Time")) {
                    throw new IllegalStateException("the calendar is offline");
                }
                return super.roots(hierarchy, hint, context);
            }
        })) {
            assertThatMdx(world.run("SELECT {[Measures].[Amount]} ON 0, [Geo].[Geo].[Country].Members ON 1 FROM [Sales]"))
                    .cell(on("Geo", "DE"), on("Measures", "Amount")).hasValue(35);
            MdxAssert.that(world, "SELECT {[Measures].[Amount]} ON 0, [Time].[Time].[Year].Members ON 1 FROM [Sales]")
                    .fails().withMessageContaining("[Time]").withMessageContaining("the calendar is offline");
            broken.set(false);
            assertThatMdx(world.run("SELECT {[Measures].[Amount]} ON 0, [Time].[Time].[Year].Members ON 1 FROM [Sales]"))
                    .rows().hasNames("2024", "2023");
        }
    }

    // ---- 013 a richer source and a plain one agree ------------------------------------------------------------

    @Test
    void aSourceThatAnswersMoreAndAPlainOneGiveTheSameMembers() {
        List<String> queries = List.of(
                "SELECT {[Measures].[Amount]} ON 0, [Geo].[Geo].Members ON 1 FROM [Sales]",
                "SELECT {[Measures].[Amount]} ON 0, [Geo].[Geo].[City].Members ON 1 FROM [Sales]",
                "SELECT {[Measures].[Amount]} ON 0, {[Geo].[Geo].[DE].[Jena] : [Geo].[Geo].[FR].[Paris]} ON 1 FROM [Sales]",
                "SELECT {[Measures].[Amount]} ON 0, {[Geo].[Geo].[DE].[Kiel].Lead(1), [Geo].[Geo].[FR].[Lyon].Lead(1)} ON 1 FROM [Sales]",
                "SELECT {[Measures].[Amount]} ON 0, Descendants([Geo].[Geo].[All Geo], 2) ON 1 FROM [Sales]");
        for (String q : queries) {
            List<String> rich;
            List<String> plain;
            try (World world = shop()) {
                rich = world.run(q).view().orElseThrow().axis(1).orElseThrow().uniqueNames();
            }
            try (World world = shop().membersThrough(RootsAndChildren::new).tracing()) {
                plain = world.run(q).view().orElseThrow().axis(1).orElseThrow().uniqueNames();
            }
            assertThat(plain).as(q).isEqualTo(rich);
            try (World world = shop().membersThrough(AnsweringRangesAndLeads::new).tracing()) {
                assertThat(world.run(q).view().orElseThrow().axis(1).orElseThrow().uniqueNames())
                        .as("a source answering ranges and leads: " + q).isEqualTo(rich);
            }
        }
        try (World world = shop().membersThrough(AnsweringRangesAndLeads::new).tracing()) {
            world.run("SELECT {[Measures].[Amount]} ON 0, {[Geo].[Geo].[DE].[Jena] : [Geo].[Geo].[FR].[Paris]} ON 1 FROM [Sales]");
            world.run("SELECT {[Measures].[Amount]} ON 0, {[Geo].[Geo].[DE].[Kiel].Lead(1)} ON 1 FROM [Sales]");
            assertThat(asked(world, 0, MemberTrace.Ask.RANGE)).as("the range is the source's answer").isPositive();
            assertThat(asked(world, 0, MemberTrace.Ask.NEIGHBOUR)).as("the lead is the source's answer").isPositive();
            // the loader lets go of the hierarchy after each answer: another thread reads it right after
            CompletableFuture<List<String>> other = CompletableFuture.supplyAsync(
                    () -> world.run("SELECT {[Measures].[Amount]} ON 0, [Geo].[Geo].[City].Members ON 1 FROM [Sales]")
                            .view().orElseThrow().axis(1).orElseThrow().uniqueNames());
            assertThat(other).succeedsWithin(Duration.ofSeconds(20)).asList().hasSize(5);
        }
        try (World world = shop().membersThrough(RootsAndChildren::new).tracing()) {
            world.run("SELECT {[Measures].[Amount]} ON 0, [Geo].[Geo].[City].Members ON 1 FROM [Sales]");
            assertThat(asked(world, 0, MemberTrace.Ask.CHILDREN)).as("the children of all countries in one call").isEqualTo(1);
        }
    }

    /**
     * A cardinality the source gives -- an estimated row count as well -- holds without counting; without one the
     * level is counted.
     */
    @Test
    void aCardinalityTheSourceGivesHoldsWithoutCounting() {
        try (World world = shop().membersThrough(inner -> new RootsAndChildren(inner) {
            @Override
            public OptionalLong levelCardinality(LevelRef level) {
                return "City".equals(level.level()) ? OptionalLong.of(1000) : OptionalLong.empty();
            }
        })) {
            var levels = world.cube("Sales").getHierarchies().stream().filter(h -> h.getName().equals("Geo")).findFirst()
                    .orElseThrow().getLevels();
            var city = levels.stream().filter(l -> l.getName().equals("City")).findFirst().orElseThrow();
            var country = levels.stream().filter(l -> l.getName().equals("Country")).findFirst().orElseThrow();
            assertThat(city.getCardinality()).as("given by the source").isEqualTo(1000);
            assertThat(country.getCardinality()).as("counted").isEqualTo(2);
        }
    }

    /** Two uses of one dimension ask the source with two hierarchy references, one per use. */
    @Test
    void twoUsesOfOneDimensionAskWithTheirOwnReference() {
        Set<String> asked = ConcurrentHashMap.newKeySet();
        var catalog = Olap.catalog("Two")
                .dimension("Geo", d -> d.hierarchy(h -> h.allMember("All Geo").level("Country")))
                .cube("Sales", c -> c.dimension("Store", "Geo").dimension("Ship", "Geo").measure("Amount"))
                .build();
        try (World world = World.of(catalog, store -> store.fact("Sales").at("Store", "DE").at("Ship", "FR")
                .value("Amount", 1).add()).membersThrough(inner -> new RootsAndChildren(inner) {
                    @Override
                    public List<MemberSpec> roots(HierarchyRef hierarchy, ContextHint hint, QueryContext context) {
                        asked.add(hierarchy.dimension() + "/" + hierarchy.hierarchy());
                        return super.roots(hierarchy, hint, context);
                    }
                })) {
            world.run("SELECT {[Measures].[Amount]} ON 0, CrossJoin([Store].[Geo].[Country].Members, "
                    + "[Ship].[Geo].[Country].Members) ON 1 FROM [Sales]");
            assertThat(asked).contains("Store/Geo", "Ship/Geo");
        }
    }
}
