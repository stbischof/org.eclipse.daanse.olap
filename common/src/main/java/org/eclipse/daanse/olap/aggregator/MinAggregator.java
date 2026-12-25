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
 *   SmartCity Jena - initial
 *   Stefan Bischof (bipolis.org) - initial
 */
package org.eclipse.daanse.olap.aggregator;

import java.util.List;

import org.eclipse.daanse.olap.api.DataTypeJdbc;
import org.eclipse.daanse.olap.api.calc.Calc;
import org.eclipse.daanse.olap.api.calc.tuple.TupleList;
import org.eclipse.daanse.olap.api.evaluator.Evaluator;
import org.eclipse.daanse.olap.fun.SetAggregates;

/** The smallest value; raw integers and numerics roll up directly. */
public class MinAggregator extends AbstractAggregator {

    public static final MinAggregator INSTANCE = new MinAggregator();

    public MinAggregator() {
        super("min", false);
    }

    @Override
    public Object aggregate(Evaluator evaluator, TupleList members, Calc<?> exp) {
        return SetAggregates.rollUp(evaluator, members, exp, SetAggregates::minOf);
    }

    @Override
    public boolean supportsFastAggregates(DataTypeJdbc dataType) {
        return isNumber(dataType);
    }

    @Override
    public Object aggregate(List<Object> rawData, DataTypeJdbc datatype) {
        assert !rawData.isEmpty();
        switch (datatype) {
        case INTEGER:
            // Whether a value was seen is its own question: a value that happens to equal the bound the walk
            // starts from is a value, not the absence of one.
            boolean anyInt = false;
            int resultInt = Integer.MAX_VALUE;
            for (Object data : rawData) {
                if (data != null) {
                    resultInt = anyInt ? Math.min(resultInt, (Integer) data) : (Integer) data;
                    anyInt = true;
                }
            }
            return anyInt ? resultInt : null;
        case NUMERIC:
            boolean anyDouble = false;
            double resultDouble = Double.MAX_VALUE;
            for (Object data : rawData) {
                if (data != null) {
                    double value = ((Number) data).doubleValue();
                    resultDouble = anyDouble ? Math.min(resultDouble, value) : value;
                    anyDouble = true;
                }
            }
            return anyDouble ? resultDouble : null;
        default:
            throw unsupportedDatatype(datatype);
        }
    }
}
