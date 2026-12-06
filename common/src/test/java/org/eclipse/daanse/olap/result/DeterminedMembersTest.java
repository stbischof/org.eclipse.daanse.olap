/*
 * Copyright (c) 2025 Contributors to the Eclipse Foundation.
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 *
 * Contributors:
 *   SmartCity Jena - initial
 *   Stefan Bischof (bipolis.org) - initial
 */
package org.eclipse.daanse.olap.result;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.eclipse.daanse.olap.api.catalog.CatalogReader;
import org.eclipse.daanse.olap.api.element.Dimension;
import org.eclipse.daanse.olap.api.element.Hierarchy;
import org.eclipse.daanse.olap.api.element.Level;
import org.eclipse.daanse.olap.api.element.Member;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * The members a slicer's members determine, read off the hierarchies of a store dimension: a geography of country
 * and city, and a hierarchy each for the country, the city and a format no other hierarchy holds.
 */
class DeterminedMembersTest {

    private final CatalogReader reader = mock(CatalogReader.class);

    private final Dimension store = mock(Dimension.class);

    private final Map<String, Hierarchy> hierarchies = new LinkedHashMap<>();

    private final Map<String, Member> members = new LinkedHashMap<>();

    @BeforeEach
    void build() {
        hierarchy("Geography", "Country", "City");
        hierarchy("Country", "Country");
        hierarchy("City", "City");
        hierarchy("Format", "Format");
        when(reader.getDimensionHierarchies(store)).thenReturn(List.copyOf(hierarchies.values()));
        String[][] stores = { { "Germany", "Berlin" }, { "Germany", "Jena" }, { "France", "Lyon" } };
        for (String[] shop : stores) {
            Member country = member("Geography", "Country", shop[0], null);
            member("Geography", "City", shop[1], country);
            member("Country", "Country", shop[0], null);
            member("City", "City", shop[1], null);
        }
        member("Format", "Format", "Kiosk", null);
        // worked out before stubbing: Mockito does not let a stub be made while another mock is asked
        for (Hierarchy hierarchy : hierarchies.values()) {
            for (Level level : reader.getHierarchyLevels(hierarchy)) {
                List<Member> at = membersAt(level);
                when(reader.getLevelMembers(level, false)).thenReturn(at);
            }
        }
        for (Member member : members.values()) {
            List<Member> children = members.values().stream().filter(child -> child.getParentMember() == member)
                    .toList();
            when(reader.getMemberChildren(member)).thenReturn(children);
        }
    }

    private void hierarchy(String name, String... levelNames) {
        Hierarchy hierarchy = mock(Hierarchy.class);
        when(hierarchy.getDimension()).thenReturn(store);
        when(hierarchy.getUniqueName()).thenReturn("[Store].[" + name + "]");
        List<Level> levels = new ArrayList<>();
        Level all = mock(Level.class);
        when(all.isAll()).thenReturn(true);
        levels.add(all);
        for (String levelName : levelNames) {
            Level level = mock(Level.class);
            when(level.getName()).thenReturn(levelName);
            when(level.getHierarchy()).thenReturn(hierarchy);
            levels.add(level);
        }
        when(reader.getHierarchyLevels(hierarchy)).thenReturn(levels);
        hierarchies.put(name, hierarchy);
    }

    private Member member(String hierarchyName, String levelName, String name, Member parent) {
        String key = hierarchyName + "/" + (parent == null ? "" : parent.getName() + "/") + name;
        Member known = members.get(key);
        if (known != null) {
            return known;
        }
        Hierarchy hierarchy = hierarchies.get(hierarchyName);
        Level level = reader.getHierarchyLevels(hierarchy).stream().filter(l -> levelName.equals(l.getName()))
                .findFirst().orElseThrow();
        Member member = mock(Member.class);
        when(member.getName()).thenReturn(name);
        when(member.getLevel()).thenReturn(level);
        when(member.getHierarchy()).thenReturn(hierarchy);
        when(member.getParentMember()).thenReturn(parent);
        members.put(key, member);
        return member;
    }

    private List<Member> membersAt(Level level) {
        return members.values().stream().filter(member -> member.getLevel() == level).toList();
    }

    private Member named(String key) {
        return members.get(key);
    }

    @Test
    void aCityDeterminesItsCountry() {
        DeterminedMembers determined = new DeterminedMembers(reader, List.of(named("City/Jena")));

        assertThat(determined.of(hierarchies.get("Country"))).contains(named("Country/Germany"));
    }

    @Test
    void aCityDeterminesItsPlaceInTheGeography() {
        DeterminedMembers determined = new DeterminedMembers(reader, List.of(named("City/Jena")));

        assertThat(determined.of(hierarchies.get("Geography"))).contains(named("Geography/Germany/Jena"));
    }

    @Test
    void aCountryDeterminesNoCity() {
        DeterminedMembers determined = new DeterminedMembers(reader, List.of(named("Country/Germany")));

        assertThat(determined.of(hierarchies.get("City"))).isEmpty();
        assertThat(determined.of(hierarchies.get("Geography"))).contains(named("Geography/Germany"));
    }

    @Test
    void aHierarchyThatHoldsNoNamedLevelStays() {
        DeterminedMembers determined = new DeterminedMembers(reader, List.of(named("City/Jena")));

        assertThat(determined.of(hierarchies.get("Format"))).isEmpty();
    }

    @Test
    void aCalculatedMemberDeterminesNothing() {
        Member calculated = named("City/Lyon");
        when(calculated.isCalculated()).thenReturn(true);

        assertThat(new DeterminedMembers(reader, List.of(calculated)).of(hierarchies.get("Country"))).isEmpty();
    }

    @Test
    void aMemberOfAnotherDimensionDeterminesNothing() {
        Member elsewhere = mock(Member.class);
        Hierarchy other = mock(Hierarchy.class);
        when(other.getDimension()).thenReturn(mock(Dimension.class));
        when(elsewhere.getHierarchy()).thenReturn(other);
        when(elsewhere.getName()).thenReturn("Jena");

        assertThat(new DeterminedMembers(reader, List.of(elsewhere)).of(hierarchies.get("Country"))).isEmpty();
    }
}
