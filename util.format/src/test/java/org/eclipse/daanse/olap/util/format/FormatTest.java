/*
* This software is subject to the terms of the Eclipse Public License v1.0
* Agreement, available at the following URL:
* http://www.eclipse.org/legal/epl-v10.html.
* You must accept the terms of that agreement to use this software.
*
* Copyright (c) 2002-2018 Hitachi Vantara..  All rights reserved.
*
* ---- All changes after Fork in 2023 ------------------------
*
* Project: Eclipse daanse
*
* Copyright (c) 2024 Contributors to the Eclipse Foundation.
*
* This program and the accompanying materials are made
* available under the terms of the Eclipse Public License 2.0
* which is available at https://www.eclipse.org/legal/epl-2.0/
*
* SPDX-License-Identifier: EPL-2.0
*
* Contributors after Fork in 2023:
*   SmartCity Jena - initial
*   Stefan Bischof (bipolis.org) - initial
*/
package org.eclipse.daanse.olap.util.format;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

import org.assertj.core.api.Assertions;
import org.eclipse.daanse.olap.util.format.internal.BasicFormat;
import org.eclipse.daanse.olap.util.format.internal.FormatConstants;
import org.eclipse.daanse.olap.util.format.internal.JavaFormat;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Unit test for {@link Format}.
 *
 * @author jhyde, Stefan Bischof
 * @since May 26, 2006
 */
class FormatTest {

    public static final char Euro = '\u20AC';
    public static final char Nbsp = '\u202F';
    public static final char EA = '\u00e9'; // e acute
    public static final char UC = '\u00FB'; // u circumflex

    private final FormatLocale localeFra = Format.createLocale('.', // thousandSeparator = ',' in en
            ',', // decimalPlaceholder = '.' in en
            "-", // dateSeparator = "/" in en
            "#", // timeSeparator = ":" in en
            "FF", // currencySymbol = "$" in en
            "#,##0.00FF", // currencyFormat = "$#,##0.##" in en
            List.of("", "Dim", "Lun", "Mar", "Mer", "Jeu", "Ven", "Sam"),
            List.of("", "Dimanche", "Lundi", "Mardi", "Mercredi", "Jeudi", "Vendredi", "Samedi"),
            List.of("Jan", "Fev", "Mar", "Avr", "Mai", "Jui", "Jui", "Aou", "Sep", "Oct", "Nov", "Dec", ""),
            List.of("Janvier", "Fevrier", "Mars", "Avril", "Mai", "Juin", "Juillet", "Aout", "Septembre", "Octobre",
                    "Novembre", "Decembre", ""),
            Locale.FRENCH);

    /** Locale gleaned from Java's German locale. */
    private final FormatLocale localeDe = Format.createLocale(Locale.GERMANY);

    final Number d = new BigDecimal("3141592.653589793");

    // April 29, 1969 at 8:09:06 PM
    final LocalDateTime date = LocalDateTime.of(1969, 4, 29, 20, 9, 6);

    // 06:05:04 am, 7th Sep 2010
    final LocalDateTime date2 = LocalDateTime.of(2010, 9, 7, 6, 5, 4);

    // ---- Static @MethodSource providers ----

