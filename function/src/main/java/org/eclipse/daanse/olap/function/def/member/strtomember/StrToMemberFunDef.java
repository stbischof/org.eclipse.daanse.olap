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
package org.eclipse.daanse.olap.function.def.member.strtomember;

import org.eclipse.daanse.mdx.model.api.expression.operation.FunctionOperationAtom;
import org.eclipse.daanse.mdx.model.api.expression.operation.OperationAtom;
import org.eclipse.daanse.olap.api.DataType;
import org.eclipse.daanse.olap.api.calc.Calc;
import org.eclipse.daanse.olap.api.calc.StringCalc;
import org.eclipse.daanse.olap.api.calc.compiler.ExpressionCompiler;
import org.eclipse.daanse.olap.api.function.FunctionMetaData;
import org.eclipse.daanse.olap.api.query.component.ResolvedFunCall;
import org.eclipse.daanse.olap.function.core.FunctionMetaDataR;
import org.eclipse.daanse.olap.function.core.FunctionParameterR;
import org.eclipse.daanse.olap.function.core.AbstractFunctionDefinition;
import org.eclipse.daanse.olap.function.def.strtoset.StrToSetFunDef;

import java.util.List;
import java.util.Optional;

public class StrToMemberFunDef extends AbstractFunctionDefinition {

    static OperationAtom functionAtom = new FunctionOperationAtom("StrToMember");

    static final List<String> RESERVED_WORDS = List.of(StrToSetFunDef.CONSTRAINED);

    static FunctionMetaData functionMetaData = new FunctionMetaDataR(functionAtom,
            "Returns a member from a unique name String in MDX format.", DataType.MEMBER,
            new FunctionParameterR[] { FunctionParameterR.param(DataType.STRING, "String").describedAs("String"),
                    new FunctionParameterR(DataType.SYMBOL, "Constrained", Optional.of(RESERVED_WORDS))
                            .describedAs("CONSTRAINED: the string names a member and nothing else.").asOptional() })
            .withTextKey("StrToMember.Function").caption("StrToMember Function");

    public StrToMemberFunDef() {
        super(functionMetaData);
    }

    @Override
    public Calc<?> compileCall(ResolvedFunCall call, ExpressionCompiler compiler) {
        final StringCalc stringCalc = compiler.compileString(call.getArg(0));
        return new StrToMemberCalc(call.getType(), stringCalc, call.getArgCount() == 2);
    }
}