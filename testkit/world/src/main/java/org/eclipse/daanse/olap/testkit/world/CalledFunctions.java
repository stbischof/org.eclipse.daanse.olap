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
 *   Stefan Bischof (bipolis.org) - initial
 */
package org.eclipse.daanse.olap.testkit.world;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import org.eclipse.daanse.mdx.model.api.expression.operation.CaseOperationAtom;
import org.eclipse.daanse.mdx.model.api.expression.operation.FunctionOperationAtom;
import org.eclipse.daanse.mdx.model.api.expression.operation.MethodOperationAtom;
import org.eclipse.daanse.mdx.model.api.expression.operation.OperationAtom;
import org.eclipse.daanse.mdx.model.api.expression.operation.PlainPropertyOperationAtom;
import org.eclipse.daanse.olap.api.query.component.Query;
import org.eclipse.daanse.olap.api.query.component.ResolvedFunCall;
import org.eclipse.daanse.olap.function.def.FunctionGroup;
import org.eclipse.daanse.olap.query.component.MdxVisitorImpl;

/**
 * The functions a compiled query calls, read from its tree of resolved calls rather than from its text: functions,
 * methods and properties ({@code .Children}) by the name the function reference gives them, and {@code CASE}.
 * Operators, parentheses and braces are the language's syntax and not counted, and so is a {@code Cache} the
 * engine wraps around an expression itself.
 */
public final class CalledFunctions {

    /** A function a query calls, and the group of the package that defines it (null outside the packages). */
    public record Called(String name, String group) {
    }

    private CalledFunctions() {
    }

    /** The functions in the order the tree first meets them, each once; {@code mdx} is the query as written. */
    public static List<Called> of(Query query, String mdx) {
        boolean cacheWritten = mdx != null && mdx.toLowerCase(Locale.ROOT).matches("(?s).*\\bcache\\s*\\(.*");
        Set<Called> called = new LinkedHashSet<>();
        if (query == null) {
            return List.of();
        }
        query.accept(new MdxVisitorImpl() {
            @Override
            public Object visitResolvedFunCall(ResolvedFunCall call) {
                OperationAtom atom = call.getFunDef().getFunctionMetaData().operationAtom();
                String name = switch (atom) {
                case FunctionOperationAtom f -> f.name();
                case MethodOperationAtom m -> m.name();
                case PlainPropertyOperationAtom p -> p.name();
                case CaseOperationAtom c -> "CASE";
                default -> null;
                };
                if (name != null && !("Cache".equalsIgnoreCase(name) && !cacheWritten)) {
                    called.add(new Called(name, FunctionGroup.of(call.getFunDef().getClass())
                            .map(FunctionGroup::spoken).orElse(null)));
                }
                return null;
            }
        });
        return new ArrayList<>(called);
    }
}
