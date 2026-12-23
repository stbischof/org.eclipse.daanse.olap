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
package org.eclipse.daanse.olap.function.def.set.addcalculatedmembers;

import org.eclipse.daanse.olap.testkit.function.FunctionContract;
import static org.eclipse.daanse.olap.api.DataType.MEMBER;
import static org.eclipse.daanse.olap.api.DataType.NUMERIC;
import static org.eclipse.daanse.olap.api.DataType.SET;

import org.eclipse.daanse.olap.api.calc.ResultStyle;
import org.eclipse.daanse.olap.testkit.function.FunctionContract.Promise;

/**
 * The contract of the MDX function {@code AddCalculatedMembers(<Set>)}, which appends the
 * calculated members of the set's hierarchy to the set and never removes a member.
 *
 * <p>The resolver requires the argument expression itself to be a Set. It does not honour the
 * Member/Level/Tuple -&gt; Set conversions that the declared {@code <Set>} parameter allows, which
 * is why SIGNATURE is waived. A Set of tuples is not rejected: the resolver throws
 * {@code IllegalArgumentException}; no case covers that.
 */
public final class AddCalculatedMembersContract {

    private AddCalculatedMembersContract() {
    }

    public static final FunctionContract CONTRACT = FunctionContract.of("AddCalculatedMembers")
            .signatures("<Set> AddCalculatedMembers(<Set>)")
            .returns(SET)
            .arity(1, 1)

            .resolvesTo(AddCalculatedMembersFunDef.class, SET)
            .rejects(MEMBER)                       // converts to Set, but is not a Set expression
            .rejects(NUMERIC)
            .rejects()                             // arity 0
            .rejects(SET, SET)                     // arity 2

            .autoEdgeCases()
            .edgeCaseMdx("empty set",            "AddCalculatedMembers({})")
            .edgeCaseMdx("no calculated members", "AddCalculatedMembers([Geo].Members)")

            // [Geo] has no calculated members: the set passes through unchanged
            .value("SetToStr(AddCalculatedMembers([Geo].Members))", "{[Geo].[Geo].[All Geo], [Geo].[Geo].[North], "
                            + "[Geo].[Geo].[North].[A], [Geo].[Geo].[North].[B], "
                            + "[Geo].[Geo].[South], [Geo].[Geo].[South].[C], "
                            + "[Geo].[Geo].[South].[D], [Geo].[Geo].[South].[E]}")
            // members are only ever appended
            .value("Count(AddCalculatedMembers([Measures].Members)) >= Count([Measures].Members)", "true")

            .dependsOn("AddCalculatedMembers([Geo].Members)")
            .dependsOn("AddCalculatedMembers([Measures].Members)")

            .resultStyle("AddCalculatedMembers([Geo].Members)", ResultStyle.MUTABLE_LIST, ResultStyle.MUTABLE_LIST)
            .resultStyle("AddCalculatedMembers([Geo].Members)", ResultStyle.ITERABLE, ResultStyle.MUTABLE_LIST)
            .independentMutableList("AddCalculatedMembers([Geo].Members)")

            .waive(Promise.SIGNATURE,
                    "the resolver accepts only an expression of SetType; the declared <Set> parameter"
                            + " also admits Member, Level and Tuple by conversion, which the resolver"
                            + " refuses")
            .build();
}