    static Stream<Arguments> numberFormatCases() {
        return Stream.of(
                // format, +6, -6, 0, .6, null
                Arguments.of("", "6", "-6", "0", "0.6", ""),
                Arguments.of("0", "6", "-6", "0", "1", ""),
                Arguments.of("0.00", "6.00", "-6.00", "0.00", "0.60", ""),
                Arguments.of("#,##0", "6", "-6", "0", "1", ""),
                Arguments.of("#,##0.00;;;N", "6.00", "-6.00", "0.00", "0.60", "N"),
                Arguments.of("$#,##0;($#,##0)", "$6", "($6)", "$0", "$1", ""),
                Arguments.of("$#,##0.00;($#,##0.00)", "$6.00", "($6.00)", "$0.00", "$0.60", ""),
                Arguments.of("0%", "600%", "-600%", "0%", "60%", ""),
                Arguments.of("0.00%", "600.00%", "-600.00%", "0.00%", "60.00%", ""),
                Arguments.of("0.00E+00", "6.00E+00", "-6.00E+00", "0.00E+00", "6.00E-01", ""),
                Arguments.of("0.00E-00", "6.00E00", "-6.00E00", "0.00E00", "6.00E-01", ""),
                Arguments.of("$#,##0;;\\Z\\e\\r\\o", "$6", "-$6", "Zero", "$1", ""),
                Arguments.of("#,##0.0 USD", "6.0 USD", "-6.0 USD", "0.0 USD", "0.6 USD", ""),
                Arguments.of("General Number", "6", "-6", "0", "0.6", ""),
                Arguments.of("Currency", "$6.00", "($6.00)", "$0.00", "$0.60", ""),
                Arguments.of("Fixed", "6", "-6", "0", "1", ""),
                Arguments.of("Standard", "6", "-6", "0", "1", ""),
                Arguments.of("Percent", "600.00%", "-600.00%", "0.00%", "60.00%", ""),
                Arguments.of("Scientific", "6.00e+00", "-6.00e+00", "0.00e+00", "6.00e-01", ""),
                Arguments.of("True/False", "True", "True", "False", "True", "False"),
                Arguments.of("On/Off", "On", "On", "Off", "On", "Off"),
                Arguments.of("Yes/No", "Yes", "Yes", "No", "Yes", "No"));
    }

    static Stream<Arguments> dateFormatCases() {
        return Stream.of(
                Arguments.of("dd-mmm-yy", "29-Apr-69", "29-Avr-69", "29-Apr.-69"),
                Arguments.of("h:mm:ss AM/PM", "8:09:06 PM", "8#09#06 PM", "8:09:06 PM"),
                Arguments.of("hh:mm", "20:09", "20#09", "20:09"),
                Arguments.of("Long Date", "Tuesday, April 29, 1969", "Mardi, Avril 29, 1969",
                        "Dienstag, April 29, 1969"),
                Arguments.of("Medium Date", "29-Apr-69", "29-Avr-69", "29-Apr.-69"),
                Arguments.of("Short Date", "4/29/69", "4-29-69", "4.29.69"),
                Arguments.of("Long Time", "8:09:06 PM", "8#09#06 PM", "8:09:06 PM"),
                Arguments.of("Medium Time", "8:09 PM", "8#09 PM", "8:09 PM"),
                Arguments.of("Short Time", "20:09", "20#09", "20:09"),
                Arguments.of("mmmmm-dd", "April-29", "Avril-29", "April-29"),
                Arguments.of("M-dd", "4-29", "4-29", "4-29"),
                Arguments.of("hh M HH:mm", "20 4 20:09", "20 4 20#09", "20 4 20:09"),
                Arguments.of("MMMMM-dd", "April-29", "Avril-29", "April-29"),
                Arguments.of("MM-dd", "04-29", "04-29", "04-29"),
                Arguments.of("MMM-dd", "Apr-29", "Avr-29", "Apr.-29"),
                Arguments.of("MMMMM-dd-yyyy HH:mm AM/PM", "April-29-1969 20:09 PM", "Avril-29-1969 20#09 PM",
                        "April-29-1969 20:09 PM"));
    }

    static Stream<Arguments> trickyNumberCases() {
        return Stream.of(
                Arguments.of("40.385", "##0.0#", "40.39"),
                Arguments.of("40.386", "##0.0#", "40.39"),
                Arguments.of("40.384", "##0.0#", "40.38"),
                Arguments.of("40.385", "##0.#", "40.4"),
                Arguments.of("40.38", "##0.0#", "40.38"),
                Arguments.of("-40.38", "##0.0#", "-40.38"),
                Arguments.of("0.040385", "#0.###", "0.04"),
                Arguments.of("0.040385", "#0.000", "0.040"),
                Arguments.of("0.040385", "#0.####", "0.0404"),
                Arguments.of("0.040385", "00.####", "00.0404"),
                Arguments.of("0.040385", ".00#", ".04"),
                Arguments.of("0.040785", ".00#", ".041"),
                Arguments.of("99.9999", "##.####", "99.9999"),
                Arguments.of("99.9999", "##", "100"),
                Arguments.of("99.9999", "##.#", "100."),
                Arguments.of("99.9999", "##.###", "100."),
                Arguments.of("99.9999", "##.00#", "100.00"),
                Arguments.of(".00099", "#.00", ".00"),
                Arguments.of(".00099", "#.00#", ".001"),
                Arguments.of("12.34", "#.000##", "12.340"));
    }

