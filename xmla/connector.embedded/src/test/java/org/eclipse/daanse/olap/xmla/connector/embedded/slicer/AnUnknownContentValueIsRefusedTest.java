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
package org.eclipse.daanse.olap.xmla.connector.embedded.slicer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import org.eclipse.daanse.xmla.api.XmlaRefusedException;
import org.eclipse.daanse.xmla.model.mddataset.MdDataset;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Content takes None, Schema, Data, SchemaData and Metadata, in any case. Any other value, the empty one,
 * DataIncludeDefaultSlicer and DataOmitDefaultSlicer included, is refused as Analysis Services refuses it: by the
 * parser, with its number and its sentence.
 */
class AnUnknownContentValueIsRefusedTest {

    private static final String REVENUE = "SELECT {[Measures].[Revenue]} ON 0 FROM [Shop]";

    private static ShopWorld shop;

    @BeforeAll
    static void open() {
        shop = ShopWorld.open();
    }

    @AfterAll
    static void close() {
        shop.close();
    }

    @ParameterizedTest
    @ValueSource(strings = { "DataIncludeDefaultSlicer", "DataOmitDefaultSlicer", "", "Cells" })
    void anUnknownValueIsRefused(String content) {
        XmlaRefusedException refused = catchThrowableOfType(XmlaRefusedException.class,
                () -> shop.answer(REVENUE, list -> list.setContent(content)));

        assertThat(refused).as("the refusal of Content '" + content + "'").isNotNull();
        assertThat(refused.side()).isEqualTo(XmlaRefusedException.Side.CLIENT);
        assertThat(refused.errorCode()).isEqualTo(0xC10C0023L);
        assertThat(refused.getMessage()).isEqualTo("XML for Analysis parser: The '" + content
                + "' value of the 'Content' XML for Analysis property is not valid.");
    }

    @Test
    void aKnownValueInAnotherCaseIsTaken() {
        MdDataset dataset = shop.dataset(REVENUE, list -> list.setContent("schemadata"));

        assertThat(dataset.getCellData()).as("the cells of Content=schemadata").isNotNull();
    }
}
