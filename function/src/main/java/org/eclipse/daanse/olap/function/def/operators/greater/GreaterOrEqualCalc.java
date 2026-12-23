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

package org.eclipse.daanse.olap.function.def.operators.greater;

import org.eclipse.daanse.olap.api.evaluator.Evaluator;
import org.eclipse.daanse.olap.api.calc.DoubleCalc;
import org.eclipse.daanse.olap.api.type.Type;
import org.eclipse.daanse.olap.calc.base.NullSemantics;
import org.eclipse.daanse.olap.calc.base.nested.AbstractNestedBooleanCalc;

public class GreaterOrEqualCalc extends AbstractNestedBooleanCalc {

    protected GreaterOrEqualCalc(Type type, final DoubleCalc calc0, final DoubleCalc calc1) {
        super(type, calc0, calc1);
    }

    @Override
    public Boolean evaluateInternal(Evaluator evaluator) {
        final Double v0 = getChildCalc(0, DoubleCalc.class).evaluate(evaluator);
        final Double v1 = getChildCalc(1, DoubleCalc.class).evaluate(evaluator);
        // Null check first: MDX NULL is Java null and Double.isNaN would throw on unboxing. NULL
        // comparisons yield BOOLEAN_NULL (false). an empty cell counts as nought, two empty cells as two
        // noughts (SSAS); NaN compares false; the primitives compare, so 0.0 and -0.0 are equal
        // (Objects.equals told them apart)
        double a = NullSemantics.isNull(v0) ? 0.0 : v0;
        double b = NullSemantics.isNull(v1) ? 0.0 : v1;
        if (Double.isNaN(a) || Double.isNaN(b)) {
            return false;
        }
        return a >= b;
    }
}
