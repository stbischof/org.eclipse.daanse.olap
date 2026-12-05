/*
 * Copyright (c) 2026 Contributors to the Eclipse Foundation.
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 * SPDX-License-Identifier: EPL-2.0
 *
 * Contributors:
 *   Stefan Bischof (bipolis.org) - initial
 */
package org.eclipse.daanse.olap.testkit.world;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.ordinal;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.opentest4j.AssertionFailedError;

class MdxAssertTest {

    private static final World WORLD = Shop.world();
    private static final String CITIES = "SELECT {[Measures].[Amount], [Measures].[Double]} ON 0,"
            + " [Store].[Store].[City].Members ON 1 FROM [Sales]";
    private static final String TOTAL = "SELECT {[Measures].[Amount]} ON 0 FROM [Sales]";

    @AfterAll
    static void close() {
        WORLD.close();
    }

    @Test
    void theAxesAreReadByUniqueNameOrByName() {
        MdxAssert.that(WORLD, CITIES)
                .returnsAxis(0, "[Measures].[Amount]", "[Measures].[Double]")
                .returnsAxis(1, "[Store].[Store].[DE].[Berlin]", "[Store].[Store].[DE].[Jena]",
                        "[Store].[Store].[FR].[Paris]")
                .hasColumns("Amount", "Double")
                .hasRows("Berlin", "Jena", "Paris");
        MdxAssert.that(WORLD, "SELECT CrossJoin({[Store].[DE]}, {[Measures].[Amount]}) ON 0 FROM [Sales]")
                .returnsAxis(0, "[Store].[Store].[DE], [Measures].[Amount]").hasColumns("DE / Amount");
    }

    @Test
    void aWrongAxisShowsBothListsAndTheResult() {
        assertThatThrownBy(() -> MdxAssert.that(WORLD, CITIES).hasRows("Berlin", "Paris"))
                .isInstanceOf(AssertionFailedError.class)
                .hasMessageContainingAll("expected names [Berlin, Paris] but was [Berlin, Jena, Paris]", "Double");
        assertThatThrownBy(() -> MdxAssert.that(WORLD, CITIES).returnsAxis(1, "[Store].[Store].[DE].[Berlin]"))
                .hasMessageContainingAll("expected:\n  [Store].[Store].[DE].[Berlin]\n",
                        "actual:\n  [Store].[Store].[DE].[Berlin]\n  [Store].[Store].[DE].[Jena]\n");
        assertThatThrownBy(() -> MdxAssert.that(WORLD, CITIES).returnsAxis(3)).hasMessageContaining("no axis CHAPTERS");
    }

    @Test
    void cellsAreComparedByValueRowByRow() {
        MdxAssert.that(WORLD, CITIES).returnsCells(10, 20, 20, 40, 40, 80);
        MdxAssert.that(WORLD, CITIES).returnsCells(10.0, 20.0, 20.0, 40.0, 40.0, 80.0);
        MdxAssert.that(WORLD, "SELECT {[Measures].[Amount]} ON 0 FROM [Sales] WHERE [Store].[FR]").returnsCells(40);
    }

    @Test
    void aWrongCellShowsExpectedAndActualWithTheirTypes() {
        assertThatThrownBy(() -> MdxAssert.that(WORLD, TOTAL).returnsCells("70"))
                .hasMessageContainingAll("[Measures=Amount]", "expected \"70\", actual 70.0 (Double");
        assertThatThrownBy(() -> MdxAssert.that(WORLD, TOTAL).returnsCells(70, 1))
                .hasMessageContaining("expected 2 cells [70, 1] but has 1 [70.0]");
        assertThatThrownBy(() -> MdxAssert.that(WORLD, CITIES).returnsCells(10, 20, 21, 40, 40, 80))
                .hasMessageContainingAll("[Store=Jena, Measures=Amount]", "expected 21, actual 20.0");
    }

    @Test
    void theFormattedCellsAreWhatTheEngineWrites() {
        MdxAssert.that(WORLD, "WITH MEMBER [Measures].[Big] AS [Measures].[Amount] * 100, FORMAT_STRING = '#,##0.00'"
                + " SELECT {[Measures].[Big]} ON 0 FROM [Sales]").returnsFormatted("7,000.00");
        assertThatThrownBy(() -> MdxAssert.that(WORLD, TOTAL).returnsFormatted("70.00"))
                .hasMessageContaining("expected formatted \"70.00\", actual 70.0 (Double, formatted \"70\")");
    }

    @Test
    void anEmptyCellIsNullAndAnEmptyTextIsNot() {
        MdxAssert.that(WORLD, "WITH MEMBER [Measures].[Nothing] AS NULL MEMBER [Measures].[Blank] AS ''"
                + " MEMBER [Measures].[Money] AS 1234.5, FORMAT_STRING = '#,##0.00'"
                + " SELECT {[Measures].[Nothing], [Measures].[Blank], [Measures].[Money]} ON 0 FROM [Sales]")
                .hasColumns("Nothing", "Blank", "Money")
                .returnsCells(null, "", 1234.5);
    }

    @Test
    void aQueryWithoutPositionsIsEmpty() {
        MdxAssert.that(WORLD, "SELECT {[Measures].[Amount]} ON 0, {} ON 1 FROM [Sales]").isEmpty();
        assertThatThrownBy(() -> MdxAssert.that(WORLD, TOTAL).isEmpty())
                .hasMessageContaining("expected 0 cells [] but has 1 [70.0]");
    }

    @Test
    void aFailingQueryIsCheckedByItsMessage() {
        MdxAssert.that(WORLD, "SELECT {[Store].[Nowhere]} ON 0 FROM [Sales]").fails()
                .withMessageContaining("Nowhere");
        assertThatThrownBy(() -> MdxAssert.that(WORLD, "SELECT {[Store].[Nowhere]} ON 0 FROM [Sales]").fails()
                .withMessageContaining("Somewhere")).hasMessageContainingAll("Somewhere", "Nowhere");
        assertThatThrownBy(() -> MdxAssert.that(WORLD, TOTAL).fails()).hasMessageContainingAll("to fail", "70");
    }

    @Test
    void theFullChecksRunOnTheSameResult() {
        MdxAssert query = MdxAssert.that(WORLD, CITIES).hasRows("Berlin", "Jena", "Paris");
        query.result().cell("Jena", "Double").hasValue(40).isFormattedAs("40");
        query.result().row("Paris").hasValues(40, 80);
        assertThat(query.outcome()).isSameAs(query.outcome());
        MdxAssert.assertThatMdx(WORLD, TOTAL).cellAt(ordinal(0)).hasValue(70);
        assertThatThrownBy(() -> MdxAssert.assertThatMdx(WORLD, CITIES).cell("Paris", "Amount").isEmpty())
                .hasMessageContainingAll("[Store=Paris, Measures=Amount]", "expected EMPTY");
    }
}