    static Stream<Arguments> smallNegativeNumberCases() {
        return Stream.of(
                Arguments.of("-0.006", "#.0", ".0"),
                Arguments.of("-0.006", "#.00", "-.01"),
                Arguments.of("-0.0500001", "#.0", "-.1"),
                Arguments.of("-0.0499999", "#.0", ".0"),
                // Percent
                Arguments.of("-0.00006", "#.0%", ".0%"),
                Arguments.of("-0.0006", "#.0%", "-.1%"),
                Arguments.of("-0.0004", "#.0%", ".0%"),
                Arguments.of("-0.0005", "#.0%", "-.1%"),
                Arguments.of("-0.0005000001", "#.0%", "-.1%"),
                Arguments.of("-0.00006", "#.00%", "-.01%"),
                Arguments.of("-0.00004", "#.00%", ".00%"),
                Arguments.of("-0.00006", "00000.00%", "-00000.01%"),
                Arguments.of("-0.00004", "00000.00%", "00000.00%"));
    }

    static Stream<Arguments> numberRoundingCases() {
        return Stream.of(
                Arguments.of("0.50", "0", "1"),
                Arguments.of("-1.5", "0", "-2"),
                Arguments.of("-0.50", "0", "-1"),
                Arguments.of("-0.99999999", "0.0", "-1.0"),
                Arguments.of("-0.45", "#.0", "-.5"),
                Arguments.of("-0.45", "0", "0"),
                Arguments.of("-0.49999", "0", "0"),
                Arguments.of("-0.49999", "0.0", "-0.5"),
                Arguments.of("0.49999", "0", "0"),
                Arguments.of("0.49999", "#.0", ".5"));
    }

    // ---- Helper methods ----

    private void checkNumbers(String format, String result6, String resultNeg6, String result0, String resultPoint6,
            String resultEmpty, FormatLocale locale) {
        checkNumber(locale, format, new BigDecimal("6"), result6);
        checkNumber(locale, format, new BigDecimal("-6"), resultNeg6);
        checkNumber(locale, format, new BigDecimal("0"), result0);
        checkNumber(locale, format, new BigDecimal(".6"), resultPoint6);
        checkNumber(locale, format, null, resultEmpty);
        checkNumber(locale, format, 6L, result6);
        checkNumber(locale, format, -6L, resultNeg6);
        checkNumber(locale, format, 0L, result0);
    }

    private void checkNumber(FormatLocale locale, String format, Number number, String expectedResult) {
        if (locale == localeFra) {
            expectedResult = convertToFrench(expectedResult, format);
        }
        checkFormat(locale, number, format, expectedResult);
    }

    private static String convertToFrench(String result, String format) {
        if (result.startsWith("(") && result.endsWith(")")) {
            result = result.substring(1, result.length() - 1);
            return "(" + convertToFrench(result, format) + ")";
        }
        result = result.replace('.', '!');
        result = result.replace(',', '.');
        result = result.replace('!', ',');
        if (format.equals("Currency") && result.startsWith("$")) {
            result = result.substring(1) + "FF";
        }
        return result;
    }

    private void checkFormat(FormatLocale locale, Object o, String formatString) {
        Format format = new Format(formatString, locale);
        format.format(o);
        if (o instanceof BigDecimal bigDecimal) {
            checkFormat(locale, bigDecimal.doubleValue(), formatString);
            checkFormat(locale, bigDecimal.floatValue(), formatString);
            checkFormat(locale, bigDecimal.longValue(), formatString);
            checkFormat(locale, bigDecimal.intValue(), formatString);
        }
    }

    private void checkFormat(FormatLocale locale, Object o, String formatString, String expectedResult) {
        Format format = new Format(formatString, locale);
        String actualResult = format.format(o);
        assertThat(actualResult).isEqualTo(expectedResult);
        if (o instanceof BigDecimal bigDecimal) {
            checkFormat(locale, bigDecimal.doubleValue(), formatString, expectedResult);
            checkFormat(locale, bigDecimal.doubleValue(), formatString);
        }
    }

    // ---- Nested test classes ----

    @Nested
    class NumberFormatting {

