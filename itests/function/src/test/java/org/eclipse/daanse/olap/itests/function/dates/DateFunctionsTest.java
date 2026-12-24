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
package org.eclipse.daanse.olap.itests.function.dates;

import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.on;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Locale;

import org.eclipse.daanse.olap.api.DataType;
import org.eclipse.daanse.olap.function.services.standard.StandardFunctions;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.testkit.world.MdxAssert;
import org.eclipse.daanse.olap.testkit.world.OlapExtension;
import org.eclipse.daanse.olap.testkit.world.World;
import org.eclipse.daanse.olap.testkit.result.Expect;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The VBA date and time functions over MDX, with a clock that stands still and a connection locale.
 *
 * <pre>
 * clock: 2024-03-15 14:30:45 Europe/Berlin (a Friday)      [Measures].[Empty] = a cell without a fact
 * D = 2024-03-15 00:00 (DateSerial)   T = 2024-01-15 10:30:00, U = 2024-02-20 14:45:30 (CDate of ISO text)
 * </pre>
 */
class DateFunctionsTest {

    static final ZoneId BERLIN = ZoneId.of("Europe/Berlin");
    static final LocalDateTime NOW = LocalDateTime.of(2024, 3, 15, 14, 30, 45);

    @RegisterExtension
    static OlapExtension olap = OlapExtension.of(World.of(Olap.catalog("Shop")
            .cube("Sales", c -> c
                    .dimension("H", d -> d.hierarchy(h -> h.allMember("All H").level("H")))
                    .measure("X")
                    .calculatedMember("Empty", "([Measures].[X], [H].[H].[h2])", m -> m.hierarchy("[Measures]")))
            .build(), store -> {
                store.fact("Sales").at("H", "h1").value("X", 1).add();
                store.members("H").add("h2");   // after the facts, so h2 is the member without one
            }).clock(Clock.fixed(NOW.atZone(BERLIN).toInstant(), BERLIN)));

    static final String D = "DateSerial(2024, 3, 15)";
    static final String T = "CDate(\"2024-01-15T10:30:00\")";
    static final String U = "CDate(\"2024-02-20T14:45:30\")";
    static final String E = "[Measures].[Empty]";

    private static String asked(String formula) {
        return "WITH MEMBER [Measures].[Asked] AS '" + formula + "' SELECT {[Measures].[Asked]} ON 0 FROM [Sales]";
    }

    private static String expand(String call) {
        return call.replace("<D>", D).replace("<T>", T).replace("<U>", U).replace("<E>", E);
    }

    private static void value(World world, String call, Object expected) {
        assertThatMdx(world.run(asked(expand(call)))).cell(on("Measures", "Asked")).hasValue(expected);
    }

    private static void value(World world, Locale locale, String call, Object expected) {
        assertThatMdx(world.run(asked(expand(call)), locale)).cell(on("Measures", "Asked")).hasValue(expected);
    }

    private static void error(World world, String call, String... parts) {
        var cell = assertThatMdx(world.run(asked(expand(call)))).cell(on("Measures", "Asked"));
        for (String part : parts) {
            cell.hasErrorContaining(part);
        }
    }

    private static LocalDateTime at(int y, int m, int d, int h, int n, int s) {
        return LocalDateTime.of(y, m, d, h, n, s);
    }

    // ---- 001 a date from VBA is a date for Format and Year ----------------------------------

    /** Format sees the VBA date as a date; Year is a number in the standard number format. */
    @Test
    void aVbaDateIsADate(World world) {
        value(world, Locale.ENGLISH, "Format(<D>, \"Long Date\")", "Friday, March 15, 2024");
        value(world, "Year(<D>)", 2024);
        assertThatMdx(world.run("SELECT {[Measures].[Y]} ON 0 FROM [Sales] WHERE [Measures].[X]".replace("[Measures].[Y]", "[Measures].[Asked]")
                .replace("SELECT", "WITH MEMBER [Measures].[Asked] AS 'Year(" + D + ")' SELECT").replace(" WHERE [Measures].[X]", "")))
                .cell(on("Measures", "Asked")).matches(Expect.formatted("2,024"));
    }

