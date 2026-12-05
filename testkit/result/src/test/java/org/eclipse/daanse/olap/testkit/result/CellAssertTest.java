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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.eclipse.daanse.olap.testkit.result.FakeResult.axis;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;

import java.math.BigDecimal;

import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;
import org.opentest4j.AssertionFailedError;

class CellAssertTest {

    private static CellAssert berlinAmount() {
        return assertThatMdx(Shop.twoByTwo()).cell("Berlin", "Amount");
    }

    private static CellAssert berlinMargin() {
        return assertThatMdx(Shop.twoByTwo()).cell("Berlin", "Margin");
    }

    private static CellAssert jenaAmount() {
        return assertThatMdx(Shop.twoByTwo()).cell("Jena", "Amount");
    }

    private static CellAssert jenaMargin() {
        return assertThatMdx(Shop.twoByTwo()).cell("Jena", "Margin");
    }

    private static CellAssert text(Object value) {
        return assertThatMdx(FakeResult.of(axis(Shop.AMOUNT)).cells(FakeCell.value(value, String.valueOf(value))))
                .cell(ResultAssertions.on("Measures", "Amount"));
    }

    private static void failsWith(ThrowingCallable check, String... parts) {
        assertThatThrownBy(check).isInstanceOf(AssertionFailedError.class).hasMessageContainingAll(parts);
    }

    @Test
    void numbersCompareByTheirValueWhateverTheirType() {
        berlinAmount().hasValue(10).hasValue(10L).hasValue(10.0).hasValue(new BigDecimal("10.00")).hasNumber(10.0);
        berlinMargin().hasNumberCloseTo(0.2, 0.05);

        failsWith(() -> berlinAmount().hasValue(11),
                "cell [Store=Berlin, Measures=Amount] (axes 0,0): expected 11, but was 10 (Integer, formatted \"10.00\")",
                "✗ exp=11 act=10.00");
        failsWith(() -> berlinMargin().hasNumberCloseTo(0.3, 0.01), "expected 0.3±0.01, but was 0.25 (Double");
        failsWith(() -> text("10").hasNumber(10), "expected number 10.0, but was \"10\" (String");
    }

    @Test
    void anEmptyCellIsNeitherAValueNorAnError() {
        jenaAmount().isEmpty().hasValue(null).isFormattedAs("").hasFormatString("#,##0.00");
        berlinAmount().isNotEmpty();

        failsWith(() -> berlinAmount().isEmpty(), "expected EMPTY, but was 10 (Integer");
        failsWith(() -> jenaAmount().isNotEmpty(), "expected NOT EMPTY, but was EMPTY (formatted \"\")");
        failsWith(() -> jenaAmount().hasValue(0), "[Store=Jena, Measures=Amount] (axes 0,1): expected 0, but was EMPTY");
    }

    @Test
    void theEmptyTextIsAValueAndNotEmpty() {
        text("").isNotEmpty().hasText("");

        failsWith(() -> text("").isEmpty(), "expected EMPTY, but was \"\" (String");
    }

    @Test
    void anErrorCellShowsItsMessage() {
        jenaMargin().isError().hasErrorContaining("Division");

        failsWith(() -> berlinAmount().isError(), "expected ERROR, but was 10");
        failsWith(() -> jenaMargin().hasErrorContaining("Overflow"),
                "expected ERROR containing \"Overflow\", but was ERROR \"Division by zero\" (IllegalStateException)");
        failsWith(() -> jenaMargin().hasValue(1), "expected 1, but was ERROR \"Division by zero\"");
    }

    @Test
    void textIsCheckedWholeByPartOrByPattern() {
        text("Nord").hasText("Nord").hasTextContaining("or").hasTextMatching("N.*d").hasValueOfType(String.class);

        failsWith(() -> text("Nord").hasText("Süd"), "expected \"Süd\", but was \"Nord\" (String");
        failsWith(() -> text("Nord").hasTextContaining("x"), "expected text containing \"x\"");
        failsWith(() -> text("Nord").hasTextMatching("S.*"), "expected text matching /S.*/");
        failsWith(() -> text("Nord").hasValueOfType(Double.class), "expected value of type Double");
    }

    @Test
    void formattedValueAndFormatStringAreChecked() {
        berlinAmount().isFormattedAs("10.00").hasFormatString("#,##0.00");

        failsWith(() -> berlinAmount().isFormattedAs("10,00"),
                "expected formatted \"10,00\", but was 10 (Integer, formatted \"10.00\")");
        failsWith(() -> berlinAmount().hasFormatString("0.0"),
                "expected format string \"0.0\", but was format string \"#,##0.00\"");
    }

    @Test
    void colorsFontFlagsAndPropertiesComeFromTheCellProperties() {
        berlinAmount().hasForeColor(255).hasForeColor("255").hasFontFlags(5).hasProperty("LANGUAGE", 1031)
                .hasProperty("FORMAT_STRING", "#,##0.00");

        failsWith(() -> berlinAmount().hasForeColor(0), "expected FORE_COLOR=0, but was FORE_COLOR=\"255\" (String)");
        failsWith(() -> berlinAmount().hasBackColor(65535), "BACK_COLOR=null");
        failsWith(() -> berlinAmount().hasProperty("LANGUAGE", 1033), "expected LANGUAGE=1033, but was LANGUAGE=1031");
    }

    @Test
    void anOwnCheckFailsWithItsOwnMessage() {
        berlinAmount().satisfies(cell -> assertThat(cell.ordinal()).isZero());

        failsWith(() -> berlinAmount().satisfies(cell -> assertThat(cell.ordinal()).isEqualTo(3)),
                "expected satisfies the check", "expected: 3");
    }

    @Test
    void theCellIsKeptForOwnChecks() {
        assertThat(berlinAmount().actual().value()).isEqualTo(10);
    }
}
