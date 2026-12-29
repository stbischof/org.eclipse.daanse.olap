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
package org.eclipse.daanse.olap.itests.provider.elements;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.on;

import java.util.List;
import java.util.Map;

import org.eclipse.daanse.olap.api.DataType;
import org.eclipse.daanse.olap.api.element.Cube;
import org.eclipse.daanse.olap.api.element.Dimension;
import org.eclipse.daanse.olap.api.element.Hierarchy;
import org.eclipse.daanse.olap.api.element.Level;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.element.ParentChildMember;
import org.eclipse.daanse.olap.common.StandardProperty;
import org.eclipse.daanse.olap.common.Util;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.model.CatalogDef;
import org.eclipse.daanse.olap.metadata.model.ValueKind;
import org.eclipse.daanse.olap.provider.api.spi.ContextHint;
import org.eclipse.daanse.olap.provider.api.spi.HierarchyRef;
import org.eclipse.daanse.olap.provider.api.spi.MemberRef;
import org.eclipse.daanse.olap.provider.api.spi.MemberSource;
import org.eclipse.daanse.olap.provider.api.spi.MemberSpec;
import org.eclipse.daanse.olap.provider.api.spi.QueryContext;
import org.eclipse.daanse.olap.runtime.RuntimeMember;
import org.eclipse.daanse.olap.testkit.world.MdxAssert;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;

/**
 * The runtime elements the provider binds: levels and their cardinality, member names, captions and keys,
 * the cube's measures and hierarchies, properties, and what a member refuses.
 *
 * <pre>
 * Geo (All Geo) > State > City (not unique)     US-IL: Springfield, Chicago   US-MO: Springfield
 * </pre>
 */
class RuntimeElementsTest {

    static final CatalogDef GEO = Olap.catalog("Geo")
            .cube("Sales", c -> c
                    .dimension("Geo", d -> d.caption("Places").hierarchy(h -> h.allMember("All Geo").level("State").level("City")))
                    .dimension("Time", d -> d.hierarchy(h -> h.allMember("All Time").level("Year", l -> l.uniqueMembers()).level("Month")))
                    .measure("Amount")
                    .calculatedMember("Twice", "[Measures].[Amount] * 2", m -> m.solveOrder(3))
                    .drillThrough("Plain", false, "[Geo].[Geo].[City]")
                    .drillThrough("Main", true, "[Geo].[Geo].[State]")
                    .drillThrough("Other", false, "[Measures].[Amount]"))   // the model allows one default only
            .build();

    static World geo() {
        return World.of(GEO, store -> store
                .fact("Sales").at("Geo", "IL", "Springfield").at("Time", 2023, 1).value("Amount", 1).add()
                .fact("Sales").at("Geo", "IL", "Chicago").at("Time", 2023, 2).value("Amount", 2).add()
                .fact("Sales").at("Geo", "MO", "Springfield").at("Time", 2024, 1).value("Amount", 4).add());
    }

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

    static Level level(World world, String uniqueName) {
        return (Level) world.reader().lookupCompound(world.cube("Sales"), Util.parseIdentifier(uniqueName), true,
                DataType.LEVEL);
    }

    // ---- 001 cardinality of a level that is not unique -------------------------------------------------------

    @Test
    void aLevelThatIsNotUniqueCountsTheCombinationsWithItsAncestors() {
        for (boolean sourceCounts : List.of(true, false)) {
            World made = geo();
            try (World world = sourceCounts ? made : made.membersThrough(RootsAndChildren::new)) {
                assertThat(world.reader().getLevelCardinality(level(world, "[Geo].[Geo].[City]"), false, true))
                        .as(sourceCounts ? "the source counts" : "the runtime counts").isEqualTo(3);
                assertThat(world.reader().getLevelCardinality(level(world, "[Geo].[Geo].[(All)]"), false, true)).isEqualTo(1);
            }
        }
    }

    // ---- 002 captions --------------------------------------------------------------------------------------