    // ---- 002 an empty argument gives an empty cell ------------------------------------

    @ParameterizedTest
    @ValueSource(strings = { "Year(<E>)", "Month(<E>)", "Day(<E>)", "Hour(<E>)", "Minute(<E>)", "Second(<E>)",
            "DateValue(<E>)", "TimeValue(<E>)", "DateSerial(<E>, 1, 1)", "DateSerial(2024, <E>, 1)", "TimeSerial(<E>, 0, 0)",
            "DateAdd(\"d\", 1, <E>)", "DateAdd(\"d\", <E>, <D>)", "DateDiff(\"d\", <E>, <D>)", "DateDiff(\"d\", <D>, <E>)",
            "DatePart(\"d\", <E>)", "Weekday(<E>)", "Weekday(<D>, <E>)", "WeekdayName(<E>)", "MonthName(<E>)",
            "FormatDateTime(<E>)", "FormatDateTime(<E>, 1)", "CDate(<E>)" })
    void anEmptyArgumentGivesAnEmptyCell(String call, World world) {
        assertThatMdx(world.run(asked(expand(call)))).cell(on("Measures", "Asked")).isEmpty();
    }

    // ---- 003 DateSerial and TimeSerial carry over like VBA ---------------------------------

    @ParameterizedTest
    @CsvSource(delimiter = ';', value = {
            "DateSerial(2024, 13, 1)   ; 2025-01-01T00:00:00",
            "DateSerial(2024, 3, 0)    ; 2024-02-29T00:00:00",
            "DateSerial(2024, 3, 32)   ; 2024-04-01T00:00:00",
            "DateSerial(2024, -1, 1)   ; 2023-11-01T00:00:00",
            "DateSerial(2024, 1, -1)   ; 2023-12-30T00:00:00",
            "DateSerial(2024, 0, 1)    ; 2023-12-01T00:00:00",
            "DateSerial(24, 1, 1)      ; 2024-01-01T00:00:00",
            "DateSerial(29, 1, 1)      ; 2029-01-01T00:00:00",
            "DateSerial(30, 1, 1)      ; 1930-01-01T00:00:00",
            "DateSerial(99, 12, 31)    ; 1999-12-31T00:00:00",
            "DateSerial(100, 1, 1)     ; 0100-01-01T00:00:00",
            "TimeSerial(0, 90, 0)      ; 1970-01-01T01:30:00",
            "TimeSerial(25, 0, 0)      ; 1970-01-02T01:00:00",
            "TimeSerial(1, -30, 0)     ; 1970-01-01T00:30:00",
            "TimeSerial(0, 0, 61)      ; 1970-01-01T00:01:01",
            "TimeSerial(-1, 0, 0)      ; 1969-12-31T23:00:00",
            "TimeSerial(12, 30, 15)    ; 1970-01-01T12:30:15" })
    void serialsCarryOver(String call, String expected, World world) {
        value(world, call, LocalDateTime.parse(expected));
    }

    // ---- 004 DateAdd ----------------------------------------------------------------------

