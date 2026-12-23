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
package org.eclipse.daanse.olap.function.def.vba;

import java.text.DecimalFormatSymbols;
import java.util.Locale;
import java.util.OptionalDouble;
import java.util.regex.Pattern;

/**
 * The number a text names by VBA's rule, as Analysis Services reads it in IsNumeric and CDbl: blanks around it
 * aside, a decimal number in the signs of the locale -- a sign, a currency symbol before or after, digits grouped or
 * not, a fraction, an exponent -- or a hexadecimal ({@code &H}) or octal ({@code &O}) one. " 12 ", "1,234.5",
 * "$12", "1e3" and {@code "&H10"} are numbers in English, "", "12abc" and "1.2.3" are not.
 */
public final class VbaNumbers {

    private static final Pattern NUMBER = Pattern.compile("(\\d+\\.?\\d*|\\.\\d+)([eE][+-]?\\d+)?");
    private static final Pattern HEX = Pattern.compile("[0-9A-Fa-f]+");
    private static final Pattern OCTAL = Pattern.compile("[0-7]+");

    private VbaNumbers() {
    }

    /** The number {@code text} names in the signs of {@code locale}, or empty when it names none. */
    public static OptionalDouble read(String text, Locale locale) {
        String t = text.strip();
        if (t.length() > 2 && t.charAt(0) == '&') {
            String digits = t.substring(2);
            return switch (Character.toUpperCase(t.charAt(1))) {
            case 'H' -> HEX.matcher(digits).matches() ? whole(digits, 16) : OptionalDouble.empty();
            case 'O' -> OCTAL.matcher(digits).matches() ? whole(digits, 8) : OptionalDouble.empty();
            default -> OptionalDouble.empty();
            };
        }
        DecimalFormatSymbols signs = DecimalFormatSymbols.getInstance(locale);
        String currency = signs.getCurrencySymbol();
        boolean negative = false;
        if (t.startsWith("-") || t.startsWith("+")) {
            negative = t.charAt(0) == '-';
            t = t.substring(1).strip();
        }
        if (t.startsWith(currency)) {
            t = t.substring(currency.length()).strip();
        } else if (t.endsWith(currency)) {
            t = t.substring(0, t.length() - currency.length()).strip();
        }
        if (t.startsWith("-") || t.startsWith("+")) {
            negative = negative ^ t.charAt(0) == '-';
            t = t.substring(1);
        }
        t = t.replaceAll("(?<=\\d)" + Pattern.quote(String.valueOf(signs.getGroupingSeparator())) + "(?=\\d)", "")
                .replace(signs.getDecimalSeparator(), '.');
        if (!NUMBER.matcher(t).matches()) {
            return OptionalDouble.empty();
        }
        double value = Double.parseDouble(t);
        return OptionalDouble.of(negative ? -value : value);
    }

    private static OptionalDouble whole(String digits, int radix) {
        try {
            return OptionalDouble.of(Long.parseLong(digits, radix));
        } catch (NumberFormatException tooLong) {
            return OptionalDouble.empty();
        }
    }
}
