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
package org.eclipse.daanse.olap.itests.function.time;

import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.on;

import java.time.Clock;
import java.time.YearMonth;
import java.time.ZoneId;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.model.CatalogDef;
import org.eclipse.daanse.olap.metadata.model.LevelKind;
import org.eclipse.daanse.olap.testkit.world.OlapExtension;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/**
 * CurrentDateMember(hierarchy, format[, EXACT|BEFORE|AFTER]) turns the start time of the query into a unique
 * name with the VB format and looks it up in that hierarchy only; without a hit, EXACT gives the null
 * member, BEFORE the member before, AFTER the one after -- among the members of the same parent, as Mondrian
 * finds them: in December no month of the year comes after the one asked for, in January none before.
 *
 * <pre>
 * Time: Year > Month, every month from the year before the query's to the year after, except the query's month;
 * Other: the same months
 * </pre>
 *
 * The world's clock is fixed: a query starts in June, or in the month a test names.
 */
class CurrentDateMemberTest {

    private static final YearMonth NOW = YearMonth.of(2026, 6);

    private static final CatalogDef SHOP = Olap.catalog("Shop")
            .cube("Sales", c -> c
                    .dimension("Time", d -> d.time().hierarchy(h -> h.noAllMember().level("Year", l -> l.kind(LevelKind.TIME_YEARS))
                            .level("Month", l -> l.kind(LevelKind.TIME_MONTHS))))
                    // with an All member: without one its default member would be its first month, and no
                    // cell of Time alone would meet the fact
                    .dimension("Other", d -> d.time().hierarchy(h -> h.allMember("All Other").level("Year", l -> l.kind(LevelKind.TIME_YEARS))
                            .level("Month", l -> l.kind(LevelKind.TIME_MONTHS))))
                    .measure("X"))
            .build();

    @RegisterExtension
    static OlapExtension olap = OlapExtension.of(startingIn(NOW));

    /** The world whose queries start in that month, which is the gap among its months. */
    private static World startingIn(YearMonth now) {
        ZoneId zone = ZoneId.of("Europe/Berlin");
        return World.of(SHOP, store -> {
            for (YearMonth ym = now.minusYears(1).withMonth(1); !ym.isAfter(now.plusYears(1).withMonth(12)); ym = ym.plusMonths(1)) {
                if (ym.equals(now)) {
                    continue;   // the gap: no member for this month
                }
                store.members("Time").add(ym.getYear(), ym.getMonthValue());
                store.members("Other").add(ym.getYear(), ym.getMonthValue());
            }
            store.fact("Sales").at("Time", now.minusMonths(1).getYear(), now.minusMonths(1).getMonthValue())
                    .at("Other", now.minusMonths(1).getYear(), now.minusMonths(1).getMonthValue()).value("X", 5).add();
        }).clock(Clock.fixed(now.atDay(15).atTime(12, 0).atZone(zone).toInstant(), zone));
    }

    // the VB format: letters that are format codes (m, y, d ...) and the dot are escaped with a backslash
    private static final String FORMAT = "\"[Ti\\me]\\.[Ti\\me]\\.[yyyy]\\.[m]\"";

    private static String name(YearMonth ym) {
        return "[Time].[Time].[" + ym.getYear() + "].[" + ym.getMonthValue() + "]";
    }

    private static String asked(String formula) {
        return "WITH MEMBER [Measures].[Asked] AS '" + formula + "' SELECT {[Measures].[Asked]} ON 0 FROM [Sales]";
    }

    /** Without a hit: EXACT the null member, BEFORE the member before, AFTER the one after. */
    @Test
    void exactBeforeAndAfter(World world) {
        assertThatMdx(world.run(asked("CurrentDateMember([Time].[Time], " + FORMAT + ").UniqueName"))).cell(on("Measures", "Asked")).isEmpty();
        assertThatMdx(world.run(asked("CurrentDateMember([Time].[Time], " + FORMAT + ", EXACT).UniqueName"))).cell(on("Measures", "Asked")).isEmpty();
        assertThatMdx(world.run(asked("CurrentDateMember([Time].[Time], " + FORMAT + ", BEFORE).UniqueName"))).cell(on("Measures", "Asked")).hasValue(name(NOW.minusMonths(1)));
        assertThatMdx(world.run(asked("CurrentDateMember([Time].[Time], " + FORMAT + ", AFTER).UniqueName"))).cell(on("Measures", "Asked")).hasValue(name(NOW.plusMonths(1)));
    }

    /** In Ytd, a null member gives an empty cell, not an error; the type is a member of the hierarchy. */
    @Test
    void inYtdANullMemberGivesAnEmptyCell(World world) {
        assertThatMdx(world.run(asked("Sum(Ytd(CurrentDateMember([Time].[Time], " + FORMAT + ")), [Measures].[X])"))).cell(on("Measures", "Asked")).isEmpty();
        assertThatMdx(world.run(asked("Sum(Ytd(CurrentDateMember([Time].[Time], " + FORMAT + ", BEFORE)), [Measures].[X])"))).cell(on("Measures", "Asked")).hasValue(5);
    }

    /** Only the hierarchy given is searched: a name that only exists in another one is no hit. */
    @Test
    void onlyTheHierarchyGivenIsSearched(World world) {
        String otherFormat = "\"[Ot\\her]\\.[Ot\\her]\\.[yyyy]\\.[m]\"";

        assertThatMdx(world.run(asked("CurrentDateMember([Time].[Time], " + otherFormat + ", BEFORE).UniqueName"))).cell(on("Measures", "Asked")).isEmpty();
    }

    /** A dimension stands for its default hierarchy. */
    @Test
    void aDimensionStandsForItsDefaultHierarchy(World world) {
        assertThatMdx(world.run(asked("CurrentDateMember([Time], " + FORMAT + ", BEFORE).UniqueName"))).cell(on("Measures", "Asked")).hasValue(name(NOW.minusMonths(1)));
    }

    /** In December no month of the year comes after it: AFTER gives the null member; BEFORE November. */
    @Test
    void inDecemberNoMonthOfTheYearComesAfter() {
        YearMonth december = YearMonth.of(2026, 12);
        try (World world = startingIn(december)) {
            assertThatMdx(world.run(asked("CurrentDateMember([Time].[Time], " + FORMAT + ", AFTER).UniqueName"))).cell(on("Measures", "Asked")).isEmpty();
            assertThatMdx(world.run(asked("CurrentDateMember([Time].[Time], " + FORMAT + ", BEFORE).UniqueName"))).cell(on("Measures", "Asked")).hasValue(name(december.minusMonths(1)));
        }
    }

    /** In January no month of the year comes before it: BEFORE gives the null member; AFTER February. */
    @Test
    void inJanuaryNoMonthOfTheYearComesBefore() {
        YearMonth january = YearMonth.of(2027, 1);
        try (World world = startingIn(january)) {
            assertThatMdx(world.run(asked("CurrentDateMember([Time].[Time], " + FORMAT + ", BEFORE).UniqueName"))).cell(on("Measures", "Asked")).isEmpty();
            assertThatMdx(world.run(asked("CurrentDateMember([Time].[Time], " + FORMAT + ", AFTER).UniqueName"))).cell(on("Measures", "Asked")).hasValue(name(january.plusMonths(1)));
        }
    }

    /** A format whose text is no member name (an unclosed bracket): an error cell naming the format. */
    @Test
    void aFormatThatGivesNoMemberNameFails(World world) {
        assertThatMdx(world.run(asked("CurrentDateMember([Time].[Time], \"[yyyy\").UniqueName"))).cell(on("Measures", "Asked")).hasErrorContaining("[yyyy");
    }
}
