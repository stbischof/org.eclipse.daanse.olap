/*
* Copyright (c) 2026 Contributors to the Eclipse Foundation.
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
package org.eclipse.daanse.olap.function.core.resolver;

import java.util.ArrayList;
import java.util.List;

import org.eclipse.daanse.olap.api.DataType;
import org.eclipse.daanse.olap.api.function.ArgumentBinding;
import org.eclipse.daanse.olap.api.function.FunctionDefinition;
import org.eclipse.daanse.olap.api.function.FunctionMetaData;
import org.eclipse.daanse.olap.api.function.FunctionParameter;
import org.eclipse.daanse.olap.api.function.FunctionResolutionResult;
import org.eclipse.daanse.olap.api.function.FunctionResolver.Conversion;
import org.eclipse.daanse.olap.api.query.component.Expression;

public record FunctionResolutionResultR(FunctionDefinition definition, FunctionMetaData matchedMetaData,
        List<ArgumentBinding> bindings, List<Conversion> conversions) implements FunctionResolutionResult {

    /** For hand-written resolvers; {@link #boundTo} adds the argument trace. */
    public static FunctionResolutionResultR of(FunctionDefinition definition, List<Conversion> conversions) {
        return new FunctionResolutionResultR(definition, definition.getFunctionMetaData(), List.of(), conversions);
    }

    /**
     * This match with the binding of every argument to the parameter of the matched signature it fills -- the last
     * parameter takes the repetitions -- as the generated resolvers give it; a hand-written resolver answered an empty
     * list. A conversion does not say which argument it converts, so the bindings carry no
     * cost; the conversions stay on the result as the resolver recorded them.
     */
    public FunctionResolutionResultR boundTo(Expression[] args) {
        FunctionParameter[] parameters = matchedMetaData.parameters();
        List<ArgumentBinding> bound = new ArrayList<>(args.length);
        for (int i = 0; i < args.length; i++) {
            int parameter = parameters.length == 0 ? -1 : Math.min(i, parameters.length - 1);
            DataType declared = parameter < 0 ? args[i].getCategory()
                    : parameters[parameter].dataType();
            bound.add(new ArgumentBinding(i, parameter, args[i].getCategory(), declared, 0));
        }
        return new FunctionResolutionResultR(definition, matchedMetaData, List.copyOf(bound), conversions);
    }
}
