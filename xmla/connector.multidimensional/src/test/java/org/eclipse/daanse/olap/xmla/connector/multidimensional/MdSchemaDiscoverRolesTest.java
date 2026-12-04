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
 *   SmartCity Jena - initial
 *   Stefan Bischof (bipolis.org) - initial
 */
package org.eclipse.daanse.olap.xmla.connector.multidimensional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;
import java.util.Set;

import org.eclipse.daanse.olap.api.access.Role;
import org.eclipse.daanse.olap.api.catalog.CatalogReader;
import org.eclipse.daanse.olap.api.connection.Connection;
import org.eclipse.daanse.olap.api.element.Catalog;
import org.eclipse.daanse.olap.api.element.Cube;
import org.eclipse.daanse.olap.api.element.Dimension;
import org.eclipse.daanse.olap.api.element.DimensionType;
import org.eclipse.daanse.olap.api.element.Hierarchy;
import org.eclipse.daanse.olap.api.element.KPI;
import org.eclipse.daanse.olap.api.element.Level;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.xmla.connector.ContextListSupplyer;
import org.eclipse.daanse.xmla.api.RestrictionValues;
import org.eclipse.daanse.xmla.api.XmlaRequest;
import org.eclipse.daanse.xmla.model.rowset.multidimensional.MdschemaKpisRow;
import org.eclipse.daanse.xmla.model.rowset.multidimensional.MdschemaMeasuregroupsRow;
import org.eclipse.daanse.xmla.model.rowset.multidimensional.MdschemaMeasuresRow;
import org.eclipse.daanse.xmla.model.rowset.multidimensional.MdschemaMembersRow;
import org.eclipse.daanse.xmla.model.xmla.Discover;
import org.eclipse.daanse.xmla.model.xmla.RestrictionEntry;
import org.eclipse.daanse.xmla.model.xmla.XmlaFactory;
import org.eclipse.emf.ecore.EObject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

