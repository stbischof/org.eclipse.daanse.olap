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
 *   Stefan Bischof (bipolis.org) - initial
 */
package org.eclipse.daanse.olap.itests.function.vba;

import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.on;

import java.util.Locale;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * FormatNumber, FormatPercent and FormatCurrency read each option from its own argument, with VBA's tristates
 * (-2 default, -1 true, 0 false), in the locale of the connection.
 */
class FormatFunctionsTest {

    static final World SHOP = World.of(Olap.catalog("Shop")
            .cube("Sales", c -> c.dimension("Store", d -> d.hierarchy(h -> h.level("City"))).measure("Amount"))
            .build(), store -> store.fact("Sales").at("Store", "Berlin").value("Amount", 1).add());

    @AfterAll
    static void close() {
        SHOP.close();
    }

    static String query(String expression) {
        return "WITH MEMBER [Measures].[T] AS '" + expression + "' SELECT {[Measures].[T]} ON 0 FROM [Sales]";
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "FormatNumber(1234.5, 2) | 1,234.50",
            "FormatNumber(-5, 0, -2, -1) | (5)",
            "FormatNumber(1234.5, 1, -2, -2, 0) | 1234.5",
            "FormatNumber(0.5, 2, 0) | .50",
            "FormatPercent(0.125, 1) | 12.5%",
            "FormatPercent(-0.125, 1, -2, -1) | (12.5%)",
            "FormatCurrency(1234.5, 2, -2, -2, -1) | $1,234.50",
            "FormatCurrency(1234.5, 2, -2, -2, 0) | $1234.50",
            "FormatCurrency(-5, 0, -2, -1) | ($5)" })
    void eachOptionReadsItsOwnArgument(String expression, String expected) {
        assertThatMdx(SHOP.run(query(expression), Locale.US)).cell(on("Measures", "T")).hasValue(expected);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = { "FormatNumber(1234.5, 2) | 1.234,50", "FormatPercent(0.125, 1) | 12,5_%" })
    void theNumberFollowsTheLocaleOfTheConnection(String expression, String expected) {
        // German puts a no-break space (U+00A0) before the percent sign; written _ here
        assertThatMdx(SHOP.run(query(expression), Locale.GERMANY)).cell(on("Measures", "T"))
                .hasValue(expected.replace('_', '\u00a0'));
    }
}
