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
package org.eclipse.daanse.olap.util.format;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import org.opentest4j.AssertionFailedError;

/**
 * A table of cases "value plus format string plus locale gives this text", all of them formatted and then
 * reported together, so that one run shows every line that differs.
 *
 * <pre>{@code
 * FormatProbe.table().with("#,##0.00").in(FormatLocales.GERMAN)
 *         .row(1234.5, "1.234,50")
 *         .row(-1234.5, "-1.234,50")
 *         .check();
 * }</pre>
 *
 * A case whose formatting throws counts as differing and shows the exception as its actual text.
 */
final class FormatProbe {

    private record Case(Object value, String mask, String locale, String expected, String actual) {

        boolean holds() {
            return expected.equals(actual);
        }
    }

    private final List<Case> cases = new ArrayList<>();
    private String mask;
    private String localeName;
    private FormatLocale locale;

    private FormatProbe() {
    }

    /** An empty table; give it a format string, a locale and its rows. */
    static FormatProbe table() {
        return new FormatProbe();
    }

    /** One case on its own, checked at once. */
    static void formats(Object value, String mask, FormatLocales locale, String expected) {
        table().with(mask).in(locale).row(value, expected).check();
    }

    /** The format string the rows below use, until another one follows. */
    FormatProbe with(String formatString) {
        this.mask = Objects.requireNonNull(formatString, "formatString");
        return this;
    }

    /** The locale the rows below use, until another one follows. */
    FormatProbe in(FormatLocales language) {
        return in(language.locale().toString(), language.formatLocale());
    }

    /** A locale built by hand, under the name the report shows for it. */
    FormatProbe in(String name, FormatLocale formatLocale) {
        this.localeName = Objects.requireNonNull(name, "name");
        this.locale = Objects.requireNonNull(formatLocale, "formatLocale");
        return this;
    }

    /** One case: this value under the format string and locale in force gives this text. */
    FormatProbe row(Object value, String expected) {
        if (mask == null || locale == null) {
            throw new IllegalStateException("Give the table a format string with with(..) and a locale with in(..)");
        }
        cases.add(new Case(value, mask, localeName, Objects.requireNonNull(expected, "expected"), format(value)));
        return this;
    }

    /** Fails with the whole table when any case differs. */
    void check() {
        if (cases.isEmpty()) {
            throw new IllegalStateException("The table has no rows");
        }
        long differing = cases.stream().filter(c -> !c.holds()).count();
        if (differing > 0) {
            throw new AssertionFailedError(report(differing));
        }
    }

    private String format(Object value) {
        try {
            return new Format(mask, locale).format(value);
        } catch (RuntimeException e) {
            return "threw " + e.getClass().getSimpleName() + ": " + e.getMessage();
        }
    }

    private String report(long differing) {
        List<List<String>> rows = new ArrayList<>();
        rows.add(List.of("", "value", "format string", "locale", "expected", "actual"));
        for (Case c : cases) {
            rows.add(List.of(c.holds() ? "✓" : "✗", show(c.value()), c.mask(), c.locale(), c.expected(),
                    c.actual()));
        }
        int columns = rows.get(0).size();
        int[] widths = new int[columns];
        for (List<String> row : rows) {
            for (int i = 0; i < columns; i++) {
                widths[i] = Math.max(widths[i], row.get(i).length());
            }
        }
        StringBuilder out = new StringBuilder("Format: " + differing + " of " + cases.size() + " cases differ\n");
        for (List<String> row : rows) {
            out.append(pad(row.get(0), widths[0])).append(' ');
            for (int i = 1; i < columns; i++) {
                out.append(i == columns - 1 ? row.get(i) : pad(row.get(i), widths[i]) + "  ");
            }
            out.append('\n');
        }
        return out.toString();
    }

    private static String pad(String text, int width) {
        return text + " ".repeat(width - text.length());
    }

    private static String show(Object value) {
        if (value == null) {
            return "null";
        }
        if (value instanceof String text) {
            return '"' + text + '"';
        }
        return value + " (" + value.getClass().getSimpleName() + ")";
    }
}
