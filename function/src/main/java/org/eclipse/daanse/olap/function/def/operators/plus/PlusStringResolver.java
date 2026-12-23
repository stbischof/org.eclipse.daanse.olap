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
package org.eclipse.daanse.olap.function.def.operators.plus;

import org.eclipse.daanse.olap.api.DataType;
import org.eclipse.daanse.olap.api.function.FunctionResolver;
import org.eclipse.daanse.olap.api.query.component.Expression;
import org.eclipse.daanse.olap.function.core.resolver.ParametersCheckingFunctionDefinitionResolver;
import org.eclipse.daanse.olap.util.type.TypeUtil;
import org.osgi.service.component.annotations.Component;

@Component(service = FunctionResolver.class)
public class PlusStringResolver extends ParametersCheckingFunctionDefinitionResolver {

    public PlusStringResolver() {
        super(new PlusStringOperatorDef());
    }

    /**
     * Joins texts only: each operand is a text or NULL, and one is a text. A member or a number beside a text is
     * left to the numeric +, as before -- SSAS decides by the values at run time (1 + "2" = 3; "a" + 1 and "a" + a
     * numeric measure are a type mismatch), which an overload chosen by static types cannot copy, and nothing that
     * needs it is known. Without this check a member would reach the text overload through its value.
     */
    @Override
    protected boolean checkExpressions(Expression[] expressions) {
        boolean text = false;
        for (Expression expression : expressions) {
            DataType category = TypeUtil.typeToCategory(expression.getType());
            if (category == DataType.STRING) {
                text = true;
            } else if (category != DataType.NULL) {
                return false;
            }
        }
        return text;
    }
}