        @ParameterizedTest(name = "format \"{0}\": +6={1} -6={2} 0={3} .6={4} null={5}")
        @MethodSource("org.eclipse.daanse.olap.util.format.FormatTest#numberFormatCases")
        void numbers(String format, String pos, String neg, String zero, String point6, String empty) {
            checkNumbers(format, pos, neg, zero, point6, empty, null);
        }

        @ParameterizedTest(name = "French format \"{0}\": +6={1} -6={2} 0={3} .6={4} null={5}")
        @MethodSource("org.eclipse.daanse.olap.util.format.FormatTest#numberFormatCases")
        void frenchNumbers(String format, String pos, String neg, String zero, String point6, String empty) {
            checkNumbers(format, pos, neg, zero, point6, empty, localeFra);
        }

        @ParameterizedTest(name = "{0} with format \"{1}\" → {2}")
        @MethodSource("org.eclipse.daanse.olap.util.format.FormatTest#trickyNumberCases")
        void trickyNumbers(String value, String format, String expected) {
            checkFormat(null, new BigDecimal(value), format, expected);
        }

        @Test
        void trickyNumbersSpecialCases() {
            // "Standard" must use thousands separator, and round
            checkFormat(null, new BigDecimal("1234567.89"), "Standard", "1,234,568");

            // must use correct alternate for 0
            checkFormat(null, new BigDecimal("0"), "$#,##0;;\\Z\\e\\r\\o", "Zero");

            // If there is a '.' in the format string SSAS always prints it, even
            // if there are no digits right to decimal.
            checkFormat(null, new BigDecimal("23"), "#.#", "23.");
            checkFormat(null, new BigDecimal("0"), "#.#", ".");

            // escaped semicolon
            final String formatString = "$\\;#;(\\;#);\\;\\Z";
            checkFormat(null, new BigDecimal("1"), formatString, "$;1");
            checkFormat(null, new BigDecimal("-1"), formatString, "(;1)");
            checkFormat(null, new BigDecimal("0"), formatString, ";Z");
            checkFormat(null, null, formatString, "");

            checkFormat(null, Double.valueOf("1.9999999999999995E-6"), "#.#######", ".000002");
            checkFormat(null, Double.valueOf("4.699999999999999E-6"), "#.#######", ".0000047");
        }

        @ParameterizedTest(name = "{0} with format \"{1}\" → {2}")
        @MethodSource("org.eclipse.daanse.olap.util.format.FormatTest#smallNegativeNumberCases")
        void smallNegativeNumbers(String value, String format, String expected) {
            checkFormat(null, new BigDecimal(value), format, expected);
        }

        @ParameterizedTest(name = "{0} with format \"{1}\" → {2}")
        @MethodSource("org.eclipse.daanse.olap.util.format.FormatTest#numberRoundingCases")
        void numberRounding(String value, String format, String expected) {
            checkFormat(null, new BigDecimal(value), format, expected);
        }

        @ParameterizedTest(name = "-0.0 with format \"{0}\" → {1}")
        @CsvSource({
            "#0.000, 0.000",
            "#0, 0",
            "#0.0, 0.0"
        })
        void negativeZero(String format, String expected) {
            checkFormat(null, new BigDecimal("-0.0"), format, expected);
        }

