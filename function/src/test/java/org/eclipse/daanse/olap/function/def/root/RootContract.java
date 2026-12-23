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
 *   Stefan Bischof (bipolis.org) - initial
 */
package org.eclipse.daanse.olap.function.def.root;

import static org.eclipse.daanse.olap.api.DataType.DIMENSION;
import static org.eclipse.daanse.olap.api.DataType.NUMERIC;
import static org.eclipse.daanse.olap.api.DataType.SET;
import static org.eclipse.daanse.olap.api.DataType.STRING;
import static org.eclipse.daanse.olap.api.DataType.TUPLE;

import org.eclipse.daanse.olap.testkit.function.FunctionContract;
import org.eclipse.daanse.olap.testkit.function.FunctionContract.Promise;

/**
 * {@code Root()} and {@code Root(<Dimension>)}: the tuple of the root member of each hierarchy of the cube (without
 * the measures) or of the dimension -- its All member, its default member where it has none.
 */
public final class RootContract {

    private RootContract() {
    }

    public static final FunctionContract CONTRACT = FunctionContract.of("Root")
            .signatures("<Tuple> Root()", "<Tuple> Root(<Dimension>)")
            .returns(TUPLE)
            .arity(0, 1)

            .resolvesTo(RootFunDef.class)
            .resolvesTo(RootFunDef.class, DIMENSION)
            .rejects(SET)
            .rejects(NUMERIC)
            .rejects(STRING)
            .rejects(DIMENSION, DIMENSION)   // arity 2

            .edgeCaseMdx("cube", "Root()")
            .edgeCaseMdx("dimension", "Root([Geo])")
            .value("(Root([Geo]).Item(0) IS [Geo].[All Geo])", "true")
            .value("(Root().Item(0) IS [Geo].[All Geo])", "true")

            .waive(Promise.DEPENDENCIES,
                    "reads no context: the tuple is fixed by the cube or the dimension before the query runs")
            .waive(Promise.RESULT_SHAPE, "returns a tuple, not a set; the Set ResultStyle promise does not apply")
            .build();
}