    @ParameterizedTest
    @CsvSource(delimiter = ';', value = {
            "DateAdd(\"yyyy\", 1, <T>)   ; 2025-01-15T10:30:00",
            "DateAdd(\"q\", 1, <T>)      ; 2024-04-15T10:30:00",
            "DateAdd(\"m\", 1, DateSerial(2024, 1, 31)) ; 2024-02-29T00:00:00",
            "DateAdd(\"m\", -1, DateSerial(2024, 3, 31)) ; 2024-02-29T00:00:00",
            "DateAdd(\"y\", 1, <T>)      ; 2024-01-16T10:30:00",
            "DateAdd(\"d\", 1, <T>)      ; 2024-01-16T10:30:00",
            "DateAdd(\"w\", 1, <T>)      ; 2024-01-16T10:30:00",
            "DateAdd(\"ww\", 1, <T>)     ; 2024-01-22T10:30:00",
            "DateAdd(\"h\", 1, <T>)      ; 2024-01-15T11:30:00",
            "DateAdd(\"n\", 1, <T>)      ; 2024-01-15T10:31:00",
            "DateAdd(\"s\", 1, <T>)      ; 2024-01-15T10:30:01",
            "DateAdd(\"d\", -1, <T>)     ; 2024-01-14T10:30:00",
            "DateAdd(\"h\", -11, <T>)    ; 2024-01-14T23:30:00",
            "DateAdd(\"d\", 0.5, <T>)    ; 2024-01-15T22:30:00",
            "DateAdd(\"h\", 1.5, <T>)    ; 2024-01-15T12:00:00",
            "DateAdd(\"D\", 1, <T>)      ; 2024-01-16T10:30:00",
            "DateAdd(\"YYYY\", 1, <T>)   ; 2025-01-15T10:30:00",
            "DateAdd(\"Ww\", 1, <T>)     ; 2024-01-22T10:30:00",
            "DateAdd(\"d\", 1, DateSerial(2024, 2, 28)) ; 2024-02-29T00:00:00",
            "DateAdd(\"yyyy\", 1, DateSerial(2024, 2, 29)) ; 2025-02-28T00:00:00" })
    void dateAdd(String call, String expected, World world) {
        value(world, call, LocalDateTime.parse(expected));
    }

    /** An unknown interval is an error cell that names the function and the intervals. */
    @Test
    void dateAddWithAnUnknownInterval(World world) {
        error(world, "DateAdd(\"x\", 1, <T>)", "DateAdd", "yyyy");
        error(world, "DateAdd(\"\", 1, <T>)", "DateAdd");
    }

    // ---- 005 DateDiff counts crossed boundaries, positive when the second date is later -----

    @ParameterizedTest
    @CsvSource(delimiter = ';', value = {
            "DateDiff(\"h\", <T>, <U>)     ; 868",
            "DateDiff(\"h\", <U>, <T>)     ; -868",
            "DateDiff(\"n\", <T>, <U>)     ; 52095",
            "DateDiff(\"s\", <T>, <U>)     ; 3125730",
            "DateDiff(\"d\", <T>, <U>)     ; 36",
            "DateDiff(\"y\", <T>, <U>)     ; 36",
            "DateDiff(\"w\", <T>, <U>)     ; 5",
            "DateDiff(\"ww\", <T>, <U>)    ; 5",
            "DateDiff(\"m\", <T>, <U>)     ; 1",
            "DateDiff(\"m\", CDate(\"2023-12-15T00:00:00\"), <U>) ; 2",
            "DateDiff(\"q\", CDate(\"2023-12-15T00:00:00\"), <U>) ; 1",
            "DateDiff(\"yyyy\", CDate(\"2023-12-31T23:59:59\"), CDate(\"2024-01-01T00:00:00\")) ; 1",
            "DateDiff(\"m\", CDate(\"2024-01-31T00:00:00\"), CDate(\"2024-02-01T00:00:00\")) ; 1",
            "DateDiff(\"d\", CDate(\"2024-01-15T23:59:59\"), CDate(\"2024-01-16T00:00:00\")) ; 1",
            "DateDiff(\"h\", CDate(\"2024-01-15T10:59:59\"), CDate(\"2024-01-15T11:00:00\")) ; 1",
            "DateDiff(\"d\", CDate(\"2024-03-30T12:00:00\"), CDate(\"2024-03-31T12:00:00\")) ; 1",
            "DateDiff(\"h\", CDate(\"2024-03-30T12:00:00\"), CDate(\"2024-03-31T12:00:00\")) ; 24",
            "DateDiff(\"d\", <T>, <T>)     ; 0",
            "DateDiff(\"ww\", CDate(\"2024-01-06T00:00:00\"), CDate(\"2024-01-07T00:00:00\")) ; 1",
            "DateDiff(\"ww\", CDate(\"2024-01-06T00:00:00\"), CDate(\"2024-01-07T00:00:00\"), 2) ; 0",
            "DateDiff(\"ww\", CDate(\"2024-01-06T00:00:00\"), CDate(\"2024-01-07T00:00:00\"), 2, 1) ; 0" })
    void dateDiff(String call, double expected, World world) {
        value(world, call, expected);
    }