/**
 * A cube the caller's role may not see is not there for the rowsets about it:
 * no rows, and no error from asking for what the role cannot read.
 * <p>
 * The catalog element lists every cube whatever the role; the connection's
 * reader lists the ones the role may see, and it refuses the members of a
 * hierarchy the role has no access to, as the engine does.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class MdSchemaDiscoverRolesTest {

    @Mock
    private ContextListSupplyer contexts;
    @Mock
    private Connection connection;
    @Mock
    private CatalogReader reader;
    @Mock
    private Role role;
    @Mock
    private Catalog catalog;
    @Mock
    private Cube cube;
    @Mock
    private Dimension measures;
    @Mock
    private Hierarchy measuresHierarchy;
    @Mock
    private Level measuresLevel;
    @Mock
    private Member measure;
    @Mock
    private KPI kpi;
    @Mock
    private Dimension region;
    @Mock
    private Hierarchy regionHierarchy;
    @Mock
    private Level city;
    @Mock
    private Member berlin;

    private final XmlaRequest caller = new XmlaRequest(() -> "someone", Set.of("Reader"), Map.of(),
            "http://localhost/xmla", "127.0.0.1");

    private static final Map<String, String> BERLIN = Map.of("MEMBER_UNIQUE_NAME", "[Region].[Region].[Berlin]");

    private static final Map<String, String> BERLIN_ON_ITS_LEVEL = Map.of("MEMBER_UNIQUE_NAME",
            "[Region].[Region].[Berlin]", "LEVEL_UNIQUE_NAME", "[Region].[Region].[City]");

    private MdSchemaDiscover discover;

    @BeforeEach
    void setUp() {
        when(contexts.get(caller)).thenReturn(List.of(catalog));
        when(contexts.getConnection(any(), any())).thenReturn(connection);
        when(connection.getCatalogReader()).thenReturn(reader);
        when(reader.getRole()).thenReturn(role);
        when(catalog.getName()).thenReturn("Sales");
        // The element knows nothing of roles.
        when(catalog.getCubes()).thenAnswer(invocation -> List.of(cube));

        when(cube.getName()).thenReturn("Budget");
        when(cube.getDimensions()).thenAnswer(invocation -> List.of(measures));
        when(cube.getKPIs()).thenAnswer(invocation -> List.of(kpi));
        when(measures.getDimensionType()).thenReturn(DimensionType.MEASURES_DIMENSION);
        when(measures.getHierarchies()).thenAnswer(invocation -> List.of(measuresHierarchy));
        when(measures.getUniqueName()).thenReturn("[Measures]");
        when(measuresHierarchy.getUniqueName()).thenReturn("[Measures]");
        when(measuresHierarchy.getLevels()).thenAnswer(invocation -> List.of(measuresLevel));
        when(measuresLevel.getUniqueName()).thenReturn("[Measures].[MeasuresLevel]");
        when(measure.getName()).thenReturn("Amount");
        when(measure.getUniqueName()).thenReturn("[Measures].[Amount]");
        when(kpi.getName()).thenReturn("Margin");

        when(region.getUniqueName()).thenReturn("[Region]");
        when(region.getHierarchies()).thenAnswer(invocation -> List.of(regionHierarchy));
        when(regionHierarchy.getUniqueName()).thenReturn("[Region].[Region]");
        when(regionHierarchy.getDimension()).thenReturn(region);
        when(regionHierarchy.getLevels()).thenAnswer(invocation -> List.of(city));
        when(city.getUniqueName()).thenReturn("[Region].[Region].[City]");
        when(city.getHierarchy()).thenReturn(regionHierarchy);
        when(berlin.getLevel()).thenReturn(city);
        when(berlin.getName()).thenReturn("Berlin");
        when(berlin.getUniqueName()).thenReturn("[Region].[Region].[Berlin]");
        // The cube itself reads every member, whatever the role.
        when(cube.getLevelMembers(city, true)).thenAnswer(invocation -> List.of(berlin));

        discover = new MdSchemaDiscover(contexts, List.of());
    }

    /** What the engine answers a role without access to the cube. */
    private void roleWithoutTheCube() {
        when(reader.getCubes()).thenAnswer(invocation -> List.of());
        when(role.canAccess(any())).thenReturn(false);
        when(reader.getLevelMembers(any(Level.class), anyBoolean()))
                .thenThrow(new IllegalStateException("Illegal access to members of hierarchy [Measures]"));
    }

    private void roleWithTheCube() {
        when(reader.getCubes()).thenAnswer(invocation -> List.of(cube));
        when(role.canAccess(any())).thenReturn(true);
        when(reader.getLevelMembers(measuresLevel, true)).thenAnswer(invocation -> List.of(measure));
    }

    private static RestrictionValues noRestrictions() {
        return new RestrictionValues(XmlaFactory.eINSTANCE.createDiscover());
    }

    private static RestrictionValues restrictedTo(Map<String, String> restrictions) {
        Discover request = XmlaFactory.eINSTANCE.createDiscover();
        request.setRestrictions(XmlaFactory.eINSTANCE.createRestrictions());
        restrictions.forEach((name, value) -> {
            RestrictionEntry entry = XmlaFactory.eINSTANCE.createRestrictionEntry();
            entry.setName(name);
            entry.setValue(value);
            request.getRestrictions().getRestrictionList().add(entry);
        });
        return new RestrictionValues(request);
    }

    /** A cube the role sees, with the region hierarchy as the role's reader lists it. */
    private void regionAsTheRoleSeesIt(List<Hierarchy> hierarchies, List<Member> cities) {
        when(reader.getCubes()).thenAnswer(invocation -> List.of(cube));
        when(reader.getCubeDimensions(cube)).thenAnswer(invocation -> List.of(region));
        when(reader.getDimensionHierarchies(region)).thenAnswer(invocation -> hierarchies);
        when(reader.getLevelMembers(city, true)).thenAnswer(invocation -> cities);
        when(cube.getDimensions()).thenAnswer(invocation -> List.of(measures, region));
    }

    @Test
    void measuresOfACubeTheRoleCannotSeeAreNoRows() {
        roleWithoutTheCube();

        assertThat(discover.measures(noRestrictions(), caller)).isEmpty();
    }

    @Test
    void measuresOfACubeTheRoleCanSeeAreItsRows() {
        roleWithTheCube();

        List<EObject> rows = discover.measures(noRestrictions(), caller);

        assertThat(rows).singleElement().isInstanceOfSatisfying(MdschemaMeasuresRow.class,
                row -> assertThat(row.getMeasureUniqueName()).isEqualTo("[Measures].[Amount]"));
    }

    /**
     * The cube is visible, its measures are not: the engine would refuse the
     * members, so they are not asked for.
     */
    @Test
    void measuresTheRoleHasNoAccessToInAVisibleCubeAreNoRows() {
        roleWithoutTheCube();
        when(reader.getCubes()).thenAnswer(invocation -> List.of(cube));

        assertThat(discover.measures(noRestrictions(), caller)).isEmpty();
    }

    @Test
    void measureGroupsOfACubeTheRoleCannotSeeAreNoRows() {
        roleWithoutTheCube();

        assertThat(discover.measureGroups(noRestrictions(), caller)).isEmpty();
    }

    @Test
    void measureGroupsOfACubeTheRoleCanSeeAreItsRows() {
        roleWithTheCube();

        assertThat(discover.measureGroups(noRestrictions(), caller)).singleElement().isInstanceOfSatisfying(
                MdschemaMeasuregroupsRow.class, row -> assertThat(row.getCubeName()).isEqualTo("Budget"));
    }

    @Test
    void kpisOfACubeTheRoleCannotSeeAreNoRows() {
        roleWithoutTheCube();

        assertThat(discover.kpis(noRestrictions(), caller)).isEmpty();
    }

    @Test
    void kpisOfACubeTheRoleCanSeeAreItsRows() {
        roleWithTheCube();

        assertThat(discover.kpis(noRestrictions(), caller)).singleElement().isInstanceOfSatisfying(
                MdschemaKpisRow.class, row -> assertThat(row.getKpiName()).isEqualTo("Margin"));
    }

    @Test
    void aMemberTheRoleMaySeeIsListed() {
        regionAsTheRoleSeesIt(List.of(regionHierarchy), List.of(berlin));

        for (Map<String, String> restrictions : List.of(BERLIN, BERLIN_ON_ITS_LEVEL)) {
            assertThat(discover.members(restrictedTo(restrictions), caller)).as("restricted by %s", restrictions)
                    .singleElement().isInstanceOfSatisfying(MdschemaMembersRow.class, row -> {
                        assertThat(row.getMemberUniqueName()).isEqualTo("[Region].[Region].[Berlin]");
                        assertThat(row.getHierarchyUniqueName()).isEqualTo("[Region].[Region]");
                    });
        }
    }

    /** A member grant leaves the member out of what the role's reader lists. */
    @Test
    void aMemberHiddenByTheRoleIsNotListed() {
        regionAsTheRoleSeesIt(List.of(regionHierarchy), List.of());

        assertThat(discover.members(restrictedTo(BERLIN), caller)).isEmpty();
        assertThat(discover.members(restrictedTo(BERLIN_ON_ITS_LEVEL), caller)).isEmpty();
    }

    /**
     * The engine refuses the members of a hierarchy the role has no access to, so
     * the hierarchy is not walked at all.
     */
    @Test
    void aHierarchyWithoutAccessGivesNoRowsAndNoError() {
        regionAsTheRoleSeesIt(List.of(), List.of());
        when(reader.getLevelMembers(city, true))
                .thenThrow(new IllegalStateException("Illegal access to members of hierarchy [Region]"));

        assertThat(discover.members(restrictedTo(BERLIN), caller)).isEmpty();
        assertThat(discover.members(restrictedTo(BERLIN_ON_ITS_LEVEL), caller)).isEmpty();
    }
}
