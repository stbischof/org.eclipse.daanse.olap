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
package org.eclipse.daanse.olap.calc.base.constant;

import java.math.BigDecimal;

import org.eclipse.daanse.olap.api.type.NumericType;
import org.eclipse.daanse.olap.calc.base.AbstractConstantCalc;

/**
 * An integer literal as Analysis Services types it: a Short, an Integer or a Long by its size. Where a double or an
 * integer is asked for, the compiler's adapters turn the constant into one ({@code CalcAdapters.asDouble},
 * {@code asInteger}); read as a value it keeps its type, so a cell travels as {@code xsd:short} and {@code CStr}
 * writes a large one without an exponent.
 */
public class ConstantIntegralCalc extends AbstractConstantCalc<Number> {

    public ConstantIntegralCalc(Number value) {
        super(value, NumericType.INSTANCE);
    }

    /**
     * The integer a literal names by its size, or null when it is no integer literal: a decimal point or an exponent
     * (scale not 0) keeps it a Double, as {@code 5.0} and {@code 1E15} are Doubles in Analysis Services, and so does a
     * value beyond the Long range.
     */
    public static Number integral(BigDecimal literal) {
        if (literal.scale() != 0) {
            return null;
        }
        if (literal.compareTo(BigDecimal.valueOf(Short.MIN_VALUE)) >= 0
                && literal.compareTo(BigDecimal.valueOf(Short.MAX_VALUE)) <= 0) {
            return literal.shortValue();
        }
        if (literal.compareTo(BigDecimal.valueOf(Integer.MIN_VALUE)) >= 0
                && literal.compareTo(BigDecimal.valueOf(Integer.MAX_VALUE)) <= 0) {
            return literal.intValue();
        }
        if (literal.compareTo(BigDecimal.valueOf(Long.MIN_VALUE)) >= 0
                && literal.compareTo(BigDecimal.valueOf(Long.MAX_VALUE)) <= 0) {
            return literal.longValue();
        }
        return null;
    }
}
