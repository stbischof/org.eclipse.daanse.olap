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
 */
package org.eclipse.daanse.olap.runtime;

import org.eclipse.daanse.olap.aggregator.AbstractAggregator;
import org.eclipse.daanse.olap.api.calc.Calc;
import org.eclipse.daanse.olap.api.calc.tuple.TupleList;
import org.eclipse.daanse.olap.api.evaluator.Evaluator;

/**
 * The engine's side of an aggregator the source computes over a cell's facts -- text aggregation, n-th value, bit
 * combination, percentile: over a set it pushes the aggregation to the source, as a measure that does not aggregate
 * does, and it never rolls cells up from other cells ({@code supportsFastAggregates} stays false).
 */
final class SourceComputedAggregator extends AbstractAggregator {

    SourceComputedAggregator(String name) {
        super(name, false);
    }

    @Override
    public Object aggregate(Evaluator evaluator, TupleList members, Calc<?> calc) {
        Evaluator eval = evaluator.pushAggregation(members);
        eval.setNonEmpty(false);
        return eval.evaluateCurrent();
    }
}