    @ParameterizedTest
    @ValueSource(strings = { "DateDiff(\"d\", <T>)", "DateDiff(\"d\", <T>, <U>, 1, 1, 1)", "DateDiff()" })
    void dateDiffWithTheWrongNumberOfArguments(String call, World world) {
        MdxAssert.that(world, asked(expand(call))).fails().withMessageContaining("DateDiff");
    }

    // ---- 006 calendar weeks ----------------------------------------------------------------

    @ParameterizedTest
    @CsvSource(delimiter = ';', value = {
            "DatePart(\"ww\", DateSerial(2021, 1, 1), 1, 1) ; 1",
            "DatePart(\"ww\", DateSerial(2021, 1, 1), 1, 2) ; 53",
            "DatePart(\"ww\", DateSerial(2021, 1, 1), 1, 3) ; 52",
            "DatePart(\"ww\", DateSerial(2021, 1, 1), 1)    ; 1",
            "DatePart(\"ww\", DateSerial(2021, 1, 1))       ; 1",
            "DatePart(\"ww\", DateSerial(2024, 12, 31))     ; 53",
            "DatePart(\"w\", DateSerial(2024, 1, 1))        ; 2",
            "DatePart(\"w\", DateSerial(2024, 1, 1), 2)     ; 1",
            "DatePart(\"w\", DateSerial(2024, 1, 1), 3)     ; 7",
            "DatePart(\"yyyy\", <U>)                        ; 2024",
            "DatePart(\"q\", <U>)                           ; 1",
            "DatePart(\"m\", <U>)                           ; 2",
            "DatePart(\"y\", <U>)                           ; 51",
            "DatePart(\"d\", <U>)                           ; 20",
            "DatePart(\"h\", <U>)                           ; 14",
            "DatePart(\"n\", <U>)                           ; 45",
            "DatePart(\"s\", <U>)                           ; 30",
            "DatePart(\"WW\", DateSerial(2021, 1, 1))       ; 1" })
    void datePart(String call, double expected, World world) {
        value(world, call, expected);
    }

    /** vbUseSystem takes the first day of the week from the connection locale. */
    @Test
    void datePartWeekUnderTheConnectionLocale(World world) {
        value(world, Locale.GERMANY, "DatePart(\"w\", DateSerial(2024, 1, 1), 0)", 1.0);
        value(world, Locale.US, "DatePart(\"w\", DateSerial(2024, 1, 1), 0)", 2.0);
        value(world, Locale.GERMANY, "DateDiff(\"ww\", CDate(\"2024-01-06T00:00:00\"), CDate(\"2024-01-07T00:00:00\"), 0)", 0.0);
        value(world, Locale.US, "DateDiff(\"ww\", CDate(\"2024-01-06T00:00:00\"), CDate(\"2024-01-07T00:00:00\"), 0)", 1.0);
    }

    @Test
    void datePartOutsideTheRanges(World world) {
        error(world, "DatePart(\"ww\", <D>, 1, 4)", "DatePart");
        error(world, "DatePart(\"ww\", <D>, 1, -1)", "DatePart");
        error(world, "DatePart(\"w\", <D>, 8)", "DatePart");
        error(world, "DatePart(\"x\", <D>)", "DatePart", "yyyy");
        error(world, "DateDiff(\"ww\", <T>, <U>, 1, 4)", "DateDiff");
        error(world, "DateDiff(\"ww\", <T>, <U>, 9)", "DateDiff");
    }

