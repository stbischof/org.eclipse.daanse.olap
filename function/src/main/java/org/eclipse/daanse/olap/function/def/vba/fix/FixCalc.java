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
package org.eclipse.daanse.olap.function.def.vba.fix;

import org.eclipse.daanse.olap.api.calc.Calc;
import org.eclipse.daanse.olap.api.evaluator.Evaluator;
import org.eclipse.daanse.olap.api.result.NotLoaded;
import org.eclipse.daanse.olap.api.type.Type;
import org.eclipse.daanse.olap.calc.base.nested.AbstractNestedIntegerCalc;
import org.eclipse.daanse.olap.exceptions.InvalidArgumentException;

public class FixCalc extends AbstractNestedIntegerCalc {

    protected FixCalc(Type type, Calc<?> doubleCalc) {
        super(type, doubleCalc);
    }

    @Override
    public Integer evaluateInternal(Evaluator evaluator) {
        Object number = getChildCalc(0, Calc.class).evaluate(evaluator);
        if (number == null) {
            return null;
        }
        if (number == NotLoaded.INSTANCE) {
            // the marker of the dirty evaluation pass, whose results are discarded
            return 0;
        }
        if (!(number instanceof Number num)) {
            throw new InvalidArgumentException("Fix reads no number from '" + number + "'");
        }
        return wholePartOf(num.doubleValue(), number);
    }

    private static int wholePartOf(double value, Object number) {
        if (!Double.isFinite(value) || value <= Integer.MIN_VALUE - 1.0 || value >= Integer.MAX_VALUE + 1.0) {
            throw new InvalidArgumentException("Fix has no whole number for " + number);
        }
        return (int) value;
    }

}
