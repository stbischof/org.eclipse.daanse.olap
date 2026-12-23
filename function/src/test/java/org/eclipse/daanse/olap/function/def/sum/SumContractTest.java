/*
 * Copyright (c) 2026 Contributors to the Eclipse Foundation.
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 * SPDX-License-Identifier: EPL-2.0
 *
 * Contributors:
 *   Stefan Bischof (bipolis.org) - initial
 */
package org.eclipse.daanse.olap.function.def.sum;

import org.eclipse.daanse.olap.function.AbstractFunctionTest;
import static org.eclipse.daanse.olap.testkit.function.eval.CalcAssertions.assertThatScalarExpr;

import org.eclipse.daanse.olap.api.connection.Connection;
import org.eclipse.daanse.olap.testkit.function.FunctionContract;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

class SumContractTest extends AbstractFunctionTest {

    @Override
    protected FunctionContract contract() {
        return SumContract.CONTRACT;
    }

    /**
     * Sum binds the hierarchies of its set argument, and the explicit measure fixes
     * {@code [Measures]}, so it depends on neither.
     */
    @Test
    void bindsTheHierarchiesOfItsSetArgument() {
        Connection connection = connection().orElse(null);
        Assumptions.assumeTrue(connection != null, "stage B: no Connection supplied");

        assertThatScalarExpr(connection, cubeName(), "Sum([Geo].Members, [Measures].[Amount])")
                .doesNotDependOn("[Geo].[Geo]", "[Measures]");

        // A set built from CurrentMember varies with the outer [Geo] context.
        assertThatScalarExpr(connection, cubeName(), "Sum({[Geo].CurrentMember}, [Measures].[Amount])")
                .dependsOn("[Geo].[Geo]");
    }
}