    // ---- 007 Weekday -------------------------------------------------------------------------

    @ParameterizedTest
    @CsvSource(delimiter = ';', value = {
            "Weekday(DateSerial(2024, 1, 1))     ; 2",
            "Weekday(DateSerial(2024, 1, 7))     ; 1",
            "Weekday(DateSerial(2024, 1, 6))     ; 7",
            "Weekday(DateSerial(2024, 1, 1), 1)  ; 2",
            "Weekday(DateSerial(2024, 1, 1), 2)  ; 1",
            "Weekday(DateSerial(2024, 1, 1), 3)  ; 7",
            "Weekday(DateSerial(2024, 1, 1), 7)  ; 3",
            "Weekday(<U>, 2)                     ; 2" })
    void weekday(String call, double expected, World world) {
        value(world, call, expected);
    }

    @Test
    void weekdayUnderTheConnectionLocaleAndOutsideTheRange(World world) {
        value(world, Locale.GERMANY, "Weekday(DateSerial(2024, 1, 1), 0)", 1.0);
        value(world, Locale.US, "Weekday(DateSerial(2024, 1, 1), 0)", 2.0);
        error(world, "Weekday(<D>, 8)", "Weekday");
        error(world, "Weekday(<D>, -1)", "Weekday");
    }

    // ---- 008 WeekdayName and MonthName in the language of the connection ----------------------

    @ParameterizedTest
    @CsvSource(delimiter = ';', value = {
            "en ; MonthName(3)             ; March",
            "en ; MonthName(3, 1 = 1)      ; Mar",
            "en ; MonthName(3, 1 = 0)      ; March",
            "de ; MonthName(3)             ; März",
            "de ; MonthName(12)            ; Dezember",
            "en ; WeekdayName(1)           ; Sunday",
            "en ; WeekdayName(1, 1 = 1)    ; Sun",
            "en ; WeekdayName(2, 1 = 0, 1) ; Monday",
            "en ; WeekdayName(1, 1 = 0, 2) ; Monday",
            "en ; WeekdayName(7, 1 = 0, 2) ; Sunday",
            "de ; WeekdayName(2)           ; Montag",
            "de ; WeekdayName(1, 1 = 0, 0) ; Montag",
            "en ; WeekdayName(1, 1 = 0, 0) ; Sunday" })
    void namesOfDaysAndMonths(String language, String call, String expected, World world) {
        // a locale with a country: the first day of the week comes from the country (a bare "de" gives Sunday)
        value(world, Locale.forLanguageTag(language.equals("de") ? "de-DE" : "en-US"), call, expected);
    }

    @ParameterizedTest
    @ValueSource(strings = { "MonthName(13)", "MonthName(0)", "MonthName(-1)", "WeekdayName(8)", "WeekdayName(0)", "WeekdayName(1, 1 = 0, 8)" })
    void namesOutsideTheRange(String call, World world) {
        error(world, call, call.substring(0, call.indexOf('(')));
    }

    // ---- 009 FormatDateTime ------------------------------------------------------------------

