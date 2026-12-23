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

package org.eclipse.daanse.olap.function.def.operators.minus;

import org.eclipse.daanse.olap.api.calc.Calc;
import org.eclipse.daanse.olap.api.evaluator.Evaluator;
import org.eclipse.daanse.olap.api.type.Type;
import org.eclipse.daanse.olap.calc.base.nested.AbstractNestedUnknownCalc;
import org.eclipse.daanse.olap.function.def.operators.WholeNumbers;

/** {@code -a}: a whole number stays a whole number ({@link WholeNumbers}); NULL stays NULL. */
public class MinusPrefixCalc extends AbstractNestedUnknownCalc {

    protected MinusPrefixCalc(Type type, Calc<?> calc) {
        super(type, calc);
    }

    @Override
    public Object evaluateInternal(Evaluator evaluator) {
        return WholeNumbers.negate(evaluator, getChildCalc(0).evaluate(evaluator));
    }

}
