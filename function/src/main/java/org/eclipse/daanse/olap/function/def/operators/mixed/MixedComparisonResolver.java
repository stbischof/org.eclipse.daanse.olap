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
package org.eclipse.daanse.olap.function.def.operators.mixed;

import java.util.function.IntPredicate;

import org.eclipse.daanse.olap.api.query.component.Expression;
import org.eclipse.daanse.olap.api.type.DateTimeType;
import org.eclipse.daanse.olap.api.type.StringType;
import org.eclipse.daanse.olap.api.type.Type;
import org.eclipse.daanse.olap.function.core.resolver.ParametersCheckingFunctionDefinitionResolver;

/**
 * Resolves a comparison only when one side is a text and the other is not: two texts and two numbers keep their
 * typed operators, so no call of one kind matches twice. Two dates resolve here too, since no typed operator
 * takes them; Analysis Services compares them in time.
 */
public abstract class MixedComparisonResolver extends ParametersCheckingFunctionDefinitionResolver {

    MixedComparisonResolver(String operator, String caption, IntPredicate holds) {
        super(new MixedComparisonDef(operator, caption, holds));
    }

    @Override
    protected boolean checkExpressions(Expression[] expressions) {
        return mixed(expressions) || expressions.length == 2 && expressions[0].getType() instanceof DateTimeType
                && expressions[1].getType() instanceof DateTimeType;
    }

    /** Whether one of two operands is a text and the other is not; the text operators leave such a call alone. */
    public static boolean mixed(Expression[] expressions) {
        return expressions.length == 2 && mixed(expressions[0].getType(), expressions[1].getType());
    }

    private static boolean mixed(Type a, Type b) {
        return a instanceof StringType && !(b instanceof StringType) || b instanceof StringType && !(a instanceof StringType);
    }
}
