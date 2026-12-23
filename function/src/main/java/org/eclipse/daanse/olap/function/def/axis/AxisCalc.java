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
package org.eclipse.daanse.olap.function.def.axis;

import org.eclipse.daanse.olap.api.calc.IntegerCalc;
import org.eclipse.daanse.olap.api.calc.tuple.TupleList;
import org.eclipse.daanse.olap.api.element.Hierarchy;
import org.eclipse.daanse.olap.api.evaluator.Evaluator;
import org.eclipse.daanse.olap.api.type.Type;
import org.eclipse.daanse.olap.calc.base.type.tuplebase.AbstractNestedTupleListCalc;
import org.eclipse.daanse.olap.evaluator.EvaluatorImpl;

/** Asks the result for the tuples of axis n: the finished ones, or the axis evaluated first where it is not yet. */
public class AxisCalc extends AbstractNestedTupleListCalc {

    public AxisCalc(Type type, IntegerCalc index) {
        super(type, index);
    }

    @Override
    public TupleList evaluateInternal(Evaluator evaluator) {
        Integer n = getChildCalc(0, IntegerCalc.class).evaluate(evaluator);
        return ((EvaluatorImpl) evaluator).getRoot().axis(n == null ? 0 : n, evaluator);
    }

    @Override
    public boolean dependsOn(Hierarchy hierarchy) {
        // an axis depends on whatever its own expression does: assume every hierarchy
        return true;
    }
}
