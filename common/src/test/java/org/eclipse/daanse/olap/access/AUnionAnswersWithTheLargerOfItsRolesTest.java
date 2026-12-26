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
package org.eclipse.daanse.olap.access;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;

import java.util.List;

import org.eclipse.daanse.olap.api.access.AccessCatalog;
import org.eclipse.daanse.olap.api.access.AccessCube;
import org.eclipse.daanse.olap.api.access.AccessDimension;
import org.eclipse.daanse.olap.api.access.AccessHierarchy;
import org.eclipse.daanse.olap.api.access.AccessMember;
import org.eclipse.daanse.olap.api.access.HierarchyAccess;
import org.eclipse.daanse.olap.api.access.Role;
import org.eclipse.daanse.olap.api.access.RollupPolicy;
import org.eclipse.daanse.olap.api.element.Catalog;
import org.eclipse.daanse.olap.api.element.Cube;
import org.eclipse.daanse.olap.api.element.Dimension;
import org.eclipse.daanse.olap.api.element.Hierarchy;
import org.eclipse.daanse.olap.api.element.Level;
import org.eclipse.daanse.olap.api.element.Member;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;

/**
 * A union of two roles answers with the larger of what its roles answer, in either order.
 *
 * <p>Access to a cube, a hierarchy or a member is the widest any role grants; whether an element may be
 * reached is the one or the other; and the rollup policy is the most generous, full before partial before
 * hidden. The order the roles are joined in changes none of it.
 */
class AUnionAnswersWithTheLargerOfItsRolesTest {

    private final Catalog catalog = mock(Catalog.class);
    private final Cube cube = mock(Cube.class);
    private final Dimension dimension = mock(Dimension.class);
    private final Hierarchy hierarchy = mock(Hierarchy.class);
    private final Level level = mock(Level.class);
    private final Member member = mock(Member.class);

    {
        // the union walks up from an element to what holds it, so every element knows its holder
        lenient().when(cube.getCatalog()).thenReturn(catalog);
        lenient().when(dimension.getCube()).thenReturn(cube);
        lenient().when(hierarchy.getDimension()).thenReturn(dimension);
        lenient().when(level.getHierarchy()).thenReturn(hierarchy);
        lenient().when(member.getHierarchy()).thenReturn(hierarchy);
        lenient().when(member.getLevel()).thenReturn(level);
    }

    private Role role(AccessCube onCube, AccessHierarchy onHierarchy, AccessMember onMember, RollupPolicy rollup, boolean reaches) {
        Role role = mock(Role.class);
        HierarchyAccess details = mock(HierarchyAccess.class);
        lenient().when(details.getRollupPolicy()).thenReturn(rollup);
        lenient().when(details.getAccess(member)).thenReturn(onMember);
        lenient().when(details.getTopLevelDepth()).thenReturn(0);
        lenient().when(details.getBottomLevelDepth()).thenReturn(Integer.MAX_VALUE);
        lenient().when(role.getAccess(cube)).thenReturn(onCube);
        lenient().when(role.getAccess(ArgumentMatchers.<Catalog>any()))
                .thenReturn(onCube == AccessCube.ALL ? AccessCatalog.ALL : AccessCatalog.CUSTOM);
        lenient().when(role.getAccess(ArgumentMatchers.<Dimension>any()))
                .thenReturn(onHierarchy == AccessHierarchy.ALL ? AccessDimension.ALL : AccessDimension.CUSTOM);
        lenient().when(role.getAccess(ArgumentMatchers.<Level>any())).thenReturn(onMember);
        lenient().when(role.getAccess(hierarchy)).thenReturn(onHierarchy);
        lenient().when(role.getAccess(member)).thenReturn(onMember);
        lenient().when(role.getAccessDetails(hierarchy)).thenReturn(details);
        lenient().when(role.canAccess(member)).thenReturn(reaches);
        return role;
    }

    private final Role wide = role(AccessCube.ALL, AccessHierarchy.ALL, AccessMember.ALL, RollupPolicy.FULL, true);
    private final Role narrow = role(AccessCube.CUSTOM, AccessHierarchy.CUSTOM, AccessMember.CUSTOM, RollupPolicy.HIDDEN, false);

    /** Access is the widest any role grants, whichever is named first. */
    @Test
    void accessIsTheWidestAnyRoleGrants() {
        for (Role union : List.of(RoleImpl.union(List.of(wide, narrow)), RoleImpl.union(List.of(narrow, wide)))) {
            assertThat(union.getAccess(cube)).isEqualTo(AccessCube.ALL);
            assertThat(union.getAccess(hierarchy)).isEqualTo(AccessHierarchy.ALL);
            assertThat(union.getAccess(member)).isEqualTo(AccessMember.ALL);
        }
    }

    /** Reaching an element is the one or the other. */
    @Test
    void reachingAnElementIsTheOneOrTheOther() {
        assertThat(RoleImpl.union(List.of(narrow, wide)).canAccess(member)).isTrue();
        assertThat(RoleImpl.union(List.of(narrow, narrow)).canAccess(member)).isFalse();
    }

    /** The rollup policy is the most generous: full before partial before hidden. */
    @Test
    void theRollupPolicyIsTheMostGenerous() {
        Role partial = role(AccessCube.CUSTOM, AccessHierarchy.CUSTOM, AccessMember.CUSTOM, RollupPolicy.PARTIAL, false);

        assertThat(RoleImpl.union(List.of(narrow, wide)).getAccessDetails(hierarchy).getRollupPolicy()).isEqualTo(RollupPolicy.FULL);
        assertThat(RoleImpl.union(List.of(wide, narrow)).getAccessDetails(hierarchy).getRollupPolicy()).isEqualTo(RollupPolicy.FULL);
        assertThat(RoleImpl.union(List.of(narrow, partial)).getAccessDetails(hierarchy).getRollupPolicy()).isEqualTo(RollupPolicy.PARTIAL);
        assertThat(RoleImpl.union(List.of(narrow, narrow)).getAccessDetails(hierarchy).getRollupPolicy()).isEqualTo(RollupPolicy.HIDDEN);
    }
}
