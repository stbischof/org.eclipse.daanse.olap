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
package org.eclipse.daanse.olap.function.def.nonstandard;

import static org.eclipse.daanse.olap.function.core.FunctionParameterR.param;

import java.util.List;
import java.util.Optional;

import org.eclipse.daanse.mdx.model.api.expression.operation.OperationAtom;
import org.eclipse.daanse.olap.api.DataType;
import org.eclipse.daanse.olap.api.function.FunctionMetaData;
import org.eclipse.daanse.olap.api.function.FunctionResolutionResult;
import org.eclipse.daanse.olap.api.function.FunctionResolver;
import org.eclipse.daanse.olap.api.query.Validator;
import org.eclipse.daanse.olap.api.query.component.Expression;
import org.eclipse.daanse.olap.api.query.component.Literal;
import org.eclipse.daanse.olap.exceptions.InvalidArgumentException;
import org.eclipse.daanse.olap.function.core.FunctionMetaDataR;
import org.eclipse.daanse.olap.function.core.resolver.FunctionResolutionResultR;
import org.eclipse.daanse.olap.function.core.resolver.NoExpressionRequiredFunctionResolver;
import org.eclipse.daanse.olap.query.base.Expressions;
import org.osgi.service.component.annotations.Component;

@Component(service = FunctionResolver.class)
public class CastResolver extends NoExpressionRequiredFunctionResolver {

    /** The words a query may write behind AS, in the spelling the description of Cast uses. */
    static final List<String> TARGET_TYPE_WORDS = List.of("String", "Numeric", "Integer", "Boolean",
            "DateTime");

    @Override
    public Optional<FunctionResolutionResult> resolve(
        Expression[] args, Validator validator)
    {
        if (args.length != 2) {
            return Optional.empty();
        }
        if (!(args[1] instanceof Literal literal)) {
            return Optional.empty();
        }
        String typeName = (String) literal.getValue();
        DataType returnCategory = categoryOf(typeName);

        FunctionMetaData functionMetaData = new FunctionMetaDataR(CastFunDef.functionAtom, "Converts values to another type.",
                returnCategory, Expressions.functionParameterOf(args));
        return Optional.of(FunctionResolutionResultR.of(new CastFunDef(functionMetaData), List.<Conversion>of()).boundTo(args));
    }

    private static DataType categoryOf(String typeName) {
        if (typeName.equalsIgnoreCase("String")) {
            return DataType.STRING;
        }
        if (typeName.equalsIgnoreCase("Numeric")) {
            return DataType.NUMERIC;
        }
        if (typeName.equalsIgnoreCase("Integer")) {
            return DataType.INTEGER;
        }
        if (typeName.equalsIgnoreCase("Boolean") || typeName.equalsIgnoreCase(DataType.LOGICAL.getName())) {
            return DataType.LOGICAL;
        }
        // the engine writes a cast of its own with the name of the category, so both words count
        if (typeName.equalsIgnoreCase("DateTime") || typeName.equalsIgnoreCase(DataType.DATE_TIME.getName())) {
            return DataType.DATE_TIME;
        }
        throw new InvalidArgumentException(
                "Cast converts to " + String.join(", ", TARGET_TYPE_WORDS) + ", not to '" + typeName + "'");
    }

    @Override
    public OperationAtom getFunctionAtom() {
        return CastFunDef.functionAtom;
    }

    @Override
    public List<String> getReservedWords() {
        return TARGET_TYPE_WORDS;
    }

    private static final List<FunctionMetaData> REPRESENTATIVE_METADATAS = List.of(
        FunctionMetaDataR.of(CastFunDef.functionAtom, "Converts values to another type.", DataType.VALUE,
            param(DataType.VALUE).describedAs("Value"),
            param(DataType.STRING, "Type_Name").describedAs("Type Name")
                .reserved(TARGET_TYPE_WORDS.toArray(String[]::new))).withTextKey("Cast.Function"));

    @Override
    public List<FunctionMetaData> getRepresentativeFunctionMetaDatas() {
        return REPRESENTATIVE_METADATAS;
    }
}
