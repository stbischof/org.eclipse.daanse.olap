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

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.eclipse.daanse.olap.api.query.Segment;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.query.NameSegment;
import org.eclipse.daanse.olap.api.query.Quoting;
import org.junit.jupiter.api.Test;

class RecordingCatalogReaderTest {

    private record Name(String name) implements NameSegment {

        @Override
        public String getName() {
            return name;
        }

        @Override
        public Quoting getQuoting() {
            return Quoting.QUOTED;
        }

        @Override
        public List<NameSegment> getKeyParts() {
            return null;
        }

        @Override
        public boolean matches(String other) {
            return name.equals(other);
        }

        @Override
        public void toString(StringBuilder buf) {
            buf.append('[').append(name).append(']');
        }
    }

    private final FakeHierarchy geo = Fake.hierarchy("Geo").withAll()
            .level("Country").members("DE", "FR")
            .level("City").children("DE", "Berlin", "Hamburg").children("FR", "Paris")
            .calculated("Europe")
            .build();

    private final RecordingCatalogReader reader = RecordingCatalogReader.of(geo);

    private static List<Segment> path(String... names) {
        return new ArrayList<>(Arrays.stream(names).map(Name::new).toList());
    }

    @Test
    void answersNavigationFromTheFakeStructureAndRecordsEachCall() {
        assertThat(reader.getMemberChildren(geo.member("DE"))).extracting(Member::getName)
                .containsExactly("Berlin", "Hamburg");
        assertThat(reader.getMemberParent(geo.member("FR", "Paris"))).isSameAs(geo.member("FR"));
        assertThat(reader.isDrillable(geo.member("FR", "Paris"))).isFalse();

        assertThat(reader.calls()).containsExactly(
                "getMemberChildren([Geo].[Geo].[DE])",
                "getMemberParent([Geo].[Geo].[FR].[Paris])",
                "isDrillable([Geo].[Geo].[FR].[Paris])");
        assertThat(reader.callCount("getMemberChildren")).isEqualTo(1);
    }

    @Test
    void findsMembersByUniqueNameOrFailsWithTheCandidates() {
        assertThat(reader.getMemberByUniqueName(path("Geo", "Geo", "DE", "Hamburg"), true))
                .isSameAs(geo.member("DE", "Hamburg"));
        assertThat(reader.getMemberByUniqueName(path("Geo", "Geo", "IT"), false)).isNull();
        assertThatThrownBy(() -> reader.getMemberByUniqueName(path("Geo", "Geo", "IT"), true))
                .hasMessageContaining("[Geo].[Geo].[IT]").hasMessageContaining("[Geo].[Geo].[DE].[Berlin]");
    }

    @Test
    void levelMembersIncludeCalculatedOnlyWhenAsked() {
        assertThat(reader.getLevelMembers(geo.level("Country"), false)).extracting(Member::getName)
                .containsExactly("DE", "FR");
        assertThat(reader.getLevelMembers(geo.level("Country"), true)).extracting(Member::getName)
                .containsExactly("DE", "FR", "Europe");
        assertThat(reader.getCalculatedMember(path("Geo", "Geo", "Europe"))).isSameAs(geo.calculated("Europe"));
    }

    @Test
    void leadMembersStayOnTheirLevelAndEndInTheNullMember() {
        assertThat(reader.getLeadMember(geo.member("DE", "Berlin"), 2)).isSameAs(geo.member("FR", "Paris"));
        assertThat(reader.getLeadMember(geo.member("DE", "Berlin"), 3)).isSameAs(geo.getNullMember());
        assertThat(reader.compareMembersHierarchically(geo.member("DE", "Hamburg"), geo.member("FR"))).isNegative();
    }

    @Test
    void theContextIsRefusedUntilOneIsGiven() {
        assertThatThrownBy(reader::getContext).isInstanceOf(UnsupportedOperationException.class)
                .hasMessageContaining("CatalogReader.getContext");
        assertThat(reader.calls()).containsExactly("getContext()");
    }

    @Test
    void aCubeHandsOutOneReaderForEveryRole() {
        FakeCube sales = Fake.cube("Sales").measures("Amount")
                .hierarchy(Fake.hierarchy("Geo").level("City").members("A")).build();

        assertThat(sales.getCatalogReader(null)).isSameAs(sales.catalogReader());
        assertThat(sales.catalogReader().getCubes()).containsExactly(sales);
    }
}
