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
 * TREE_OP without a member: the cube alone answers no rows; with a level the level answers its members as without
 * TREE_OP.
 */
class TreeOpWithoutAMemberTest {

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
    void theCubeAloneAnswersNoRows() {
        assertThat(Members.of(shop, "TREE_OP", "1")).isEmpty();
    }

    @Test
    void aLevelAnswersItsMembers() {
        assertThat(Members.of(shop, "LEVEL_UNIQUE_NAME", "[Store].[City].[City]", "TREE_OP", "8")).hasSize(3);
    }
}