        @Test
        void nil() {
            // The +ve format gives "-0.01", but the negative format gives "0.0",
            // so we move onto the "Nil" format.
            checkFormat(null, new BigDecimal("-0.001"), "0.##;(0.##);Nil", "Nil");
            checkFormat(null, new BigDecimal("-0.01"), "0.##;(0.##);Nil", "(0.01)");
            checkFormat(null, new BigDecimal("-0.01"), "0.##;(0.#);Nil", "Nil");

            // Bug MONDRIAN-434. If there are only two sections, the default third
            // section is '.'.
            checkFormat(null, new BigDecimal("0.00001"), "#.##;(#.##)", ".");
            checkFormat(null, new BigDecimal("0.001"), "0.##;(0.##)", "0.");
            checkFormat(null, new BigDecimal("-0.001"), "0.##;(0.##)", "0.");

            // Zero value and varying numbers of format strings.
            checkFormat(null, BigDecimal.ZERO, "\\P\\o\\s", "Pos");
            checkFormat(null, BigDecimal.ZERO, "\\P\\o\\s;\\N\\e\\g", "Pos");
            checkFormat(null, BigDecimal.ZERO, "\\P\\o\\s;\\N\\e\\g;\\Z\\e\\r\\o", "Zero");
            checkFormat(null, BigDecimal.ZERO, "\\P\\o\\s;\\N\\e\\g;\\Z\\e\\r\\o;\\N\\u\\l\\l", "Zero");

            // Small negative value and varying numbers of format strings.
            checkFormat(null, new BigDecimal("-0.00001"), "\\P\\o\\s", "-Pos");
            checkFormat(null, new BigDecimal("-0.00001"), "\\P\\o\\s;\\N\\e\\g", "Neg");
            checkFormat(null, new BigDecimal("-0.00001"), "\\P\\o\\s;\\N\\e\\g;\\Z\\e\\r\\o", "Neg");
            checkFormat(null, new BigDecimal("-0.00001"), "\\P\\o\\s;\\N\\e\\g;\\Z\\e\\r\\o;\\N\\u\\l\\l", "Neg");

            checkFormat(null, new BigDecimal("-0.001"), "\\P\\o\\s;\\N\\e\\g", "Neg");

            // In the following two cases, note that a small number uses the 3rd
            // format string (for zero) if it underflows the 1st or 2nd format
            // string (for positive or negative numbers). But if underflow is not
            // possible (as in the case of the 'Neg' format string),
            checkFormat(null, new BigDecimal("-0.001"), "#.#;(#.#);\\Z\\e\\r\\o", "Zero");
            checkFormat(null, new BigDecimal("-0.001"), "\\P\\o\\s;\\N\\e\\g;\\Z\\e\\r\\o", "Neg");
        }

        @Test
        void nullValues() {
            // Null value with different numbers of strings
            checkFormat(null, null, "\\P\\o\\s", "");
            checkFormat(null, null, "\\P\\o\\s;\\N\\e\\g", "");
            checkFormat(null, null, "\\P\\o\\s;\\N\\e\\g;\\Z\\e\\r\\o", "");
            checkFormat(null, null, "\\P\\o\\s;\\N\\e\\g;\\Z\\e\\r\\o;\\N\\u\\l\\l", "Null");
            checkFormat(null, null, "\\P\\o\\s;;;\\N\\u\\l\\l", "Null");
            checkFormat(null, null, "\\P\\o\\s;;;", "");
        }

        @Test
        void infinity() {
            String[] strings = { "#", "#.#", "#,###.0" };
            for (String string : strings) {
                checkFormat(null, Double.POSITIVE_INFINITY, string, "Infinity");
                checkFormat(null, Double.NEGATIVE_INFINITY, string, "-Infinity");
            }
        }
    }

    @Nested
    class DateFormatting {

        @ParameterizedTest(name = "\"{0}\" → en={1} fr={2} de={3}")
        @MethodSource("org.eclipse.daanse.olap.util.format.FormatTest#dateFormatCases")
        void dates(String format, String en, String fr, String de) {
            checkFormat(null, date, format, en);
            checkFormat(localeFra, date, format, fr);
            checkFormat(localeDe, date, format, de);
        }

        /**
         * Each token of day, weekday and month on its own, on a Tuesday 7 September 2010 so that day and month
         * have one digit; ddddd is the short date of the locale and dddddd its long date.
         */
        @Test
        void eachDayWeekdayAndMonthTokenOnItsOwn() {
            String[][] english = { { "d", "7" }, { "dd", "07" }, { "ddd", "Tue" }, { "dddd", "Tuesday" },
                    { "m", "9" }, { "mm", "09" }, { "mmm", "Sep" }, { "mmmm", "September" } };
            for (String[] row : english) {
                Assertions.assertThat(new Format(row[0], (FormatLocale) null).format(date2))
                        .as("en " + row[0]).isEqualTo(row[1]);
            }
            String[][] german = { { "d", "7" }, { "dd", "07" }, { "m", "9" }, { "mm", "09" } };
            for (String[] row : german) {
                Assertions.assertThat(new Format(row[0], localeDe).format(date2))
                        .as("de " + row[0]).isEqualTo(row[1]);
            }
            for (FormatLocale locale : new FormatLocale[] { null, localeDe }) {
                Assertions.assertThat(new Format("ddddd", locale).format(date2))
                        .isEqualTo(new Format("Short Date", locale).format(date2));
                // the long date of the locale; the named format Long Date is a fixed pattern with the weekday
                // ("dddd, mmmm dd, yyyy", as in Mondrian), so the two differ
                Assertions.assertThat(new Format("dddddd", locale).format(date2))
                        .contains("2010").containsAnyOf("September", "Sep");
            }
        }

