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
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.assertj.core.api.Assertions;
import org.eclipse.daanse.olap.api.access.AccessCatalog;
import org.eclipse.daanse.olap.api.access.AccessHierarchy;
import org.eclipse.daanse.olap.api.access.AccessMember;
import org.eclipse.daanse.olap.api.access.RollupPolicy;
import org.eclipse.daanse.olap.api.access.db.AccessDatabaseSchema;
import org.eclipse.daanse.olap.api.access.db.AccessDatabaseTable;
import org.eclipse.daanse.olap.api.element.Catalog;
import org.eclipse.daanse.olap.api.element.db.DatabaseSchema;
import org.eclipse.daanse.olap.api.element.db.DatabaseTable;
import org.eclipse.daanse.olap.testkit.core.Fake;
import org.eclipse.daanse.olap.testkit.core.FakeHierarchy;
import org.junit.jupiter.api.Test;

/** A clone keeps every grant, also the database grants; two roles built alike are equal with the same hash. */
class RoleCloneAndEqualityTest {

    final Catalog catalog = mock(Catalog.class);
    final DatabaseSchema schema = mock(DatabaseSchema.class);
    final DatabaseTable table = mock(DatabaseTable.class);

    RoleImpl built() {
        when(catalog.getId()).thenReturn("shop");
        when(schema.getName()).thenReturn("public");
        when(schema.getDbTables()).thenReturn(List.of(table));
        when(table.getName()).thenReturn("sales");
        RoleImpl role = new RoleImpl();
        role.grant(catalog, AccessCatalog.CUSTOM);
        role.grant(schema, AccessDatabaseSchema.CUSTOM);
        role.grant(table, AccessDatabaseTable.ALL);
        return role;
    }

    @Test
    void twoRolesBuiltAlikeAreEqualWithTheSameHash() {
        RoleImpl one = built();
        RoleImpl two = built();
        assertThat(one).isEqualTo(two);
        assertThat(one.hashCode()).isEqualTo(two.hashCode());

        RoleImpl other = new RoleImpl();
        other.grant(catalog, AccessCatalog.ALL);
        assertThat(one).isNotEqualTo(other);
    }

    @Test
    void aCloneKeepsTheDatabaseGrants() {
        RoleImpl role = built();
        RoleImpl clone = role.makeMutableClone();

        assertThat(clone).isEqualTo(role);
        assertThat(clone.getAccess(schema, catalog)).isEqualTo(role.getAccess(schema, catalog));
        assertThat(clone.canAccess(schema, catalog)).isEqualTo(role.canAccess(schema, catalog)).isTrue();
    }

    private static final FakeHierarchy GEO = Fake
            .hierarchy("Geo").level("City").members("A", "B").build();

    private static RoleImpl custom() {
        RoleImpl role = new RoleImpl();
        role.grant(GEO, AccessHierarchy.CUSTOM, null, null,
                RollupPolicy.FULL);
        role.grant(GEO.member("A"), AccessMember.ALL);
        return role;
    }

    /** The hierarchy access of a clone asks the clone: a grant made on the clone reaches it, not the original. */
    @Test
    void theHierarchyAccessOfACloneAsksTheClone() {
        RoleImpl role = custom();
        RoleImpl clone = role.makeMutableClone();
        clone.grant(GEO.member("B"), AccessMember.ALL);

        assertThat(clone.getAccessDetails(GEO).getAccess(GEO.member("B")))
                .isEqualTo(AccessMember.ALL);
        assertThat(role.getAccessDetails(GEO).getAccess(GEO.member("B")))
                .isEqualTo(AccessMember.NONE);
    }

    /** A member grant needs CUSTOM access to its hierarchy, and the refusal says so. */
    @Test
    void aMemberGrantWithoutACustomHierarchyIsRefusedSayingWhy() {
        RoleImpl role = new RoleImpl();
        // ALL on the hierarchy is no CUSTOM: a single member cannot be granted inside it
        role.grant(GEO, AccessHierarchy.ALL, null, null,
                RollupPolicy.FULL);
        Assertions.assertThatThrownBy(
                () -> role.grant(GEO.member("A"), AccessMember.ALL))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("must be CUSTOM")
                .hasMessageContaining(GEO.getUniqueName());
    }

    /** A delegating role passes every question on and refuses to be built around nothing. */
    @Test
    void aDelegatingRolePassesEveryQuestionOn() {
        RoleImpl role = custom();
        DelegatingRole delegating = new DelegatingRole(role);

        assertThat(delegating.getAccess(GEO)).isEqualTo(role.getAccess(GEO));
        assertThat(delegating.getAccess(GEO.member("A"))).isEqualTo(role.getAccess(GEO.member("A")));
        assertThat(delegating.getAccess(GEO.member("B"))).isEqualTo(role.getAccess(GEO.member("B")));
        assertThat(delegating.canAccess(GEO.member("A"))).isTrue();
        assertThat(delegating.getAccessDetails(GEO).getAccess(GEO.member("B")))
                .isEqualTo(AccessMember.NONE);
        Assertions.assertThatThrownBy(() -> new DelegatingRole(null))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("role should be not null");
    }

    /** Checks on one shared role from many threads at once give the answers a single thread gets. */
    @Test
    void sharedChecksFromManyThreadsStayRight() throws Exception {
        RoleImpl role = custom();
        role.makeImmutable();
        var pool = Executors.newFixedThreadPool(8);
        try {
            List<Future<Boolean>> answers = new ArrayList<>();
            for (int i = 0; i < 400; i++) {
                final boolean a = i % 2 == 0;
                answers.add(pool.submit(() -> role.canAccess(GEO.member(a ? "A" : "B")) == a
                        && role.hashCode() == custom().hashCode()));
            }
            for (var answer : answers) {
                assertThat(answer.get()).isTrue();
            }
        } finally {
            pool.shutdownNow();
        }
    }
}
