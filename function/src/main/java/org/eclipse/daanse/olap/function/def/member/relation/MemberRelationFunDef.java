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
package org.eclipse.daanse.olap.function.def.member.relation;

import org.eclipse.daanse.olap.api.calc.Calc;
import org.eclipse.daanse.olap.api.calc.MemberCalc;
import org.eclipse.daanse.olap.api.calc.compiler.ExpressionCompiler;
import org.eclipse.daanse.olap.api.function.FunctionMetaData;
import org.eclipse.daanse.olap.api.query.component.ResolvedFunCall;
import org.eclipse.daanse.olap.function.core.AbstractFunctionDefinition;

/** IsLeaf, IsAncestor and IsSibling: whether a member, or two members, stand in a relation in their hierarchy. */
public class MemberRelationFunDef extends AbstractFunctionDefinition {

    private final MemberRelation relation;

    public MemberRelationFunDef(FunctionMetaData functionMetaData, MemberRelation relation) {
        super(functionMetaData);
        this.relation = relation;
    }

    @Override
    public Calc<?> compileCall(ResolvedFunCall call, ExpressionCompiler compiler) {
        MemberCalc first = compiler.compileMember(call.getArg(0));
        if (call.getArgCount() == 1) {
            return new MemberRelationCalc(call.getType(), relation, first);
        }
        return new MemberRelationCalc(call.getType(), relation, first, compiler.compileMember(call.getArg(1)));
    }
}
