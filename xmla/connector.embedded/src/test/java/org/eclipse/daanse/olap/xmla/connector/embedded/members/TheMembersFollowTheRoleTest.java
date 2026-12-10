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
package org.eclipse.daanse.olap.xmla.connector.embedded.members;

import static org.assertj.core.api.Assertions.assertThat;

import org.eclipse.daanse.olap.xmla.connector.embedded.slicer.ShopWorld;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * The members of a level, a hierarchy or the cube are those the caller's role may see.
 */
class TheMembersFollowTheRoleTest {

    private static ShopWorld shop;

    @BeforeAll
    static void open() {
        shop = ShopWorld.open();
    }

    @AfterAll
    static void close() {
        shop.close();
    }

    @Test
    void theKioskSeesItsCity() {
        assertThat(Members.names(Members.as(shop, ShopWorld.KIOSK_ROLE, "LEVEL_UNIQUE_NAME", "[Store].[City].[City]")))
                .containsExactly("[Store].[City].[Jena]");
    }

    @Test
    void aHierarchyTheRoleMayNotSeeAnswersNoRows() {
        assertThat(Members.as(shop, ShopWorld.KIOSK_ROLE, "HIERARCHY_UNIQUE_NAME", "[Store].[Format]")).isEmpty();
    }

    @Test
    void theCubeAloneLeavesOutWhatTheRoleMayNotSee() {
        assertThat(Members.names(Members.as(shop, ShopWorld.KIOSK_ROLE))).doesNotContain("[Store].[City].[Berlin]")
                .noneMatch(name -> name.startsWith("[Store].[Format]"));
    }
}
