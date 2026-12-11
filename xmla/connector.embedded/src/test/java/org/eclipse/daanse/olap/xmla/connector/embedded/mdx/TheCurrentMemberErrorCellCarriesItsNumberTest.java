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

import org.eclipse.daanse.olap.xmla.connector.embedded.slicer.ShopWorld;
import org.eclipse.daanse.xmla.model.mddataset.CellType;
import org.eclipse.daanse.xmla.model.mddataset.CellTypeValueError;
import org.eclipse.daanse.xmla.model.mddataset.MdDataset;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * The cell that asks for the CurrentMember of a hierarchy the WHERE clause holds a set of carries the number
 * Analysis Services gives that error, as the child element a client reads it from.
 */
class TheCurrentMemberErrorCellCarriesItsNumberTest {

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
    void theErrorCarriesTheNumberOfAnalysisServices() {
        MdDataset dataset = shop.dataset("WITH MEMBER [Measures].[City] AS [Store].[City].CurrentMember.UniqueName "
                + "SELECT {[Measures].[City]} ON 0 FROM [Shop] WHERE {[Store].[City].[Berlin], [Store].[City].[Jena]}");
        CellType cell = dataset.getCellData().getCell().getFirst();

        assertThat(cell.getValue().getError()).as("the error of the cell").singleElement()
                .extracting(CellTypeValueError::getErrorCode).isEqualTo(Long.toString(0xC10A00D3L));
    }
}
