/*
 * Copyright (c) 2026 Contributors to the Eclipse Foundation.
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 */
package org.eclipse.daanse.olap.testkit.core;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.eclipse.daanse.olap.api.element.DimensionType;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.element.Member.MemberType;
import org.junit.jupiter.api.Test;

class FakeHierarchyTest {

    private final FakeHierarchy geo = Fake.hierarchy("Geo").withAll()
            .level("Country").members("DE", "FR")
            .level("City").children("DE", "Berlin", "Hamburg").children("FR", "Paris")
            .calculated("Europe")
            .build();

    @Test
    void uniqueNamesNameDimensionHierarchyAndThePathBelowTheAllMember() {
        assertThat(geo.getDimension().getUniqueName()).isEqualTo("[Geo]");
        assertThat(geo.getUniqueName()).isEqualTo("[Geo].[Geo]");
        assertThat(geo.level("City").getUniqueName()).isEqualTo("[Geo].[Geo].[City]");
        assertThat(geo.getAllMember().getUniqueName()).isEqualTo("[Geo].[Geo].[All Geo]");
        assertThat(geo.member("DE").getUniqueName()).isEqualTo("[Geo].[Geo].[DE]");
        assertThat(geo.member("DE", "Berlin").getUniqueName()).isEqualTo("[Geo].[Geo].[DE].[Berlin]");
        assertThat(geo.calculated("Europe").getUniqueName()).isEqualTo("[Geo].[Geo].[Europe]");
    }

    @Test
    void membersKnowParentChildrenLevelAndDepth() {
        FakeMember berlin = geo.member("DE", "Berlin");

        assertThat(berlin.getParentMember()).isSameAs(geo.member("DE"));
        assertThat(geo.member("DE").getParentMember()).isSameAs(geo.getAllMember());
        assertThat(geo.member("DE").children()).extracting(Member::getName).containsExactly("Berlin", "Hamburg");
        assertThat(berlin.getLevel()).isSameAs(geo.level("City"));
        assertThat(berlin.getDepth()).isEqualTo(2);
        assertThat(berlin.getAncestorMembers()).containsExactly(geo.member("DE"), geo.getAllMember());
        assertThat(berlin.isChildOrEqualTo(geo.member("DE"))).isTrue();
        assertThat(berlin.isChildOrEqualTo(geo.member("FR"))).isFalse();
        assertThat(geo.member("DE").isOnSameHierarchyChain(berlin)).isTrue();
    }

    @Test
    void levelsHoldTheirMembersInHierarchicalOrderAndMembersAreNumberedThatWay() {
        assertThat(geo.getLevels()).extracting(l -> l.getName()).containsExactly("(All)", "Country", "City");
        assertThat(geo.level("City").getMembers()).extracting(Member::getName)
                .containsExactly("Berlin", "Hamburg", "Paris");
        assertThat(geo.members()).extracting(Member::getOrdinal).containsExactly(0, 1, 2, 3, 4, 5);
        assertThat(geo.level("City").getParentLevel()).isSameAs(geo.level("Country"));
        assertThat(geo.level("City").getChildLevel()).isNull();
        assertThat(geo.getLevels().get(0).isAll()).isTrue();
    }

    @Test
    void theAllMemberIsDefaultAndOnlyRoot() {
        assertThat(geo.hasAll()).isTrue();
        assertThat(geo.getAllMember().isAll()).isTrue();
        assertThat(geo.getDefaultMember()).isSameAs(geo.getAllMember());
        assertThat(geo.getRootMembers()).containsExactly(geo.getAllMember());
    }

    @Test
    void withoutAllTheFirstRootIsDefaultUnlessAnotherIsNamed() {
        FakeHierarchy year = Fake.hierarchy("Year").level("Year").members("2025", "2026").build();
        FakeHierarchy chosen = Fake.hierarchy("Year").level("Year").members("2025", "2026").defaultMember("2026")
                .build();

        assertThat(year.hasAll()).isFalse();
        assertThat(year.getAllMember()).isNull();
        assertThat(year.getDefaultMember()).isSameAs(year.member("2025"));
        assertThat(chosen.getDefaultMember()).isSameAs(chosen.member("2026"));
    }

