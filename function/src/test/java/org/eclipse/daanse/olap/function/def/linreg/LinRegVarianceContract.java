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
package org.eclipse.daanse.olap.function.def.linreg;

import org.eclipse.daanse.olap.testkit.function.FunctionContract;
import static org.eclipse.daanse.olap.api.DataType.DIMENSION;
import static org.eclipse.daanse.olap.api.DataType.HIERARCHY;
import static org.eclipse.daanse.olap.api.DataType.LEVEL;
import static org.eclipse.daanse.olap.api.DataType.MEMBER;
import static org.eclipse.daanse.olap.api.DataType.NUMERIC;
import static org.eclipse.daanse.olap.api.DataType.SET;
import static org.eclipse.daanse.olap.api.DataType.STRING;
import static org.eclipse.daanse.olap.api.DataType.TUPLE;

/**
 * {@code LinRegVariance(<Set>, <Numeric Y>[, <Numeric X>])} returns the variance around the
 * least-squares line {@code y = ax + b} fitted over the set. Without X the current value is
 * used as X.
 *
 * <p>One overload with an optional third argument, shared with the other LinReg functions
 * through {@code LinRegFunDef}. The call depends on every hierarchy its arguments depend on,
 * the set's own hierarchy included.
 */
public final class LinRegVarianceContract {

    private LinRegVarianceContract() {
    }

    public static final FunctionContract CONTRACT = FunctionContract.of("LinRegVariance")
            .signatures("<Numeric Expression> LinRegVariance(<Set>, <Numeric Expression>, <Numeric Expression>)")
            .returns(NUMERIC)
            .arity(2, 3)

            .resolvesTo(LinRegFunDef.class, SET, NUMERIC)
            .resolvesWithCost(1, LinRegFunDef.class, LEVEL, NUMERIC)    // Level -> Set
            .resolvesWithCost(2, LinRegFunDef.class, MEMBER, NUMERIC)   // Member -> Set
            .resolvesWithCost(2, LinRegFunDef.class, TUPLE, NUMERIC)    // Tuple -> Set
            .rejects(DIMENSION, NUMERIC)   // Dimension does not convert to Set
            .rejects(HIERARCHY, NUMERIC)   // Hierarchy does not convert to Set
            .rejects(NUMERIC, NUMERIC)
            .rejects(STRING, NUMERIC)

            .resolvesWithCost(3, LinRegFunDef.class, SET, MEMBER)   // Member -> Numeric
            .resolvesWithCost(3, LinRegFunDef.class, SET, TUPLE)    // Tuple -> Numeric
            .rejects(SET, SET)
            .rejects(SET, STRING)
            .rejects(SET, LEVEL)        // Level does not convert to Numeric
            .rejects(SET, HIERARCHY)    // Hierarchy does not convert to Numeric
            .rejects(SET, DIMENSION)    // Dimension does not convert to Numeric

            .resolvesTo(LinRegFunDef.class, SET, NUMERIC, NUMERIC)
            .resolvesWithCost(3, LinRegFunDef.class, SET, NUMERIC, MEMBER)   // Member -> Numeric
            .resolvesWithCost(3, LinRegFunDef.class, SET, NUMERIC, TUPLE)    // Tuple -> Numeric
            .rejects(SET, NUMERIC, SET)
            .rejects(SET, NUMERIC, STRING)
            .rejects(SET, NUMERIC, LEVEL)
            .rejects(SET, NUMERIC, HIERARCHY)
            .rejects(SET, NUMERIC, DIMENSION)

            .rejects()                                    // arity 0
            .rejects(SET)                                  // arity 1
            .rejects(SET, NUMERIC, NUMERIC, NUMERIC)       // arity 4

            .autoEdgeCases()
            .edgeCaseMdx("set and Y only (implicit current value as X)",
                    "LinRegVariance([Geo].[Geo].[All Geo].Children, [Measures].[Amount])")
            .edgeCaseMdx("set, Y and X",
                    "LinRegVariance([Geo].[Geo].[All Geo].Children, [Measures].[Amount], "
                            + "[Measures].[Amount])")
            .edgeCaseMdx("empty set",
                    "LinRegVariance({}, [Measures].[Amount], [Measures].[Amount])")
            .value("LinRegVariance([Geo].[Geo].[All Geo].Children, [Measures].[Amount], [Measures].[Amount])", "0")

            // Y and X both fix [Measures].[Amount], and the set is constant, so nothing depends on
            // [Measures]
            .scalarDoesNotDependOn("LinRegVariance([Geo].[Geo].[All Geo].Children, "
                    + "[Measures].[Amount], [Measures].[Amount])", "[Measures]")

            .scalarResultStyle("LinRegVariance([Geo].[Geo].[All Geo].Children, [Measures].[Amount], "
                    + "[Measures].[Amount])")

            .build();
}
