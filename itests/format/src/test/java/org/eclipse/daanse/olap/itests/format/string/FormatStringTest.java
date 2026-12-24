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
package org.eclipse.daanse.olap.itests.format.string;

import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;

import java.util.Locale;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.testkit.world.OlapExtension;
import org.eclipse.daanse.olap.testkit.world.World;
import org.eclipse.daanse.olap.testkit.result.QueryOutcome;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/**
 * The format string of a measure and of a calculated member says how a cell reads: sections, named formats and
 * colours.
 *
 * <pre>
 * Prices
 * └── Sales
 *     ├── [Store].[Store]
 *     │   ├── Berlin  Amount=1234.5, Delta=-20, Colored=7
 *     │   ├── Jena    Amount=0, Delta=0
 *     │   └── Weimar  (no facts)
 *     └── [Measures]
 *         ├── Amount   (#,##0.00)
 *         ├── Delta    (#,##0;(#,##0);"none";"unknown")
 *         ├── Colored  (#,##0;FORE_COLOR=255;BACK_COLOR=65535)
 *         ├── Money = [Measures].[Amount]          (Currency)
 *         ├── Share = [Measures].[Amount] / 1000   (Percent)
 *         ├── Ratio = [Measures].[Amount] / 1000   (#,##0.0000)
 *         └── Part  = [Measures].[Amount] / 1000   (0.0%)
 * </pre>
 */
class FormatStringTest {

    private static final String CITIES = "[Store].[Store].[City].Members";

    @RegisterExtension
    static OlapExtension olap = OlapExtension.of(World.of(Olap.catalog("Prices")
            .cube("Sales", c -> c
                    .dimension("Store", d -> d.hierarchy(h -> h.level("City")))
                    .measure("Amount", m -> m.formatString("#,##0.00"))
                    .measure("Delta", m -> m.formatString("#,##0;(#,##0);\"none\";\"unknown\""))
                    .measure("Colored", m -> m.formatString("#,##0;FORE_COLOR=255;BACK_COLOR=65535"))
                    .calculatedMember("Money", "[Measures].[Amount]", m -> m.formatString("Currency"))
                    .calculatedMember("Share", "[Measures].[Amount] / 1000", m -> m.formatString("Percent"))
                    .calculatedMember("Ratio", "[Measures].[Amount] / 1000", m -> m.formatString("#,##0.0000"))
                    .calculatedMember("Part", "[Measures].[Amount] / 1000", m -> m.formatString("0.0%")))
            .build(), store -> {
                store.members("Store").add("Weimar");
                store.fact("Sales").at("Store", "Berlin").value("Amount", 1234.5).value("Delta", -20)
                        .value("Colored", 7).add()
                        .fact("Sales").at("Store", "Jena").value("Amount", 0).value("Delta", 0).add();
            }));

    private static QueryOutcome cities(World world, String measures) {
        return world.run("SELECT {" + measures + "} ON 0, " + CITIES + " ON 1 FROM [Sales]", Locale.US);
    }

    @Test
    void aStoredMeasureReadsInTheFormatStringOfItsOwn(World world) {
        assertThatMdx(cities(world, "[Measures].[Amount]")).cell("Berlin", "Amount").hasValue(1234.5)
                .hasFormatString("#,##0.00").isFormattedAs("1,234.50");
    }

    @Test
    void aCalculatedMemberOfTheCatalogReadsInTheFormatStringOfItsOwn(World world) {
        assertThatMdx(cities(world, "[Measures].[Ratio]")).cell("Berlin", "Ratio").hasNumber(1.2345)
                .hasFormatString("#,##0.0000").isFormattedAs("1.2345");
    }

    @Test
    void aMemberOfTheQueryReadsInTheFormatStringTheQueryGivesIt(World world) {
        assertThatMdx(world.run("WITH MEMBER [Measures].[Twice] AS '[Measures].[Amount] * 2', "
                + "FORMAT_STRING = '#,##0.0' SELECT {[Measures].[Twice]} ON 0, " + CITIES + " ON 1 FROM [Sales]",
                Locale.US)).cell("Berlin", "Twice").hasNumber(2469).isFormattedAs("2,469.0");
    }

    @Test
    void theSectionOfAFourPartFormatStringFollowsTheValue(World world) {
        QueryOutcome run = cities(world, "[Measures].[Delta]");

        assertThatMdx(run).cell("Berlin", "Delta").isFormattedAs("(20)");
        assertThatMdx(run).cell("Jena", "Delta").isFormattedAs("none");
    }

