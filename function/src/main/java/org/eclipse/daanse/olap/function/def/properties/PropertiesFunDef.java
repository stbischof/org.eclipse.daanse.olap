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
package org.eclipse.daanse.olap.function.def.properties;

import java.util.List;
import java.util.Optional;

import org.eclipse.daanse.mdx.model.api.expression.operation.MethodOperationAtom;
import org.eclipse.daanse.mdx.model.api.expression.operation.OperationAtom;
import org.eclipse.daanse.olap.api.DataType;
import org.eclipse.daanse.olap.api.calc.Calc;
import org.eclipse.daanse.olap.api.calc.MemberCalc;
import org.eclipse.daanse.olap.api.calc.StringCalc;
import org.eclipse.daanse.olap.api.calc.compiler.ExpressionCompiler;
import org.eclipse.daanse.olap.api.query.component.ResolvedFunCall;
import org.eclipse.daanse.olap.function.core.FunctionMetaDataR;
import org.eclipse.daanse.olap.function.core.FunctionParameterR;
import org.eclipse.daanse.olap.function.core.AbstractFunctionDefinition;

public class PropertiesFunDef extends AbstractFunctionDefinition {
    static OperationAtom functionAtom = new MethodOperationAtom("Properties");
    public static final FunctionParameterR[] PARAMETER_TYPES = { FunctionParameterR.param(DataType.MEMBER).describedAs("Member"),
            FunctionParameterR.param(DataType.STRING, "String").describedAs("Value") };

    static final List<String> RESERVED_WORDS = List.of("TYPED");
    public static final FunctionParameterR[] TYPED_PARAMETER_TYPES = { FunctionParameterR.param(DataType.MEMBER).describedAs("Member"),
            FunctionParameterR.param(DataType.STRING, "String").describedAs("Value"),
            new FunctionParameterR(DataType.SYMBOL, "Flag", Optional.of(RESERVED_WORDS))
                    .describedAs("TYPED: the value in its own type") };

    public PropertiesFunDef(DataType returnType) {
        this(returnType, false);
    }

    /** With {@code typed} the call is Properties(name, TYPED); this engine answers a property in its type either way. */
    public PropertiesFunDef(DataType returnType, boolean typed) {
        super(new FunctionMetaDataR(functionAtom, "Returns the value of a member property.",
                returnType, typed ? TYPED_PARAMETER_TYPES : PARAMETER_TYPES)
                .withTextKey(typed ? "Member.Properties.Typed.Function" : "Member.Properties.Function")
                .caption("Member.Properties Function"));
    }

    @Override
    public Calc<?> compileCall(ResolvedFunCall call, ExpressionCompiler compiler) {
        final MemberCalc memberCalc = compiler.compileMember(call.getArg(0));
        final StringCalc stringCalc = compiler.compileString(call.getArg(1));
        return new PropertiesCalc(call.getType(), memberCalc, stringCalc);
    }


}
