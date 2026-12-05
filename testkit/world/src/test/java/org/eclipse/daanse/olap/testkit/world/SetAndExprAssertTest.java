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

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;

class SetAndExprAssertTest {

    private static final World WORLD = Shop.world();

    @AfterAll
    static void close() {
        WORLD.close();
    }

    @Test
    void aSetIsReadByUniqueNameOrByName() {
        SetAssert.thatSet(WORLD, "[Store].[DE].Children")
                .is("[Store].[Store].[DE].[Berlin]", "[Store].[Store].[DE].[Jena]")
                .isNamed("Berlin", "Jena")
                .hasSize(2);
        SetAssert.thatSet(WORLD, "Filter([Store].[City].Members, [Measures].[Amount] > 100)").isEmpty();
        SetAssert.thatSet(WORLD, "[Store].[Store].Members", "Germany").isNamed("All Store", "DE", "Berlin", "Jena");
        SetAssert.thatSet(WORLD, "Filter([Store].[City].Members, [Measures].CurrentMember > 15)")
                .where("[Measures].[Amount]").isNamed("Jena", "Paris");
        SetAssert.thatSet(WORLD, "{[Measures].[Amount]}").inCube("Sales").isNamed("Amount");
    }

    @Test
    void aWrongSetShowsBothLists() {
        assertThatThrownBy(() -> SetAssert.thatSet(WORLD, "[Store].[DE].Children").isNamed("Jena"))
                .hasMessageContainingAll("expected:\n  Jena\n", "actual:\n  Berlin\n  Jena\n");
        assertThatThrownBy(() -> SetAssert.thatSet(WORLD, "[Store].[DE].Children").hasSize(3))
                .hasMessageContainingAll("2 positions, not 3", "[Store].[Store].[DE].[Jena]");
        SetAssert.thatSet(WORLD, "[Store].[Nowhere].Children").fails().withMessageContaining("Nowhere");
        assertThatThrownBy(() -> SetAssert.thatSet(WORLD, "[Store].[DE].Children").fails())
                .hasMessageContaining("[Store].[Store].[DE].[Berlin]");
    }

    /**
     * The operator the function library defines for joining two texts. A string in MDX is written in
     * double quotes.
     */
    @Test
    void theConcatenationOperatorJoinsTwoTexts() {
        ExprAssert.thatExpr(WORLD, "\"a\" || \"b\"").is("ab");
    }

    /**
     * Single quotes around a whole formula are the older shape, which carries the formula as a quoted text --
     * {@code '1 + 2'} is the formula {@code 1 + 2}, read again on its own. A formula that merely
     * <em>begins</em> with a single-quoted string is not that shape: {@code 'a' || 'b'} is the concatenation
     * of two texts, not the quoted formula {@code a} followed by something the parser cannot place.
     */
    @Test
    void aFormulaThatBeginsWithASingleQuotedStringIsAFormulaAndNotAQuotedOne() {
        ExprAssert.thatExpr(WORLD, "'a' || 'b'").is("ab");
        ExprAssert.thatExpr(WORLD, "'1 + 2'").is(3);
    }

    @Test
    void anExpressionIsComparedByValue() {
        ExprAssert.thatExpr(WORLD, "[Store].[DE].Children.Count").is(2);
        ExprAssert.thatExpr(WORLD, "[Measures].[Amount]").where("[Store].[DE]").is(30.0);
        ExprAssert.thatExpr(WORLD, "[Measures].[Amount]", "Germany").is(30);
        ExprAssert.thatExpr(WORLD, "[Store].[DE].Name").is("DE");
        ExprAssert.thatExpr(WORLD, "1 < 2").isTrue();
        ExprAssert.thatExpr(WORLD, "1 > 2").isFalse();
        ExprAssert.thatExpr(WORLD, "NULL").isNull();
        ExprAssert.thatExpr(WORLD, "[Measures].[Amount]").inCube("Sales").isFormatted("70");
    }

    @Test
    void aWrongExpressionShowsBothValues() {
        assertThatThrownBy(() -> ExprAssert.thatExpr(WORLD, "[Measures].[Amount]").is(71))
                .hasMessageContainingAll("[Measures].[Amount]: ", "expected 71, but was 70.0");
        assertThatThrownBy(() -> ExprAssert.thatExpr(WORLD, "1 > 2").isTrue())
                .hasMessageContainingAll("1 > 2: ", "expected true, but was false");
        assertThatThrownBy(() -> ExprAssert.thatExpr(WORLD, "1").isNull())
                .hasMessageContainingAll("expected EMPTY, but was 1");
        assertThatThrownBy(() -> ExprAssert.thatExpr(WORLD, "1").isFormatted("1.0"))
                .hasMessageContainingAll("expected formatted \"1.0\"");
    }

    @Test
    void aFailingExpressionIsCheckedByItsMessage() {
        ExprAssert.thatExpr(WORLD, "[Store].[Nowhere].Name").fails().withMessageContaining("Nowhere");
        ExprAssert.thatExpr(WORLD, "NoSuchFunction(1)").fails().withMessageContaining("NoSuchFunction");
        ExprAssert.thatExpr(WORLD, "Dimensions(99).Name").fails().withMessageContaining("out of bounds");
        assertThatThrownBy(() -> ExprAssert.thatExpr(WORLD, "1").fails()).hasMessageContaining("to fail, it is 1");
    }
}