    @Test
    void theCalculatedMemberHangsBelowAllButNotInItsLevel() {
        FakeMember europe = geo.calculated("Europe");

        assertThat(europe.isCalculated()).isTrue();
        assertThat(europe.getMemberType()).isEqualTo(MemberType.FORMULA);
        assertThat(europe.getParentMember()).isSameAs(geo.getAllMember());
        assertThat(europe.getLevel()).isSameAs(geo.level("Country"));
        assertThat(geo.level("Country").getMembers()).doesNotContain(europe);
        assertThatThrownBy(europe::getExpression).isInstanceOf(UnsupportedOperationException.class)
                .hasMessageContaining("Member.getExpression");
    }

    @Test
    void theNullMemberSitsOnTheTopLevelWithoutParent() {
        Member nullMember = geo.getNullMember();

        assertThat(nullMember.isNull()).isTrue();
        assertThat(nullMember.getParentMember()).isNull();
        assertThat(nullMember.getLevel()).isSameAs(geo.getLevels().get(0));
        assertThat(geo.members()).doesNotContain(nullMember);
    }

    @Test
    void measuresFormTheMeasuresDimension() {
        FakeHierarchy measures = Fake.measures("Amount", "Count");

        assertThat(measures.getUniqueName()).isEqualTo("[Measures]");
        assertThat(measures.member("Amount").getUniqueName()).isEqualTo("[Measures].[Amount]");
        assertThat(measures.member("Amount").isMeasure()).isTrue();
        assertThat(measures.getDimension().isMeasures()).isTrue();
        assertThat(measures.getDimension().getDimensionType()).isEqualTo(DimensionType.MEASURES_DIMENSION);
    }

    @Test
    void aDimensionHoldsSeveralHierarchies() {
        FakeDimension time = Fake.dimension("Time").time()
                .hierarchy(Fake.hierarchy("Year").level("Year").members("2025"))
                .hierarchy(Fake.hierarchy("Week").withAll().level("Week").members("W1", "W2"))
                .build();

        assertThat(time.getHierarchies()).extracting(FakeHierarchy::getUniqueName)
                .containsExactly("[Time].[Year]", "[Time].[Week]");
        assertThat(time.hierarchy("Week").member("W2").getUniqueName()).isEqualTo("[Time].[Week].[W2]");
        assertThat(time.hierarchy("Week").getDimension()).isSameAs(time);
        assertThat(time.getDimensionType()).isEqualTo(DimensionType.TIME_DIMENSION);
    }

    @Test
    void aCubePutsMeasuresFirstAndFindsItsHierarchies() {
        FakeCube sales = Fake.cube("Sales").measures("Amount")
                .hierarchy(Fake.hierarchy("Geo").level("City").members("A", "B"))
                .dimension(Fake.dimension("Time").hierarchy(Fake.hierarchy("Year").level("Year").members("2025")))
                .build();

        assertThat(sales.getDimensions()).extracting(FakeDimension::getName)
                .containsExactly("Measures", "Geo", "Time");
        assertThat(sales.getMeasures()).containsExactly(sales.measure("Amount"));
        assertThat(sales.hierarchy("[Time].[Year]").getOrdinalInCube()).isEqualTo(2);
        assertThat(sales.hierarchy("Geo").getDimension().getCube()).isSameAs(sales);
        assertThat(sales.getLevelMembers(sales.hierarchy("Geo").level("City"), false)).extracting(Member::getName)
                .containsExactly("A", "B");
    }

    @Test
    void anUnknownPathNamesTheMembersThatExist() {
        assertThatThrownBy(() -> geo.member("DE", "Paris")).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("[DE, Paris]").hasMessageContaining("[Geo].[Geo].[FR].[Paris]");
    }

    @Test
    void membersBelowSeveralParentsNeedTheParentNamed() {
        HierarchyBuilder builder = Fake.hierarchy("Geo").level("Country").members("DE", "FR").level("City");

        assertThatThrownBy(() -> builder.members("Berlin")).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("[DE, FR]").hasMessageContaining("children(parent, names)");
        assertThatThrownBy(() -> builder.children("IT", "Rome")).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("no parent named IT");
    }

    @Test
    void whatAFakeCannotAnswerIsRefusedByName() {
        assertThatThrownBy(() -> geo.getDimension().getCatalog()).isInstanceOf(UnsupportedOperationException.class)
                .hasMessageContaining("Dimension.getCatalog");
        assertThatThrownBy(() -> geo.createMember(null, null, "X", null))
                .isInstanceOf(UnsupportedOperationException.class).hasMessageContaining("Hierarchy.createMember");
    }
}
