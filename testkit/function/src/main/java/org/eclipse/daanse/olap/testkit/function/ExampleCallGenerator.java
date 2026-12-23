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
package org.eclipse.daanse.olap.testkit.function;

import java.util.ArrayList;
import java.util.List;

import org.eclipse.daanse.mdx.model.api.expression.operation.*;
import org.eclipse.daanse.olap.api.DataType;
import org.eclipse.daanse.olap.api.function.FunctionMetaData;
import org.eclipse.daanse.olap.api.function.FunctionParameter;

/**
 * Builds an example call for a declared overload, as seed of a minimal contract. The call is
 * syntactically valid but not necessarily meaningful: it serves a {@code RESOLUTION} case,
 * not a {@code RESULT} case.
 */
public final class ExampleCallGenerator {

    private ExampleCallGenerator() {
    }

    /** The argument categories of a canonical call to this overload. */
    public static DataType[] argumentsFor(FunctionMetaData metaData) {
        List<DataType> args = new ArrayList<>();
        int emitted = 0;
        int minArity = metaData.minArity();
        FunctionParameter[] parameters = metaData.parameters();
        for (int i = 0; i < parameters.length; i++) {
            FunctionParameter parameter = parameters[i];
            if (parameter.repeatGroup() > 0) {
                // a repeat group appears whole, twice: CASE WHEN c THEN v gives [c, v, c, v]; emitting only its
                // first parameter twice gave [c, c]
                int group = parameter.repeatGroup();
                List<DataType> unit = new ArrayList<>();
                while (i < parameters.length && parameters[i].repeatGroup() == group) {
                    unit.add(parameters[i].dataType());
                    i++;
                }
                i--;
                args.addAll(unit);
                args.addAll(unit);
                emitted += 2 * unit.size();
                continue;
            }
            if ((parameter.optional() || parameter.skippable()) && emitted >= minArity) {
                continue;   // trailing optionals stay out of the canonical call
            }
            args.add(parameter.dataType());
            emitted++;
        }
        return args.toArray(DataType[]::new);
    }

    public static String mdxShapeOf(FunctionMetaData metaData, String... argumentTexts) {
        OperationAtom atom = metaData.operationAtom();
        String name = atom.name();
        List<String> a = List.of(argumentTexts);
        return switch (atom) {
        case FunctionOperationAtom ignored      -> name + "(" + String.join(", ", a) + ")";
        case MethodOperationAtom ignored        -> a.get(0) + "." + name + "("
                                                     + String.join(", ", a.subList(1, a.size())) + ")";
        case PlainPropertyOperationAtom ignored -> a.get(0) + "." + name;
        case InfixOperationAtom ignored         -> a.get(0) + " " + name + " " + a.get(1);
        case PrefixOperationAtom ignored        -> name + " " + a.get(0);
        case PostfixOperationAtom ignored       -> a.get(0) + " " + name;
        case BracesOperationAtom ignored        -> "{" + String.join(", ", a) + "}";
        case ParenthesesOperationAtom ignored   -> "(" + String.join(", ", a) + ")";
        default -> throw new IllegalArgumentException(
                "no example shape for " + atom.getClass().getSimpleName()
                        + "; Cast, Case and Empty need a hand-written contract");
        };
    }
}