        @Test
        void trickyDates() {
            // All examples have been checked with Excel2003 and AS2005.
            checkFormat(null, date2, "y", "250");
            checkFormat(null, date2, "yy", "10");
            checkFormat(null, date2, "yyy", "10250");

            checkFormat(null, date2, "#", "40428"); // days since 1900
            checkFormat(null, date2, "x#", "x40428");
            checkFormat(null, date2, "x#y", "x40428y");
            checkFormat(null, date2, "x/y", "x/250");

            // Using a date format (such as 'y') or separator ('/' or ':') forces
            // into date mode. '#' is no longer recognized as a numeric format string.
            checkFormat(null, date2, "x/y/#", "x/250/#");
            checkFormat(null, date2, "xy#", "x250#");
            checkFormat(null, date2, "x/#", "x/#");
            checkFormat(null, date2, "x:#", "x:#");
            checkFormat(null, date2, "x-#", "x-40428"); // '-' is not special
            checkFormat(null, date2, "x #", "x 40428"); // ' ' is not special

            checkFormat(null, date2, "mm/##/yy", "09/##/10");
            checkFormat(null, date2, "mm/dd/yy", "09/07/10");
            checkFormat(null, date2, "mm/d/yy", "09/7/10");
            checkFormat(null, date2, "MMM/dd/yyyy", "Sep/07/2010");
            checkFormat(null, date2, "mmm/dd/yyyy", "Sep/07/2010");
            checkFormat(null, date2, "MMMM/dd/yyyy", "September/07/2010");
            checkFormat(null, date2, "mmmm/dd/yyyy", "September/07/2010");
            checkFormat(null, date2, "hh/mm/ss", "06/05/04");
            checkFormat(null, date2, "Long Date", "Tuesday, September 07, 2010");
        }
    }

    @Nested
    class StringFormatting {

        @Test
        void stringCaseFormats() {
            checkFormat(null, "This Is A Test", ">", "THIS IS A TEST");
            checkFormat(null, "This Is A Test", "<", "this is a test");
            checkFormat(null, "hello", "\\f\\i\\x\\e\\d", "hello");
            checkFormat(null, "hello", ">\\f\\i\\x\\e\\d<", "HELLOfixedhello");
        }

        @Test
        void stringWithVariousTypes() {
            final BigDecimal decimal = new BigDecimal("123.45");
            final int integer = 123;
            final String string = "Foo Bar";

            checkFormat(null, decimal, ">", "123.45");
            checkFormat(null, integer, ">", "123");
            checkFormat(null, string, ">", "FOO BAR");

            checkFormat(null, decimal, "<", "123.45");
            checkFormat(null, integer, "<", "123");
            checkFormat(null, string, "<", "foo bar");

            checkFormat(null, decimal, "@", "@");
            checkFormat(null, integer, "@", "@");
            checkFormat(null, string, "@", string);

            // VB fills the placeholder with the last character and puts the rest before it; Mondrian wrote
            // the @ as a literal ("foo bar@")
            checkFormat(null, string, "<@", "foo bar");
            checkFormat(null, string, "<>", "foo barFOO BAR");
            checkFormat(null, string, "E", string);
            checkFormat(null, decimal, "E", "E");
            checkFormat(null, decimal, "<E", "123.45E");
            checkFormat(null, string, "\"fixed\"", string);
            checkFormat(null, string, "$#", string);
            checkFormat(null, string, "$#,#.#", string);
        }

