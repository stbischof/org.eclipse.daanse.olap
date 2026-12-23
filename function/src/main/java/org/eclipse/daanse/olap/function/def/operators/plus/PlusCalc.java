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
package org.eclipse.daanse.olap.function.def.operators.plus;

import org.eclipse.daanse.olap.api.calc.Calc;
import org.eclipse.daanse.olap.api.evaluator.Evaluator;
import org.eclipse.daanse.olap.api.type.Type;
import org.eclipse.daanse.olap.calc.base.nested.AbstractNestedUnknownCalc;
import org.eclipse.daanse.olap.function.def.operators.WholeNumbers;

/** {@code a + b}: two whole numbers add up to a whole number, as Analysis Services adds them ({@link WholeNumbers}); a NULL operand adds nothing. */
public class PlusCalc extends AbstractNestedUnknownCalc {

    protected PlusCalc(Type type, Calc<?> calc0, Calc<?> calc1) {
        super(type, calc0, calc1);
    }

    @Override
    public Object evaluateInternal(Evaluator evaluator) {
        return WholeNumbers.plus(evaluator, getChildCalc(0).evaluate(evaluator), getChildCalc(1).evaluate(evaluator));
    }

}
