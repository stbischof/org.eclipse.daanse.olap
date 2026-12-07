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
 * Under a WHERE clause of several members of a hierarchy, that hierarchy has no one current member: Analysis
 * Services answers the cells that ask for it with an error and the rest of the statement as usual.
 */
class TheCurrentMemberUnderAWhereSetIsAnErrorCellTest {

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
    void theCellThatAsksIsAnError() {
        Cells cell = Cells.first(shop.dataset("WITH MEMBER [Measures].[City] AS [Store].[City].CurrentMember.UniqueName "
                + "SELECT {[Measures].[City]} ON 0 FROM [Shop] WHERE {[Store].[City].[Berlin], [Store].[City].[Jena]}"));

        assertThat(cell.error()).as("the error of the cell").isNotNull();
    }

    @Test
    void aCellThatDoesNotAskIsRead() {
        Cells cell = Cells.first(shop.dataset("WITH MEMBER [Measures].[Year] AS [Ordered].[Year].CurrentMember.UniqueName "
                + "SELECT {[Measures].[Year]} ON 0 FROM [Shop] WHERE {[Store].[City].[Berlin], [Store].[City].[Jena]}"));

        assertThat(cell.error()).as("the error of the cell").isNull();
        assertThat(cell.value()).isEqualTo("[Ordered].[Year].[All Years]");
    }
}
