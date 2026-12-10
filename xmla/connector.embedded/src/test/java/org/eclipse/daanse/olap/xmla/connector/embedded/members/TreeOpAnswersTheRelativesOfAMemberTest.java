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
 * TREE_OP with a member answers the relatives its bits ask for: 0x01 children, 0x02 siblings, 0x04 parent, 0x08
 * the member itself, 0x10 descendants, 0x20 ancestors; each member once.
 */
class TreeOpAnswersTheRelativesOfAMemberTest {

    private static ShopWorld shop;

    @BeforeAll
    static void open() {
        shop = ShopWorld.open();
    }

    @AfterAll
    static void close() {
        shop.close();
    }

    private static final String GERMANY = "[Store].[Geography].[Germany]";

    @Test
    void theChildren() {
        assertThat(Members.names(Members.of(shop, "MEMBER_UNIQUE_NAME", GERMANY, "TREE_OP", "1")))
                .containsExactlyInAnyOrder("[Store].[Geography].[Germany].[Berlin]", "[Store].[Geography].[Germany].[Jena]");
    }

    @Test
    void theSiblings() {
        assertThat(Members.names(Members.of(shop, "MEMBER_UNIQUE_NAME", GERMANY, "TREE_OP", "2")))
                .containsExactly("[Store].[Geography].[France]");
    }

    @Test
    void theMemberAndItsParent() {
        assertThat(Members.names(Members.of(shop, "MEMBER_UNIQUE_NAME", GERMANY, "TREE_OP", "12")))
                .containsExactlyInAnyOrder(GERMANY, "[Store].[Geography].[All Stores]");
    }

    @Test
    void theAncestorsOfACity() {
        assertThat(Members.names(Members.of(shop, "MEMBER_UNIQUE_NAME", "[Store].[Geography].[Germany].[Jena]",
                "TREE_OP", "32"))).containsExactlyInAnyOrder(GERMANY, "[Store].[Geography].[All Stores]");
    }

    @Test
    void theDescendants() {
        assertThat(Members.names(Members.of(shop, "MEMBER_UNIQUE_NAME", "[Store].[Geography].[All Stores]",
                "TREE_OP", "16"))).hasSize(5).doesNotContain("[Store].[Geography].[All Stores]");
    }
}
