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
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.List;

import javax.xml.stream.XMLStreamException;

import org.eclipse.daanse.xmla.model.io.XmlaMessageCodec;
import org.eclipse.daanse.xmla.model.mddataset.MdDataset;
import org.eclipse.emf.ecore.EObject;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * Content says which parts of a multidimensional answer travel, as Analysis Services answers it: SchemaData and Data
 * the whole dataset, Metadata the OlapInfo without axes and cells, Schema neither OlapInfo nor axes nor cells, None an
 * empty result -- after the statement was checked, so a statement that names nothing known is still refused.
 */
class TheContentPropertyDecidesThePartsOfTheAnswerTest {

    private static final String REVENUE_BY_CITY = "SELECT {[Measures].[Revenue]} ON 0, "
            + "[Store].[City].[City].Members ON 1 FROM [Shop] WHERE [Ordered].[Year].[2025]";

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
    void dataAnswersTheWholeDataset() {
        MdDataset dataset = shop.dataset(REVENUE_BY_CITY, list -> list.setContent("Data"));

        assertThat(dataset.getOlapInfo()).as("OlapInfo").isNotNull();
        assertThat(dataset.getAxes()).as("Axes").isNotNull();
        assertThat(dataset.getCellData()).as("CellData").isNotNull();
    }

    @Test
    void metadataAnswersTheOlapInfoWithoutAxesAndCells() {
        MdDataset dataset = shop.dataset(REVENUE_BY_CITY, list -> list.setContent("Metadata"));

        assertThat(dataset.getOlapInfo()).as("OlapInfo").isNotNull();
        assertThat(SlicerView.of(dataset).info()).as("the slicer's AxisInfo").contains("[Ordered].[Year]");
        assertThat(dataset.getAxes()).as("Axes").isNull();
        assertThat(dataset.getCellData()).as("CellData").isNull();
    }

    @Test
    void schemaAnswersNeitherOlapInfoNorAxesNorCells() {
        MdDataset dataset = shop.dataset(REVENUE_BY_CITY, list -> list.setContent("Schema"));

        assertThat(dataset.getOlapInfo()).as("OlapInfo").isNull();
        assertThat(dataset.getAxes()).as("Axes").isNull();
        assertThat(dataset.getCellData()).as("CellData").isNull();
    }

    @Test
    void noneAnswersAnEmptyResult() {
        EObject answer = shop.answer(REVENUE_BY_CITY, list -> list.setContent("None"));

        // the empty root, which a client reads as no payload; a dataset there would be a dataset to read
        assertThat(onTheWire(answer)).as("the answer to Content=None as a client reads it").isNull();
    }

    /** The answer written as the transport writes it and read back as a client reads it. */
    private static EObject onTheWire(EObject answer) {
        try {
            ByteArrayOutputStream written = new ByteArrayOutputStream();
            XmlaMessageCodec.writeExecuteResponse(written, List.of(), answer);
            return XmlaMessageCodec.readExecuteResult(new ByteArrayInputStream(written.toByteArray())).payload();
        } catch (XMLStreamException failed) {
            throw new AssertionError("the answer could not be written and read back", failed);
        }
    }

    @Test
    void noneStillChecksTheStatement() {
        assertThatThrownBy(() -> shop.answer("SELECT [Nowhere].[Nothing].Members ON 0 FROM [Shop]",
                list -> list.setContent("None"))).as("a statement naming nothing known").isNotNull();
    }
}
