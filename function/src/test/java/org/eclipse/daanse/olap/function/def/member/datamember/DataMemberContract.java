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
package org.eclipse.daanse.olap.function.def.member.datamember;

import org.eclipse.daanse.olap.testkit.function.FunctionContract;
import static org.eclipse.daanse.olap.api.DataType.DIMENSION;
import static org.eclipse.daanse.olap.api.DataType.HIERARCHY;
import static org.eclipse.daanse.olap.api.DataType.LEVEL;
import static org.eclipse.daanse.olap.api.DataType.MEMBER;
import static org.eclipse.daanse.olap.api.DataType.NUMERIC;
import static org.eclipse.daanse.olap.api.DataType.SET;

import org.eclipse.daanse.mdx.model.api.expression.operation.PlainPropertyOperationAtom;
import org.eclipse.daanse.olap.testkit.function.FunctionContract.Promise;

/**
 * {@code <Member>.DataMember} returns the system-generated member that holds the fact data of a
 * non-leaf member.
 *
 * <p>The calc delegates to {@code Member.getDataMember()}. The members of the test catalog
 * inherit {@code MemberBase.getDataMember()}, which returns {@code null}: the catalog has no
 * parent-child hierarchy and therefore no data member. There is no member to compare against,
 * so the RESULT promise is waived.
 */
public final class DataMemberContract {

    private DataMemberContract() {
    }

    public static final FunctionContract CONTRACT = FunctionContract.of("DataMember")
            .atom(PlainPropertyOperationAtom.class)
            .signatures("<Member>.DataMember")
            .returns(MEMBER)
            .arity(1, 1)

            .resolvesTo(DataMemberFunDef.class, MEMBER)
            .resolvesWithCost(1, DataMemberFunDef.class, HIERARCHY)   // Hierarchy -> Member
            .resolvesWithCost(2, DataMemberFunDef.class, DIMENSION)   // Dimension -> Member
            .rejects(SET)          // Set does not convert to Member
            .rejects(LEVEL)         // Level does not convert to Member
            .rejects(NUMERIC)
            .rejects()              // arity 0
            .rejects(MEMBER, MEMBER)   // arity 2

            .autoEdgeCases()
            .edgeCaseMdx("member reference",              "[Geo].[All Geo].[North].DataMember")
            .edgeCaseMdx("hierarchy/dimension reference",  "[Geo].DataMember")

            .waive(Promise.RESULT,
                    "the members of the test catalog inherit MemberBase.getDataMember(), which returns"
                            + " null; the catalog has no parent-child hierarchy, so there is no data"
                            + " member to assert")

            .dependsOn("[Geo].[All Geo].[North].DataMember")

            .scalarResultStyle("[Geo].[All Geo].[North].DataMember.Name")
            .build();
}
