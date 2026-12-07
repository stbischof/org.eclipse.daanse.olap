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
package org.eclipse.daanse.olap.xmla.connector.embedded.mdx;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;

import org.eclipse.daanse.olap.xmla.connector.embedded.slicer.ShopWorld;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * A hierarchy without an All member stands at its default member, named by its own unique name, the same in
 * every statement.
 */
class AHierarchyWithoutAllStandsAtItsDefaultTest {

    private static ShopWorld shop;

    @BeforeAll
    static void open() {
        shop = ShopWorld.open();
    }

    @AfterAll
    static void close() {
        shop.close();
    }

    private static final String VERSION = "WITH MEMBER [Measures].[Version] AS [Version].[Version].CurrentMember.UniqueName "
            + "SELECT {[Measures].[Version]} ON 0 FROM [Shop]";

    @Test
    void theCurrentMemberIsTheDefault() {
        assertThat(Cells.first(shop.dataset(VERSION)).value()).isEqualTo("[Version].[Version].[Actual]");
    }

    @Test
    void theNameDoesNotChangeFromStatementToStatement() {
        String first = Cells.first(shop.dataset(VERSION)).value();

        assertThat(Cells.first(shop.dataset(VERSION)).value()).isEqualTo(first);
    }
}
