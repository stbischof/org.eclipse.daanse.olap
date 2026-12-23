/*
 * Copyright (c) 2026 Contributors to the Eclipse Foundation.
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 * SPDX-License-Identifier: EPL-2.0
 *
 * Contributors:
 *   SmartCity Jena - initial
 */
package org.eclipse.daanse.olap.function.def.axis;

import static org.eclipse.daanse.olap.api.DataType.INTEGER;
import static org.eclipse.daanse.olap.api.DataType.NUMERIC;
import static org.eclipse.daanse.olap.api.DataType.SET;
import static org.eclipse.daanse.olap.api.DataType.STRING;

import org.eclipse.daanse.olap.testkit.function.FunctionContract;

/** Axis(n): the signature; what it answers inside a query is pinned in HowAxesAreEvaluatedTest. */
public final class AxisContract {

    private AxisContract() {
    }

    public static final FunctionContract CONTRACT = FunctionContract.of("Axis")
            .signatures("<Set> Axis(<Numeric Expression>)")
            .returns(SET)
            .arity(1, 1)
            .resolvesTo(AxisFunDef.class, NUMERIC)
            .resolvesTo(AxisFunDef.class, INTEGER)
            .rejects(STRING)
            .rejects(SET)
            .rejects()
            // the contract runs an expression without a query of axes; what Axis answers inside one is pinned in
            // HowAxesAreEvaluatedTest
            .waive(FunctionContract.Promise.EDGE, "needs a query of axes: HowAxesAreEvaluatedTest")
            .waive(FunctionContract.Promise.RESULT, "needs a query of axes: HowAxesAreEvaluatedTest")
            .waive(FunctionContract.Promise.DEPENDENCIES, "an axis depends on every hierarchy (AxisCalc.dependsOn)")
            .waive(FunctionContract.Promise.RESULT_SHAPE, "needs a query of axes: HowAxesAreEvaluatedTest")
            .build();
}
