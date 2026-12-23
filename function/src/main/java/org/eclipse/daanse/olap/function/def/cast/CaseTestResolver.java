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
import org.eclipse.daanse.olap.query.base.Expressions;
import org.osgi.service.component.annotations.Component;

@Component(service = FunctionResolver.class)
public class CaseTestResolver  implements FunctionResolver {
    @Override
    public Optional<FunctionResolutionResult> resolve(Expression[] args, Validator validator) {
        // one WHEN clause at least: CASE ELSE x END has only its default, and reading the first branch threw
        // ArrayIndexOutOfBoundsException instead of naming no matching function
        if (args.length < 2) {
            return Optional.empty();
        }
        Optional<FunctionResolutionResult> sameKind = resolve(args, validator, args[1].getCategory());
        // Branches of different scalar kinds -- a text in one, a number or NULL in another -- give a value of either
        // kind: Analysis Services answers a text at the top of a hierarchy and a ratio below it from one CASE. Mondrian
        // asked one kind of all branches.
        return sameKind.isPresent() ? sameKind : resolve(args, validator, DataType.VALUE);
    }

    private static Optional<FunctionResolutionResult> resolve(Expression[] args, Validator validator,
            DataType returnType) {
        List<Conversion> conversions = new ArrayList<>();
        int j = 0;
        int clauseCount = args.length / 2;
        int mismatchingArgs = 0;
        for (int i = 0; i < clauseCount; i++) {
            if (!validator.canConvert(j, args[j++], DataType.LOGICAL, conversions)) {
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
                .of(new CaseTestFunDef(returnType, Expressions.functionParameterOf(args)), conversions));
    }

    @Override
    public boolean requiresScalarExpressionOnArgument(int k) {
        return true;
    }

    @Override
    public OperationAtom getFunctionAtom() {

        return CaseTestFunDef.functionAtom;
    }

    private static final List<FunctionMetaData> REPRESENTATIVE_METADATAS = List.of(
            FunctionMetaDataR.of(CaseTestFunDef.functionAtom, CaseTestFunDef.DESCRIPTION, DataType.VALUE,
                    param(DataType.LOGICAL, "Condition").describedAs("Condition").repeatable(1),
                    param(DataType.VALUE, "Value_Expression").describedAs("Value Expression").repeatable(1),
                    param(DataType.VALUE, "Else_Value").describedAs("Else_Value").asOptional()));

    @Override
    public List<FunctionMetaData> getRepresentativeFunctionMetaDatas() {
        return REPRESENTATIVE_METADATAS;
    }

}