    @ParameterizedTest
    @CsvSource(delimiter = ';', value = {
            "en-US ; FormatDateTime(<U>)                         ; 2/20/24, 2:45:30 PM",
            "en-US ; FormatDateTime(<U>, 0)                      ; 2/20/24, 2:45:30 PM",
            "en-US ; FormatDateTime(<D>, 0)                      ; 3/15/24",
            "en-US ; FormatDateTime(TimeSerial(14, 30, 0), 0)    ; 2:30:00 PM",
            "en-US ; FormatDateTime(<D>, 1)                      ; Friday, March 15, 2024",
            "en-US ; FormatDateTime(<D>, 2)                      ; 3/15/24",
            "en-US ; FormatDateTime(<U>, 3)                      ; 2:45:30 PM",
            "en-US ; FormatDateTime(<U>, 4)                      ; 14:45",
            "de-DE ; FormatDateTime(<D>, 1)                      ; Freitag, 15. März 2024",
            "de-DE ; FormatDateTime(<D>, 2)                      ; 15.03.24",
            "de-DE ; FormatDateTime(<U>, 3)                      ; 14:45:30",
            "de-DE ; FormatDateTime(<U>, 4)                      ; 14:45" })
    void formatDateTime(String tag, String call, String expected, World world) {
        // the short and long forms are the locale's own patterns (Java's localized SHORT and LONG), not VBA's
        // US regional defaults with a four-digit year; the midnight and epoch rules of format 0 are VBA's.
        // The narrow no-break space before AM/PM counts as a blank.
        assertThatMdx(world.run(asked(expand(call)), Locale.forLanguageTag(tag))).cell(on("Measures", "Asked"))
                .satisfies(view -> Assertions.assertEquals(expected,
                        String.valueOf(view.value()).replace('\u202F', ' ').replace('\u00A0', ' ')));
    }

    @Test
    void formatDateTimeWithAnUnknownFormat(World world) {
        error(world, "FormatDateTime(<D>, 5)", "FormatDateTime");
    }

    // ---- 010 the clock -----------------------------------------------------------------------

    @Test
    void theClockStandsStill(World world) {
        value(world, "Now()", NOW);
        value(world, "Date()", at(2024, 3, 15, 0, 0, 0));
        value(world, "Time()", at(1970, 1, 1, 14, 30, 45));
        value(world, "Timer()", 14 * 3600.0 + 30 * 60 + 45);
    }

    @ParameterizedTest
    @ValueSource(strings = { "Now(1)", "Date(1)", "Time(1)", "Timer(1)" })
    void theClockTakesNoArgument(String call, World world) {
        MdxAssert.that(world, asked(call)).fails().withMessageContaining(call.substring(0, call.indexOf('(')));
    }

    /** On the day the clocks go forward, Timer still counts the wall clock since midnight. */
    @Test
    void timerOnTheDayTheClocksChange() {
        LocalDateTime afternoon = LocalDateTime.of(2024, 3, 31, 14, 30, 45);
        World world = World.of(Olap.catalog("Shop").cube("Sales", c -> c.dimension("H", d -> d.hierarchy(h -> h.allMember("All H").level("H"))).measure("X")).build(),
                store -> store.fact("Sales").at("H", "h1").value("X", 1).add())
                .clock(Clock.fixed(afternoon.atZone(BERLIN).toInstant(), BERLIN));
        try (world) {
            value(world, "Timer()", 14 * 3600.0 + 30 * 60 + 45);
            value(world, "Now()", afternoon);
            value(world, "Date()", at(2024, 3, 31, 0, 0, 0));
        }
    }

    // ---- 011 DateValue and TimeValue ----------------------------------------------------------

    @ParameterizedTest
    @CsvSource(delimiter = ';', value = {
            "DateValue(<U>)                  ; 2024-02-20T00:00:00",
            "TimeValue(<U>)                  ; 1970-01-01T14:45:30",
            "DateValue(\"2024-03-15\")        ; 2024-03-15T00:00:00",
            "DateValue(\"2024-03-15T14:30:00\") ; 2024-03-15T00:00:00",
            "TimeValue(\"14:30\")             ; 1970-01-01T14:30:00",
            "TimeValue(\"14:30:15\")          ; 1970-01-01T14:30:15",
            "TimeValue(\"2024-03-15T14:30:15\") ; 1970-01-01T14:30:15",
            "DateValue(<D>)                  ; 2024-03-15T00:00:00",
            "TimeValue(<D>)                  ; 1970-01-01T00:00:00" })
    void dateValueAndTimeValue(String call, String expected, World world) {
        value(world, call, LocalDateTime.parse(expected));
    }

    @Test
    void timeValueKeepsFractionsOfASecond(World world) {
        value(world, "TimeValue(CDate(\"2024-03-15T14:30:15.250\"))", LocalDateTime.of(1970, 1, 1, 14, 30, 15, 250_000_000));
    }

