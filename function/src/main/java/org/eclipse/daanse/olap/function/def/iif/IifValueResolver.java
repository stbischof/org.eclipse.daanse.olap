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
package org.eclipse.daanse.olap.function.def.iif;

import org.eclipse.daanse.mdx.model.api.expression.operation.FunctionOperationAtom;
import org.eclipse.daanse.mdx.model.api.expression.operation.OperationAtom;
import org.eclipse.daanse.olap.api.DataType;
import org.eclipse.daanse.olap.api.function.FunctionMetaData;
import org.eclipse.daanse.olap.api.function.FunctionResolver;
import org.eclipse.daanse.olap.api.query.component.Expression;
import org.eclipse.daanse.olap.api.type.BooleanType;
import org.eclipse.daanse.olap.api.type.DateTimeType;
import org.eclipse.daanse.olap.api.type.NumericType;
import org.eclipse.daanse.olap.api.type.StringType;
import org.eclipse.daanse.olap.api.type.Type;
import org.eclipse.daanse.olap.function.core.FunctionMetaDataR;
import org.eclipse.daanse.olap.function.core.FunctionParameterR;
import org.eclipse.daanse.olap.function.core.resolver.ParametersCheckingFunctionDefinitionResolver;
import org.osgi.service.component.annotations.Component;

/**
 * IIf between two values of different kinds, such as a text and a number: the result is the value of the chosen
 * branch, unchanged, as SSAS returns a Variant ({@code IIf(1 = 1, "a", 1)} is "a"). Values of one kind keep their
 * own overload.
 */
@Component(service = FunctionResolver.class)
public class IifValueResolver extends ParametersCheckingFunctionDefinitionResolver {

    // IIf(<Logical Expression>, <Value Expression>, <Value Expression>)
    static final OperationAtom atom = new FunctionOperationAtom("IIf");
    private static String DESCRIPTION = "Returns one of two values of any kind determined by a logical test.";

    private static FunctionParameterR[] params = new FunctionParameterR[] {
            FunctionParameterR.param(DataType.LOGICAL, "Condition").describedAs("Condition"),
            FunctionParameterR.param(DataType.VALUE, "TruePart").describedAs("Value returned when Condition is true"),
            FunctionParameterR.param(DataType.VALUE, "FalsePart").describedAs("Value returned when Condition is false") };
    static FunctionMetaData metadata = new FunctionMetaDataR(atom, DESCRIPTION, DataType.VALUE, params)
            .withTextKey("IIf.Value.Function").caption("IIf for Value Function");

    public IifValueResolver() {
        super(new IifFunDef(metadata));
    }

    /**
     * Only a text beside a value of another kind: for two of one kind, and for NULL or a member beside one, the typed
     * overloads stay the only match, else every such call would match twice and fail as ambiguous.
     */
    @Override
    protected boolean checkExpressions(Expression[] expressions) {
        return expressions.length == 3 && mixed(expressions[1].getType(), expressions[2].getType());
    }

    private static boolean mixed(Type a, Type b) {
        return a instanceof StringType && otherScalar(b)
                || b instanceof StringType && otherScalar(a);
    }

    private static boolean otherScalar(Type type) {
        return type instanceof NumericType
                || type instanceof BooleanType
                || type instanceof DateTimeType;
    }
}
