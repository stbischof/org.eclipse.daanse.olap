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
package org.eclipse.daanse.olap.function.def.cast;

import static org.eclipse.daanse.olap.function.core.FunctionParameterR.param;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.eclipse.daanse.mdx.model.api.expression.operation.OperationAtom;
import org.eclipse.daanse.olap.api.DataType;
import org.eclipse.daanse.olap.api.function.FunctionMetaData;
import org.eclipse.daanse.olap.api.function.FunctionResolutionResult;
import org.eclipse.daanse.olap.api.function.FunctionResolver;
import org.eclipse.daanse.olap.api.query.Validator;
import org.eclipse.daanse.olap.api.query.component.Expression;
import org.eclipse.daanse.olap.common.Util;
import org.eclipse.daanse.olap.function.core.FunctionMetaDataR;
import org.eclipse.daanse.olap.function.core.resolver.FunctionResolutionResultR;
import org.eclipse.daanse.olap.function.core.resolver.NoExpressionRequiredFunctionResolver;
import org.eclipse.daanse.olap.query.base.Expressions;
import org.osgi.service.component.annotations.Component;

@Component(service = FunctionResolver.class)
public class CaseMatchResolver extends NoExpressionRequiredFunctionResolver {

    public CaseMatchResolver() {
    }

    @Override
    public Optional<FunctionResolutionResult> resolve(Expression[] args, Validator validator) {
        List<Conversion> conversions = new ArrayList<>();
        if (args.length < 3) {
            return Optional.empty();
        }
        DataType valueType = args[0].getCategory();
        DataType returnType = args[2].getCategory();
        int j = 0;
        int clauseCount = (args.length - 1) / 2;
        int mismatchingArgs = 0;
        if (!validator.canConvert(j, args[j++], valueType, conversions)) {
            mismatchingArgs++;
        }
        for (int i = 0; i < clauseCount; i++) {
            if (!validator.canConvert(j, args[j++], valueType, conversions)) {
                mismatchingArgs++;
            }
            if (!validator.canConvert(j, args[j++], returnType, conversions)) {
                mismatchingArgs++;
            }
        }

        if (j < args.length && !validator.canConvert(j, args[j++], returnType, conversions)) {
            mismatchingArgs++;
        }

        Util.assertTrue(j == args.length);
        if (mismatchingArgs != 0) {
            return Optional.empty();
        }

        return Optional.of(FunctionResolutionResultR
                .of(new CaseMatchFunDef(returnType, Expressions.functionParameterOf(args)), conversions));
    }

    @Override
    public boolean requiresScalarExpressionOnArgument(int k) {
        return true;
    }

    @Override
    public OperationAtom getFunctionAtom() {
        return CaseMatchFunDef.functionAtom;
    }

    private static final List<FunctionMetaData> REPRESENTATIVE_METADATAS = List.of(
            FunctionMetaDataR.of(CaseMatchFunDef.functionAtom, CaseMatchFunDef.DESCRIPTION, DataType.VALUE,
                    param(DataType.VALUE, "Match_Expression").describedAs("Match Expression"),
                    param(DataType.VALUE, "Case_Value").repeatable(1).describedAs("Case Value"),
                    param(DataType.VALUE, "Value_Expression").repeatable(1).describedAs("Value Expression"),
                    param(DataType.VALUE, "Else_Value").asOptional().describedAs("Else_Value")));

    @Override
    public List<FunctionMetaData> getRepresentativeFunctionMetaDatas() {
        return REPRESENTATIVE_METADATAS;
    }
}