    // ---- 012 the parts ------------------------------------------------------------------------

    @ParameterizedTest
    @CsvSource(delimiter = ';', value = {
            "Year(<U>)    ; 2024", "Month(<U>)  ; 2", "Day(<U>)    ; 20", "Hour(<U>)   ; 14", "Minute(<U>) ; 45", "Second(<U>) ; 30",
            "Year(\"2024-02-20T14:45:30\")   ; 2024", "Month(\"2024-02-20\") ; 2", "Day(\"2024-02-20\") ; 20",
            "Hour(\"14:45:30\") ; 14", "Minute(\"14:45:30\") ; 45", "Second(\"14:45:30\") ; 30",
            "Year(Now())  ; 2024", "Month(Now()) ; 3", "Day(Now())  ; 15", "Hour(Now()) ; 14", "Minute(Now()) ; 30", "Second(Now()) ; 45" })
    void theParts(String call, double expected, World world) {
        value(world, call, expected);
    }

    @ParameterizedTest
    @ValueSource(strings = { "Year", "Month", "Day", "Hour", "Minute", "Second" })
    void thePartsMetadata(String name, World world) {
        var metadata = StandardFunctions.standard().getFunctionMetaDatas().stream()
                .filter(m -> m.operationAtom().name().equalsIgnoreCase(name)).toList();
        Assertions.assertEquals(1, metadata.size(), name);
        Assertions.assertEquals(DataType.INTEGER, metadata.get(0).returnCategory(), name);
        Assertions.assertEquals(1, metadata.get(0).parameters().length, name);
        Assertions.assertEquals(DataType.DATE_TIME, metadata.get(0).parameters()[0].dataType(), name);
    }

    // ---- 013 resolution --------------------------------------------------------------------------

    @ParameterizedTest
    @ValueSource(strings = { "CDate(<D>)", "Date()", "DateAdd(\"d\", 1, <D>)", "DateDiff(\"d\", <D>, <U>)", "DateDiff(\"d\", <D>, <U>, 1)",
            "DateDiff(\"d\", <D>, <U>, 1, 1)", "DatePart(\"d\", <D>)", "DatePart(\"d\", <D>, 1)", "DatePart(\"d\", <D>, 1, 1)",
            "DateSerial(2024, 1, 1)", "DateValue(<D>)", "Day(<D>)", "FormatDateTime(<D>)", "FormatDateTime(<D>, 1)",
            "Day(\"2024-03-15\")", "DateAdd(\"d\", 1, \"2024-03-15\")", "Weekday(<D>)", "Weekday(<D>, 2)", "MonthName(3)", "WeekdayName(1)", "WeekdayName(1, 1 = 1)" })
    void theDocumentedFormsResolve(String call, World world) {
        assertThatMdx(world.run(asked(expand(call)))).cell(on("Measures", "Asked")).isNotEmpty();   // reaching the cell is the point: a form that does not resolve fails the query
    }

    @ParameterizedTest
    @ValueSource(strings = { "CDate()", "CDate(<D>, 1)", "Date(1)", "DateAdd(\"d\", 1)", "DateAdd(\"d\", 1, <D>, 1)", "DateDiff(\"d\", <D>)",
            "DatePart(\"d\")", "DatePart(\"d\", <D>, 1, 1, 1)", "DateSerial(2024, 1)", "DateSerial(2024, 1, 1, 1)", "DateValue()", "DateValue(<D>, <D>)",
            "Day()", "Day(<D>, <D>)", "FormatDateTime()", "FormatDateTime(<D>, 1, 1)", "Weekday()", "Weekday(<D>, 1, 1)", "MonthName()", "MonthName(1, 1 = 1, 1)", "WeekdayName()" })
    void otherFormsFailAtResolution(String call, World world) {
        MdxAssert.that(world, asked(expand(call))).fails().withMessageContaining(call.substring(0, call.indexOf('(')));
    }
}
