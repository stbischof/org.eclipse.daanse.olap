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
package org.eclipse.daanse.olap.function.def.nonstandard;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.Date;

import org.eclipse.daanse.olap.api.DataType;
import org.eclipse.daanse.olap.api.calc.Calc;
import org.eclipse.daanse.olap.api.evaluator.Evaluator;
import org.eclipse.daanse.olap.api.query.component.Expression;
import org.eclipse.daanse.olap.api.result.NotLoaded;
import org.eclipse.daanse.olap.api.type.Type;
import org.eclipse.daanse.olap.calc.base.nested.AbstractNestedUnknownCalc;
import org.eclipse.daanse.olap.common.Util;
import org.eclipse.daanse.olap.fun.DaanseEvaluationException;
import org.eclipse.daanse.olap.util.type.TypeUtil;

public class CastCalc extends AbstractNestedUnknownCalc {
    private final Calc<?> calc;
    private final DataType targetCategory;
    private final String source;

    public CastCalc(Expression arg, Calc<?> calc, Type targetType) {
        super(targetType);
        this.calc = calc;
        this.targetCategory = TypeUtil.typeToCategory(targetType);
        this.source = Util.unparse(arg);
    }

    @Override
    public Calc<?>[] getChildCalcs() {
        return new Calc[] { calc };
    }

    @Override
    public Object evaluateInternal(Evaluator evaluator) {
        final Object o = calc.evaluate(evaluator);
        if (o == null || o == NotLoaded.INSTANCE) {
            // A truth value has no empty: a cast of nothing reads as untrue, the way the language
            // reads a missing truth value until it tells true, false and unknown apart.
            return targetCategory == DataType.LOGICAL ? Boolean.FALSE : null;
        }
        return switch (targetCategory) {
        case STRING -> toText(o);
        case INTEGER -> toWholeNumber(o);
        case NUMERIC -> toNumber(o);
        case DATE_TIME -> toDate(o);
        case LOGICAL -> toTruthValue(o);
        default -> throw cannotConvert(o);
        };
    }

    /**
     * The value written out as it stands. A number keeps the shape it holds, so a sum of whole
     * numbers reads as a decimal one: what the value is, not what it looks like, decides.
     */
    private String toText(Object o) {
        return String.valueOf(o);
    }

    private Integer toWholeNumber(Object o) {
        if (o instanceof Number number) {
            return number.intValue();
        }
        try {
            return Integer.valueOf(String.valueOf(o));
        } catch (NumberFormatException e) {
            throw cannotConvert(o);
        }
    }

    private Double toNumber(Object o) {
        if (o instanceof Boolean bool) {
            return Boolean.TRUE.equals(bool) ? 1.0 : 0.0;
        }
        if (o instanceof Number number) {
            return number.doubleValue();
        }
        try {
            return Double.valueOf(String.valueOf(o));
        } catch (NumberFormatException e) {
            throw cannotConvert(o);
        }
    }

    private Boolean toTruthValue(Object o) {
        if (o instanceof Boolean bool) {
            return bool;
        }
        if (o instanceof Number number) {
            return number.doubleValue() != 0;
        }
        return Boolean.valueOf(String.valueOf(o));
    }

    private Date toDate(Object o) {
        if (o instanceof Date date) {
            return date;
        }
        if (o instanceof LocalDateTime moment) {
            return Date.from(moment.atZone(ZoneId.systemDefault()).toInstant());
        }
        if (o instanceof LocalDate day) {
            return Date.from(day.atStartOfDay(ZoneId.systemDefault()).toInstant());
        }
        if (o instanceof String text) {
            // a day on its own means its first moment, as MDX reads a date written without a time
            try {
                return toDate(LocalDate.parse(text.trim()));
            } catch (DateTimeParseException first) {
                try {
                    return toDate(LocalDateTime.parse(text.trim()));
                } catch (DateTimeParseException second) {
                    throw cannotConvert(o);
                }
            }
        }
        throw cannotConvert(o);
    }

    private DaanseEvaluationException cannotConvert(Object o) {
        return new DaanseEvaluationException(
                "Cast reads no " + targetTypeWord() + " from '" + o + "' of " + source);
    }

    private String targetTypeWord() {
        return switch (targetCategory) {
        case STRING -> "String";
        case NUMERIC -> "Numeric";
        case INTEGER -> "Integer";
        case LOGICAL -> "Boolean";
        default -> targetCategory.getPrettyName();
        };
    }

}