    @Test
    void aMemberShowsTheCaptionOfItsSourceAndAHierarchyThatOfItsDimension() {
        CatalogDef catalog = Olap.catalog("Cap")
                .cube("Sales", c -> c.dimension("Item", d -> d.caption("Goods").hierarchy(h -> h.noAllMember().level("Item", l -> l.ordered())))
                        .measure("Amount"))
                .build();
        try (World world = World.of(catalog, store -> {
            store.members("Item").addPath(MemberSpec.of("b").caption("Bee").orderKey(2)).addPath(MemberSpec.of("a").caption("Ay").orderKey(3))
                    .addPath(MemberSpec.of("c").caption("See").orderKey(1));
            store.fact("Sales").at("Item", "a").value("Amount", 1).add();
        })) {
            var result = world.run("SELECT {[Measures].[Amount]} ON 0, Hierarchize({[Item].[Item].[a], [Item].[Item].[b], [Item].[Item].[c]}) ON 1 FROM [Sales]");
            assertThatMdx(result).rows().hasNames("c", "b", "a");
            assertThatMdx(result).rows().position(0).member("Item").hasCaption("See");
            Hierarchy item = world.cube("Sales").getHierarchies().stream().filter(h -> h.getName().equals("Item")).findFirst().orElseThrow();
            // without a caption of its own the hierarchy shows its name, as Mondrian does
            assertThat(item.getCaption()).isEqualTo("Item");
        }
    }

    // ---- 003 name other than key ---------------------------------------------------------------------------

    @Test
    void membersNamedOtherThanTheirKeyKeepTheKeyOrderAndAnEmptyCell() {
        CatalogDef catalog = Olap.catalog("Names")
                .cube("Sales", c -> c.dimension("Day", d -> d.hierarchy(h -> h.allMember("All Day").level("Day"))).measure("Amount"))
                .build();
        try (World world = World.of(catalog, store -> {
            store.members("Day").addPath(MemberSpec.of(1, "2024-03-15")).addPath(MemberSpec.of(2, "2024-01-02")).addPath(MemberSpec.of(3, "2024-02-20"));
            store.fact("Sales").at("Day", 1).value("Amount", 5).add().fact("Sales").at("Day", 3).value("Amount", 7).add();
        })) {
            var result = world.run("SELECT {[Measures].[Amount]} ON 0, [Day].[Day].[Day].Members ON 1 FROM [Sales]");
            assertThatMdx(result).rows().hasNames("2024-03-15", "2024-01-02", "2024-02-20");
            assertThatMdx(result).cell(on("Day", "2024-01-02"), on("Measures", "Amount")).isEmpty();
            assertThatMdx(world.run("SELECT {[Measures].[Amount]} ON 0 FROM [Sales] WHERE [Day].[Day].[2024-02-20]"))
                    .cell(on("Measures", "Amount")).hasValue(7);
        }
    }

    // ---- 004 a truth-value level ----------------------------------------------------------------------------

    @Test
    void aTruthValueLevelNamesItsMembersFalseAndTrue() {
        CatalogDef catalog = Olap.catalog("Flags")
                .cube("Sales", c -> c.dimension("Paid", d -> d.hierarchy(h -> h.allMember("All Paid").level("Paid", l -> l.keyKind(ValueKind.BOOLEAN))))
                        .measure("Amount"))
                .build();
        try (World world = World.of(catalog, store -> store
                .fact("Sales").at("Paid", 0).value("Amount", 2).add()
                .fact("Sales").at("Paid", 1).value("Amount", 8).add())) {
            assertThatMdx(world.run("SELECT {[Measures].[Amount]} ON 0, [Paid].[Paid].[Paid].Members ON 1 FROM [Sales]"))
                    .rows().hasNames("false", "true");
            assertThatMdx(world.run("SELECT {[Measures].[Amount]} ON 0 FROM [Sales] WHERE [Paid].[Paid].[true]"))
                    .cell(on("Measures", "Amount")).hasValue(8);
        }
    }

    // ---- 005 keys that repeat under several parents ---------------------------------------------------------

