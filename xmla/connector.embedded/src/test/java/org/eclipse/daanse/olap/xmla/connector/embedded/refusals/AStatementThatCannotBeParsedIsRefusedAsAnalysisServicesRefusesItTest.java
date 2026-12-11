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
package org.eclipse.daanse.olap.xmla.connector.embedded.refusals;

import static org.assertj.core.api.Assertions.assertThat;

import org.eclipse.daanse.olap.xmla.connector.embedded.slicer.ShopWorld;
import org.eclipse.daanse.xmla.api.XmlaRefusedException;
import org.eclipse.daanse.xmla.api.XmlaRequest;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * A statement the parser stops in is refused with the number and the sentence Analysis Services refuses it with:
 * the line and column the parse stopped at, the token there and the statement.
 */
class AStatementThatCannotBeParsedIsRefusedAsAnalysisServicesRefusesItTest {

    private static ShopWorld shop;

    @BeforeAll
    static void open() {
        shop = ShopWorld.open();
    }

    @AfterAll
    static void close() {
        shop.close();
    }

    private static Throwable failureOf(String statement) {
        try {
            shop.answer(statement, properties -> {
            }, XmlaRequest.anonymous());
        } catch (RuntimeException failed) {
            return failed;
        }
        return null;
    }

    @Test
    void theRefusalNamesThePlaceTheTokenAndTheStatement() {
        String statement = "SELECT ) ON 0 FROM [Shop]";

        assertThat(failureOf(statement)).as("the statement is refused").isInstanceOfSatisfying(
                XmlaRefusedException.class,
                refused -> assertThat(refused.errors()).as("one error").containsExactly(new XmlaRefusedException.Error(
                        0xC10E0002L, "Query (1, 8) Parser: The syntax for ')' is incorrect. (" + statement + ").")));
    }

    @Test
    void theLineIsCountedFromOne() {
        String statement = "SELECT {[Measures].[Revenue]} ON 0\nFROM [Shop] [Shop]";

        assertThat(failureOf(statement)).as("the statement is refused").isInstanceOfSatisfying(
                XmlaRefusedException.class,
                refused -> assertThat(refused.errors()).as("one error").containsExactly(new XmlaRefusedException.Error(
                        0xC10E0002L, "Query (2, 13) Parser: The syntax for '[Shop]' is incorrect. (" + statement
                                + ").")));
    }

    @Test
    void aStatementThatEndsTooSoonKeepsItsFailure() {
        assertThat(failureOf("SELECT {[Measures].[Revenue]} ON 0 FROM")).as("the statement fails")
                .isNotNull().isNotInstanceOf(XmlaRefusedException.class);
    }
}
