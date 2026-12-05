/*
 * Copyright (c) 2026 Contributors to the Eclipse Foundation.
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 */
package org.eclipse.daanse.olap.testkit.result;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.eclipse.daanse.olap.testkit.result.FakeResult.axis;
import static org.eclipse.daanse.olap.testkit.result.FakeResult.tuple;
import static org.eclipse.daanse.olap.testkit.result.FakeResult.tuples;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;

import org.junit.jupiter.api.Test;
import org.opentest4j.AssertionFailedError;

class AxisAssertTest {

    private static FakeResult crossJoin() {
        Shop.BERLIN.setProperty("Population", 3_600_000);
        return FakeResult.of(axis(Shop.AMOUNT), tuples(tuple(Shop.BERLIN, Shop.Y2024), tuple(Shop.JENA, Shop.Y2025)))
                .slicer(Shop.W02).cells(FakeCell.value(1), FakeCell.value(2));
    }

    @Test
    void axisCountAndNamesAreChecked() {
        assertThatMdx(Shop.threeAxes()).hasAxisCount(3).axisNames("COLUMNS", "ROWS", "PAGES");

        assertThatThrownBy(() -> assertThatMdx(Shop.threeAxes()).hasAxisCount(2))
                .isInstanceOf(AssertionFailedError.class)
                .hasMessageContaining("expected 2 axes but the result has 3 [COLUMNS, ROWS, PAGES]");
        assertThatThrownBy(() -> assertThatMdx(Shop.twoByTwo()).pages())
                .isInstanceOf(AssertionFailedError.class)
                .hasMessageContaining("the result has no axis PAGES, it has [COLUMNS, ROWS]");
    }

    @Test
    void sizeNamesAndUniqueNamesOfAnAxisAreChecked() {
        assertThatMdx(crossJoin()).rows().hasSize(2).hasNames("Berlin / 2024", "Jena / 2025")
                .hasUniqueNames("[Store].[Store].[Berlin] / [Time].[Time].[2024]",
                        "[Store].[Store].[Jena] / [Time].[Time].[2025]");
        assertThatMdx(Shop.threeAxes()).pages().hasNames("2024", "2025");

        assertThatThrownBy(() -> assertThatMdx(crossJoin()).rows().hasNames("Berlin / 2024", "Paris / 2025"))
                .isInstanceOf(AssertionFailedError.class)
                .hasMessageContaining("ROWS: expected names [Berlin / 2024, Paris / 2025] but was "
                        + "[Berlin / 2024, Jena / 2025]");
        assertThatThrownBy(() -> assertThatMdx(crossJoin()).columns().hasSize(3))
                .isInstanceOf(AssertionFailedError.class)
                .hasMessageContaining("COLUMNS: expected 3 positions but has 1 [Amount]");
        assertThatThrownBy(() -> assertThatMdx(crossJoin()).columns().isEmpty())
                .isInstanceOf(AssertionFailedError.class);
    }

    @Test
    void theHierarchiesOfAnAxisAreNamedByUniqueNameOrName() {
        assertThatMdx(crossJoin()).rows().hierarchies().are("[Store].[Store]", "Time");

        assertThatThrownBy(() -> assertThatMdx(crossJoin()).rows().hierarchies().are("[Store].[Store]"))
                .isInstanceOf(AssertionFailedError.class)
                .hasMessageContaining("ROWS: expected hierarchies [[Store].[Store]] but was "
                        + "[[Store].[Store], [Time].[Time]]");
    }

    @Test
    void aMemberOfAPositionIsCheckedByItsHierarchy() {
        assertThatMdx(crossJoin()).rows().position(0).member("[Time].[Time]").hasName("2024").hasLevel("Year")
                .hasCaption("2024").hasDimension("Time").hasUniqueName("[Time].[Time].[2024]").hasDepth(0);
        assertThatMdx(crossJoin()).rows().position(0).member("Store").hasProperty("Population", 3_600_000.0);

        assertThatThrownBy(() -> assertThatMdx(crossJoin()).rows().position(1).member("Time").hasName("2024"))
                .isInstanceOf(AssertionFailedError.class)
                .hasMessageContaining("ROWS position 1 Time ([Time].[Time].[2025]): expected name \"2024\" but was "
                        + "\"2025\"");
        assertThatThrownBy(() -> assertThatMdx(crossJoin()).rows().position(0).member("Time").hasDepth(1))
                .isInstanceOf(AssertionFailedError.class).hasMessageContaining("expected depth 1 but was 0");
        assertThatThrownBy(() -> assertThatMdx(crossJoin()).rows().hasUniqueNames("[Store].[Store].[Berlin]"))
                .isInstanceOf(AssertionFailedError.class).hasMessageContaining("ROWS: expected unique names");
        assertThatThrownBy(() -> assertThatMdx(crossJoin()).rows().position(0).member("Product"))
                .isInstanceOf(AssertionFailedError.class)
                .hasMessageContaining("no member of hierarchy \"Product\"");
        assertThatThrownBy(() -> assertThatMdx(crossJoin()).rows().position(5))
                .isInstanceOf(AssertionFailedError.class).hasMessageContaining("ROWS: no position 5");
    }

    @Test
    void theSlicerShowsItsMembers() {
        assertThatMdx(crossJoin()).slicer().hasMembers("[Time].[Weekly].[W02]").hasPositions(1);
        assertThatMdx(Shop.twoByTwo()).slicer().isDefault().hasPositions(0);

        assertThatThrownBy(() -> assertThatMdx(crossJoin()).slicer().hasMembers("W01"))
                .isInstanceOf(AssertionFailedError.class)
                .hasMessageContaining("SLICER: expected members [W01] but was [[Time].[Weekly].[W02]]");
        assertThatThrownBy(() -> assertThatMdx(crossJoin()).slicer().isDefault())
                .isInstanceOf(AssertionFailedError.class)
                .hasMessageContaining("SLICER: expected only default members but has [[Time].[Weekly].[W02]]");
    }
}