    @Test
    void aKeyThatRepeatsUnderSeveralParentsIsAMemberOfEachParent() {
        try (World world = geo()) {
            var months = world.run("SELECT {[Measures].[Amount]} ON 0, [Time].[Time].[Month].Members ON 1 FROM [Sales]");
            assertThatMdx(months).rows().hasUniqueNames("[Time].[Time].[2023].[1]", "[Time].[Time].[2023].[2]", "[Time].[Time].[2024].[1]");
            assertThatMdx(months).cell(on("Time", "[Time].[Time].[2024].[1]"), on("Measures", "Amount")).hasValue(4);
            assertThatMdx(world.run("SELECT {[Measures].[Amount]} ON 0 FROM [Sales] WHERE [Time].[Time].[Year].[2024]"))
                    .cell(on("Measures", "Amount")).hasValue(4);
            assertThat(level(world, "[Time].[Time].[Year]").isUnique()).isTrue();
            assertThat(level(world, "[Time].[Time].[Month]").isUnique()).isFalse();
        }
    }

    // ---- 006 the cube ----------------------------------------------------------------------------------------

    @Test
    void theCubeListsMeasuresFirstAndRefusesWhatItCannotDo() {
        try (World world = geo()) {
            Cube sales = world.cube("Sales");
            assertThat(sales.getDimensions().get(0).isMeasures()).isTrue();
            List<? extends Hierarchy> hierarchies = sales.getHierarchies();
            for (int i = 0; i < hierarchies.size(); i++) {
                assertThat(hierarchies.get(i).getOrdinalInCube()).as(hierarchies.get(i).getUniqueName()).isEqualTo(i);
            }
            assertThat(sales.getMeasures().stream().map(Member::getName).toList()).startsWith("Amount");
            assertThat(String.valueOf(sales.getMeasures().get(0).getPropertyValue(StandardProperty.AGGREGATION_TYPE.getName()))).containsIgnoringCase("sum");
            assertThat(sales.getDefaultDrillThroughAction().getName()).isEqualTo("Main");
            MdxAssert.that(world, "SELECT {[Measures].[Amount]} ON 0, {Ytd()} ON 1 FROM [Sales]").fails().withMessageContaining("Ytd");
            assertThatThrownBy(() -> sales.commit(List.of(), "me")).hasMessageContaining("commit");
        }
    }

    /**
     * A caption derived from the name -- name plus a suffix, Mondrian's captionColumn expression, SSAS's NameColumn --
     * is the level's member formatter here; it holds on the axis of a hierarchy without an all member as well.
     */
    @Test
    void aCaptionDerivedFromTheNameStandsOnTheAxisWithoutAnAllMemberToo() {
        CatalogDef catalog = Olap.catalog("Cap")
                .cube("Sales", c -> c.dimension("Size", d -> d.hierarchy(h -> h.noAllMember()
                        .level("Size", l -> l.memberFormatter(name -> name + " cm")))).measure("Amount"))
                .build();
        try (World world = World.of(catalog, store -> store
                .fact("Sales").at("Size", "10").value("Amount", 1).add()
                .fact("Sales").at("Size", "20").value("Amount", 2).add())) {
            var result = world.run("SELECT {[Measures].[Amount]} ON 0, [Size].[Size].[Size].Members ON 1 FROM [Sales]");
            assertThatMdx(result).rows().hasNames("10", "20");
            assertThatMdx(result).rows().position(0).member("Size").hasCaption("10 cm");
            assertThatMdx(result).rows().position(1).member("Size").hasCaption("20 cm");
        }
    }

    // ---- 007 dimensions and hierarchies ----------------------------------------------------------------------