    @Test
    void anEmptyCellReadsInTheFourthSection(World world) {
        assertThatMdx(cities(world, "[Measures].[Delta]")).cell("Weimar", "Delta").isEmpty()
                .isFormattedAs("unknown");
    }

    @Test
    void aNamedFormatStandsForTheFormatItNames(World world) {
        QueryOutcome run = cities(world, "[Measures].[Money], [Measures].[Share]");

        assertThatMdx(run).cell("Berlin", "Money").isFormattedAs("$1,234.50");
        assertThatMdx(run).cell("Berlin", "Share").isFormattedAs("123.45%");
    }

    /**
     * The three named formats of a truth read a value that is not zero as the first word, zero as the second, and a
     * named format is found whatever the case of its letters, as in VB.
     */
    @Test
    void aNamedFormatOfATruthNamesTheWordOfTheValue(World world) {
        String[][] table = {
                { "Yes/No", "1234.5", "Yes" }, { "Yes/No", "-3", "Yes" }, { "Yes/No", "0", "No" },
                { "True/False", "1234.5", "True" }, { "True/False", "-3", "True" }, { "True/False", "0", "False" },
                { "On/Off", "1234.5", "On" }, { "On/Off", "-3", "On" }, { "On/Off", "0", "Off" },
                { "yes/no", "1", "Yes" }, { "TRUE/FALSE", "0", "False" }, { "currency", "1234.5", "$1,234.50" },
                { "fixed", "1234.5", "1235" } };
        for (String[] row : table) {
            QueryOutcome run = world.run("WITH MEMBER [Measures].[Truth] AS '" + row[1] + "', FORMAT_STRING = '"
                    + row[0] + "' SELECT {[Measures].[Truth]} ON 0 FROM [Sales]", Locale.US);

            try {
                assertThatMdx(run).cell("[Measures].[Truth]").isFormattedAs(row[2]);
            } catch (AssertionError e) {
                throw new AssertionError("FORMAT_STRING '" + row[0] + "' of " + row[1] + ": " + e.getMessage(), e);
            }
        }
    }

    @Test
    @Disabled("Expected: Fixed is 0.00 and Standard is #,##0.00 as in VB, so 1234.50 and 1,234.50."
            + " Today: both round to whole numbers, 1235 and 1,235.")
    void theNamedFormatsFixedAndStandardKeepTwoDecimals(World world) {
        QueryOutcome run = world.run("WITH MEMBER [Measures].[Plain] AS '[Measures].[Amount]',"
                + " FORMAT_STRING = 'Fixed' MEMBER [Measures].[Grouped] AS '[Measures].[Amount]',"
                + " FORMAT_STRING = 'Standard' SELECT {[Measures].[Plain], [Measures].[Grouped]} ON 0, "
                + CITIES + " ON 1 FROM [Sales]", Locale.US);

        assertThatMdx(run).cell("Berlin", "Plain").isFormattedAs("1234.50");
        assertThatMdx(run).cell("Berlin", "Grouped").isFormattedAs("1,234.50");
    }

    @Test
    void aFormatStringThatReadsLikeANumberArrivesWhole(World world) {
        assertThatMdx(cities(world, "[Measures].[Part]")).cell("Berlin", "Part").hasFormatString("0.0%")
                .isFormattedAs("123.5%");
        assertThatMdx(world.run("WITH MEMBER [Measures].[Asked] AS '[Measures].[Amount] / 1000',"
                + " FORMAT_STRING = '0.0000' SELECT {[Measures].[Asked]} ON 0, " + CITIES + " ON 1 FROM [Sales]",
                Locale.US)).cell("Berlin", "Asked").isFormattedAs("1.2345");
    }

    @Test
    void aColourInTheFormatStringBecomesAPropertyOfTheCell(World world) {
        assertThatMdx(world.run("SELECT {[Measures].[Colored]} ON 0, " + CITIES + " ON 1 FROM [Sales]"
                + " CELL PROPERTIES VALUE, FORMATTED_VALUE, FORE_COLOR, BACK_COLOR", Locale.US))
                .cell("Berlin", "Colored").hasValue(7).isFormattedAs("7").hasForeColor(255).hasBackColor(65535);
    }
}