        @Test
        void nonNumericValuesUsingNumericFormat() {
            // string value printed using a numeric format
            checkFormat(null, "foo Bar", "#,#", "foo Bar");
            checkFormat(null, "foo Bar", "#,#;[#]", "foo Bar");
            checkFormat(null, "foo Bar", "#,#;[#];NULL", "foo Bar");
            checkFormat(null, "foo Bar", "#,#;[#];NULL;NIL", "foo Bar");

            // date value printed using a numeric format: the serial day of VB and Excel, 25322.84 for
            // 1969-04-29 20:09 (1970-01-01 is 25569); the hand-written leap-day count gave 25323.84
            checkFormat(null, date, "#,#;[#];NULL;NIL", "25,323");
            checkFormat(null, date2, "#,#;[#];NULL;NIL", "40,428");

            // date with numeric converted to julian date (days since 1900)
            checkFormat(null, date2, "#", "40428");
            checkFormat(null, date2, "#.##", "40428.25");
            checkFormat(null, date2, "#;[#];NULL", "40428");

            // date value with string format gives long date string
            checkFormat(null, date2, "<", "9/7/10, 6:05:04\u202Fam");
            checkFormat(null, date2, ">", "9/7/10, 6:05:04\u202FAM");

            // numeric value and string format
            checkFormat(null, 123.45E6, "<", "123,450,000");
            checkFormat(null, -123.45E6, ">", "-123,450,000");
        }
    }

    @Nested
    class CurrencyFormatting {

        @Test
        void currency() {
            checkFormat(localeDe, 123456, "Currency", "123.456,00\u00A0" + Euro);
            checkFormat(localeDe, 123456, "###,###.00" + FormatConstants.INTL_CURRENCY_SYMBOL, "123.456,00" + Euro);
            checkFormat(localeFra, 123456, "###,###.00" + FormatConstants.INTL_CURRENCY_SYMBOL, "123.456,00FF");
            checkFormat(localeFra, 123456, "Currency", "123.456,00FF");
            checkFormat(Format.createLocale(Locale.JAPANESE), 123456, "Currency", "¤123,456.00");
            checkFormat(null, new BigDecimal("1.2"), "" + FormatConstants.INTL_CURRENCY_SYMBOL + "#", "$1");
        }

        @Test
        void currencyBug() {
            checkFormat(localeFra, d, "#.##0-00 FF", "3141592,654-3141592,654 FF");
        }
    }

    @Nested
    class SpecialCases {

        @Test
        void percentWithStyle() {
            checkFormat(null, new BigDecimal("0.0364"), "|#.00%|style='green'", "|3.64%|style='green'");
        }

        @Test
        void negativePercentWithStyle() {
            checkFormat(null, new BigDecimal("-0.0364"), "|#.00%|style='red'", "|-3.64%|style='red'");
            checkFormat(null, -364, "|#.00|style=red", "|-364.00|style=red");
            checkFormat(null, 364, "|#.00|style='green';|-#.000|style='red'", "|364.00|style='green'");
            checkFormat(null, -364, "|#.00|style='green';|-#.000|style='red'", "|-364.000|style='red'");
        }

        @Test
        void singleQuotes() {
            checkFormat(null, -364, "|#.00|style='deep red'", "|-364.00|style='deep red'");
        }

        @ParameterizedTest(name = "{0} with format \"{1}\" → {2}")
        @CsvSource({
            "-0.0364, #.00%, -3.64%",
            "0.0364, #.00%, 3.64%"
        })
        void negativePercent(String value, String format, String expected) {
            checkFormat(null, new BigDecimal(value), format, expected);
        }

        @Test
        void formatThousands() {
            checkFormat(null, 123456.7, "######.00", "123456.70");
            checkFormat(null, 123456, "######", "123456");
            checkFormat(null, 123456.7, "#,##,###.00", "1,23,456.70");
            checkFormat(null, 123456.7, "#,##,###", "1,23,457");
            checkFormat(null, 9123456.7, "#,#.00", "9,123,456.70");
            checkFormat(null, 123456.7, "#,#", "123,457");
            checkFormat(null, 123456789.1, "#,#", "123,456,789");
            checkFormat(null, 123456.7, "##################,#", "123,457");
            checkFormat(null, 123456.7, "#################,#", "123,457");
            checkFormat(null, 123456.7, "###,################", "123,457");
            checkFormat(null, 0.02, "#,###.000", ".020");
            checkFormat(null, 0.02, "#,##0.000", "0.020");
            checkFormat(null, 123456789123L, "#,##,#,##,#,##,#,##", "1,23,4,56,7,89,1,23");
            checkFormat(null, 123456, "#,###;(#,###)", "123,456");
            checkFormat(null, 123456, "\\$ #,###;(\\$ #,###) ", "$ 123,456");
        }

