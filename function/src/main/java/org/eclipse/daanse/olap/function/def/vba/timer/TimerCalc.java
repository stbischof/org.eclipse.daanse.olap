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
package org.eclipse.daanse.olap.function.def.vba.timer;

import java.time.LocalTime;

import org.eclipse.daanse.olap.api.evaluator.Evaluator;
import org.eclipse.daanse.olap.api.type.Type;
import org.eclipse.daanse.olap.calc.base.nested.AbstractNestedDoubleCalc;

/** Timer(): the seconds since midnight of the query's start, read off the wall clock. */
public class TimerCalc extends AbstractNestedDoubleCalc {

    protected TimerCalc(Type type) {
        super(type);
    }

    @Override
    public Double evaluateInternal(Evaluator evaluator) {
        LocalTime time = evaluator.getQueryStartTime().toLocalTime();
        return time.toSecondOfDay() + time.getNano() / 1_000_000_000.0;
    }
}
