/*
 * Copyright (c) 2024 Contributors to the Eclipse Foundation.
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
package org.eclipse.daanse.olap.function.def.vba.val;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.eclipse.daanse.olap.api.calc.Calc;
import org.eclipse.daanse.olap.api.calc.StringCalc;
import org.eclipse.daanse.olap.api.evaluator.Evaluator;
import org.eclipse.daanse.olap.api.type.Type;
import org.eclipse.daanse.olap.calc.base.nested.AbstractNestedDoubleCalc;

public class ValCalc extends AbstractNestedDoubleCalc {

    private static final Pattern BLANKS = Pattern.compile("\\s");
    private static final Pattern HEX_DIGITS = Pattern.compile("[0-9a-fA-F]*");
    private static final Pattern OCTAL_DIGITS = Pattern.compile("[0-7]*");
    private static final Pattern DECIMAL_NUMBER = Pattern.compile("-?[0-9]*[.]?[0-9]*(?:[eE][-+]?[0-9]+)?");
    private static final Pattern A_DIGIT = Pattern.compile("[0-9]");
    private static final long WIDEST_WHOLE_NUMBER_OF_TWO_BYTES = 0xFFFFL;

    protected ValCalc(Type type, Calc<?> doubleCalc) {
        super(type, doubleCalc);
    }

    @Override
    public Double evaluateInternal(Evaluator evaluator) {
        String string = getChildCalc(0, StringCalc.class).evaluate(evaluator);
        if (string == null) {
            return null;
        }
        String packed = BLANKS.matcher(string).replaceAll("");
        String withoutPrefix = packed.length() < 2 ? "" : packed.substring(2);
        if (startsWith(packed, "&H")) {
            return radixNumber(withoutPrefix, HEX_DIGITS, 16);
        }
        if (startsWith(packed, "&O")) {
            return radixNumber(withoutPrefix, OCTAL_DIGITS, 8);
        }
        return decimalNumber(packed);
    }

    private static boolean startsWith(String text, String prefix) {
        return text.length() >= prefix.length()
                && text.substring(0, prefix.length()).toUpperCase(Locale.ROOT).equals(prefix);
    }

    private static Double radixNumber(String text, Pattern digits, int radix) {
        String leading = leadingMatchOf(text, digits);
        if (leading.isEmpty()) {
            return 0.0;
        }
        long value = Long.parseLong(leading, radix);
        return (double) (value <= WIDEST_WHOLE_NUMBER_OF_TWO_BYTES ? (short) value : (int) value);
    }

    private static Double decimalNumber(String text) {
        String leading = leadingMatchOf(text, DECIMAL_NUMBER);
        if (!A_DIGIT.matcher(leading).find()) {
            return 0.0;
        }
        return Double.valueOf(leading);
    }

    private static String leadingMatchOf(String text, Pattern pattern) {
        Matcher matcher = pattern.matcher(text);
        return matcher.find() ? matcher.group() : "";
    }

}