        @Test
        void thousandsThousands() {
            final int i = 1234567890;
            checkFormat(null, i, "#,#", "1,234,567,890");
            checkFormat(null, i, "#,##0,,", "1,235");
            checkFormat(null, i, "#,,", "1235");
            checkFormat(null, i, "#,,;(#)", "1235");
            checkFormat(null, i, "#,,,", "1");
            checkFormat(null, i, "#,##0,.0", "1,234,567.9");
            checkFormat(null, i, "#,##0,,.0", "1,234.6");
        }
    }

    @Nested
    class BigDecimalFormatting {

        @Test
        void bigDecimalJavaFormat() {
            BigDecimal bd = new BigDecimal("123456789123456789123456789");
            BasicFormat format = new JavaFormat(Locale.FRENCH);
            StringBuilder result = new StringBuilder();
            format.format(bd, result);
            assertThat(result.toString()).isEqualTo("123" + Nbsp + "456" + Nbsp + "789" + Nbsp + "123" + Nbsp + "456"
                    + Nbsp + "789" + Nbsp + "123" + Nbsp + "456" + Nbsp + "789");
        }

        @ParameterizedTest(name = "{0} with format \"0000000000000\" → {1}")
        @CsvSource({
            "109146240.292, 0000109146240",
            "0.123, 0000000000000",
            "1.1, 0000000000001",
            "-1.1, -0000000000001",
            "0.1, 0000000000000",
            "-0.1, 0000000000000",
            "100000000.1, 0000100000000",
            "-100000000.1, -0000100000000",
            "100000001.1, 0000100000001",
            "100000000.5, 0000100000001"
        })
        void bigDecimalWithSpecificCustomFormat(String value, String expected) {
            checkFormat(null, new BigDecimal(value), "0000000000000", expected);
        }
    }

    @Nested
    class TokensAndCache {

        @Test
        void allTokens() {
            for (FormatToken fe : Format.getTokenList()) {
                Object o;
                if (fe.isNumeric()) {
                    o = d;
                } else if (fe.isDate()) {
                    o = date;
                } else if (fe.isString()) {
                    o = "daanse";
                } else {
                    o = d;
                }
                checkFormat(null, o, fe.tokenValue());
            }
        }

        @Test
        void cache() {
            StringBuilder sb = new StringBuilder(Format.CACHE_LIMIT * 2 + 10);
            sb.append("0.");
            for (int i = 0; i < Format.CACHE_LIMIT * 2; ++i) {
                final Format format = Format.get(sb.toString(), null);
                final String s = format.format(i);
                assertThat(s).isEqualTo(i + ".");
                sb.append("#");
            }
        }

        @Test
        void frenchLocale() {
            FormatLocale fr = Format.createLocale(Locale.FRANCE);
            assertThat(fr.currencyFormat()).isEqualTo("#,##0.00\\\u00A0\\" + Euro);
            assertThat(fr.currencySymbol()).isEqualTo(Euro + "");
            assertThat(fr.dateSeparator()).isEqualTo("/");
            assertThat(fr.daysOfWeekLong().toString())
                    .isEqualTo("[, dimanche, lundi, mardi, mercredi, jeudi, vendredi, samedi]");
            assertThat(fr.daysOfWeekShort().toString()).isEqualTo("[, dim., lun., mar., mer., jeu., ven., sam.]");
            assertThat(fr.monthsLong().toString()).isEqualTo("[janvier, f" + EA + "vrier, mars, avril, mai, juin,"
                    + " juillet, ao" + UC + "t, septembre, octobre, novembre, d" + EA + "cembre, ]");
            assertThat(fr.monthsShort().toString()).isEqualTo("[janv., f" + EA + "vr., mars, avr., mai, juin,"
                    + " juil., ao" + UC + "t, sept., oct., nov., d" + EA + "c., ]");
            assertThat(fr.decimalPlaceholder()).isEqualTo(',');
            assertThat(fr.thousandSeparator()).isEqualTo(Nbsp);
            assertThat(fr.timeSeparator()).isEqualTo(":");
        }
    }
}
