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
package org.eclipse.daanse.olap.function.def.member.membervalue;

import static org.eclipse.daanse.olap.api.DataType.DIMENSION;
import static org.eclipse.daanse.olap.api.DataType.HIERARCHY;
import static org.eclipse.daanse.olap.api.DataType.LEVEL;
import static org.eclipse.daanse.olap.api.DataType.MEMBER;
import static org.eclipse.daanse.olap.api.DataType.NUMERIC;
import static org.eclipse.daanse.olap.api.DataType.SET;
import static org.eclipse.daanse.olap.api.DataType.STRING;
import static org.eclipse.daanse.olap.api.DataType.TUPLE;
import static org.eclipse.daanse.olap.api.DataType.VALUE;

import org.eclipse.daanse.mdx.model.api.expression.operation.PlainPropertyOperationAtom;
import org.eclipse.daanse.olap.testkit.function.FunctionContract;

/** {@code <Member>.MemberValue}: the member's value as its MEMBER_VALUE property gives it. */
public final class MemberValueContract {

    private MemberValueContract() {
    }

    public static final FunctionContract CONTRACT = FunctionContract.of("MemberValue")
            .atom(PlainPropertyOperationAtom.class)
            .signatures("<Member>.MemberValue")
            .returns(VALUE)
            .arity(1, 1)

            .resolvesTo(MemberValueFunDef.class, MEMBER)
            .resolvesWithCost(1, MemberValueFunDef.class, HIERARCHY)   // Hierarchy -> Member
            .resolvesWithCost(2, MemberValueFunDef.class, DIMENSION)   // Dimension -> Member
            .rejects(LEVEL)
            .rejects(SET)
            .rejects(TUPLE)
            .rejects(NUMERIC)
            .rejects(STRING)
            .rejects()
            .rejects(MEMBER, MEMBER)

            .autoEdgeCases()
            .edgeCaseMdx("member reference", "[Geo].[All Geo].[North].MemberValue")
            .value("[Geo].[All Geo].[North].MemberValue", "North")
            .scalarDependsOn("[Geo].[All Geo].[North].MemberValue")
            .scalarResultStyle("[Geo].[All Geo].[North].MemberValue")
            .build();
}