    @Test
    void twoHierarchiesOfADimensionAndTheDefaultsOfAHierarchy() {
        CatalogDef catalog = Olap.catalog("Two")
                .dimension("Time", d -> d.hierarchy("Calendar", h -> h.allMember("All Calendar").level("Year"))
                        .hierarchy("Fiscal", h -> h.noAllMember().level("FYear").defaultMember("[Time].[Fiscal].[F24]")))
                .cube("Sales", c -> c.dimension("Time").measure("Amount"))
                .cube("Plan", c -> c.dimension("Time").measure("Budget"))
                .build();
        try (World world = World.of(catalog, store -> store
                .fact("Sales").atHierarchy("Time", "Calendar", 2024).atHierarchy("Time", "Fiscal", "F23").value("Amount", 1).add()
                .fact("Sales").atHierarchy("Time", "Calendar", 2024).atHierarchy("Time", "Fiscal", "F24").value("Amount", 2).add()
                .fact("Plan").atHierarchy("Time", "Calendar", 2024).atHierarchy("Time", "Fiscal", "F24").value("Budget", 9).add())) {
            Dimension time = world.cube("Sales").getDimensions().stream().filter(d -> d.getName().equals("Time")).findFirst().orElseThrow();
            assertThat(time.getHierarchies().stream().map(Hierarchy::getUniqueName).toList()).containsExactly("[Time].[Calendar]", "[Time].[Fiscal]");
            assertThat(time.getHierarchy().getName()).isEqualTo("Calendar");
            assertThat(time.getHierarchies().get(1).getOrdinalInCube()).isEqualTo(time.getHierarchies().get(0).getOrdinalInCube() + 1);
            assertThat(time.getHierarchies().get(0).getDefaultMember().isAll()).isTrue();
            assertThat(time.getHierarchies().get(1).getDefaultMember().getName()).isEqualTo("F24");
            Member nothing = time.getHierarchies().get(0).getNullMember();
            assertThat(nothing.isNull()).isTrue();
            assertThat(time.getHierarchies().get(0).getNullMember()).isSameAs(nothing);
            Dimension inPlan = world.cube("Plan").getDimensions().stream().filter(d -> d.getName().equals("Time")).findFirst().orElseThrow();
            assertThat(inPlan).isNotSameAs(time);
            assertThat(inPlan.getCube().getName()).isEqualTo("Plan");
            assertThat(time.getCube().getName()).isEqualTo("Sales");
        }
    }

    // ---- 008 properties of a member ---------------------------------------------------------------------------

    @Test
    void aMemberAnswersTheStandardPropertiesAndHonoursMatchCase() {
        try (World world = geo()) {
            Member chicago = world.member("[Geo].[Geo].[IL].[Chicago]");
            assertThat(chicago.getPropertyValue("MEMBER_UNIQUE_NAME")).isEqualTo("[Geo].[Geo].[IL].[Chicago]");
            assertThat(chicago.getPropertyValue("CAPTION")).isEqualTo("Chicago");
            assertThat(chicago.getPropertyValue("LEVEL_NUMBER")).isEqualTo(2);
            assertThat(chicago.getPropertyValue("PARENT_UNIQUE_NAME")).isEqualTo("[Geo].[Geo].[IL]");
            assertThat(chicago.getPropertyValue("LEVEL_UNIQUE_NAME")).isEqualTo("[Geo].[Geo].[City]");
            assertThat(world.member("[Geo].[Geo].[IL]").getPropertyValue("CHILDREN_CARDINALITY")).isEqualTo(2);
            assertThat(chicago.getPropertyValue("level_unique_name", true)).as("matchCase").isNull();
            assertThat(chicago.getPropertyValue("level_unique_name", false)).isEqualTo("[Geo].[Geo].[City]");
        }
    }

    // ---- 009 building and comparing members --------------------------------------------------------------------

    @Test
    void membersComparePathsAndRefuseWhatTheyCannotBe() {
        try (World world = geo()) {
            Member chicago = world.member("[Geo].[Geo].[IL].[Chicago]");
            assertThat(chicago.getUniqueName()).doesNotContain("All Geo");
            assertThat(((RuntimeMember) chicago).keyPath()).containsExactly("IL", "Chicago");
            Member springfield = world.member("[Geo].[Geo].[IL].[Springfield]");
            assertThat(chicago.compareTo(springfield)).isNegative();
            Member twice = world.reader().getCalculatedMembers(world.cube("Sales").getHierarchies().get(0)).stream()
                    .filter(m -> m.getName().equals("Twice")).findFirst().orElseThrow();
            assertThat(twice.getSolveOrder()).isEqualTo(3);
            // a stored member has no solve order: -1, as Mondrian answers
            assertThat(chicago.getSolveOrder()).isEqualTo(-1);
            assertThatThrownBy(() -> chicago.setName("Chi")).hasMessageContaining("setName");
            if (chicago instanceof ParentChildMember pc) {
                assertThatThrownBy(() -> pc.createPseudoLeafMember(chicago, "x")).hasMessageContaining("parent as a");
            }
        }
    }
}
