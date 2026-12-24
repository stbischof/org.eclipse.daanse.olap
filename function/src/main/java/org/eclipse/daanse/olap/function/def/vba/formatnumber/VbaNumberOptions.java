/*
 * Copyright (c) 2025 Contributors to the Eclipse Foundation.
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
package org.eclipse.daanse.olap.function.def.vba.formatnumber;

import java.text.DecimalFormat;

/**
 * The options FormatNumber, FormatPercent and FormatCurrency share, as VBA reads them: the digits after the point
 * (-1 the locale's), and the tristates leading digit, parentheses for negative amounts and digit grouping, each
 * vbUseDefault (-2), vbTrue (-1) or vbFalse (0).
 */
public final class VbaNumberOptions {

    private VbaNumberOptions() {
    }

    /**
     * Sets the options on a format whose positive form is prefix + number + suffix, and returns it.
     *
     * @param format the locale's format
     * @param prefix what stands before a positive number (the currency symbol, or nothing)
     * @param suffix what stands after it (the percent sign, or nothing)
     */
    public static DecimalFormat apply(DecimalFormat format, String prefix, String suffix, int numDigitsAfterDecimal,
            int includeLeadingDigit, int useParensForNegativeNumbers, int groupDigits) {
        if (numDigitsAfterDecimal != -1) {
            format.setMaximumFractionDigits(numDigitsAfterDecimal);
            format.setMinimumFractionDigits(numDigitsAfterDecimal);
        }
        if (includeLeadingDigit != -2) {
            format.setMinimumIntegerDigits(includeLeadingDigit != 0 ? 1 : 0);
        }
        if (useParensForNegativeNumbers != -2) {
            if (useParensForNegativeNumbers != 0) {
                format.setNegativePrefix("(" + prefix);
                format.setNegativeSuffix(suffix + ")");
            } else {
                format.setNegativePrefix(format.getDecimalFormatSymbols().getMinusSign() + prefix);
                format.setNegativeSuffix(suffix);
            }
        }
        if (groupDigits != -2) {
            format.setGroupingUsed(groupDigits != 0);
        }
        return format;
    }
}
