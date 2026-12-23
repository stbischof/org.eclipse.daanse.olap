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

import java.util.Collection;
import java.util.List;

import org.eclipse.daanse.mdx.model.api.expression.operation.OperationAtom;
import org.eclipse.daanse.olap.api.DataType;
import org.eclipse.daanse.olap.api.function.FunctionMetaData;
import org.eclipse.daanse.olap.api.query.component.Expression;
import org.eclipse.daanse.olap.function.core.FunctionPrinter;
import org.eclipse.daanse.olap.query.base.Expressions;

/**
 * Renders operation atoms, calls and declarations as the engine does. Contracts write
 * signatures in the form of {@link #ofDeclaration}.
 */
public final class SignatureText {

    private SignatureText() {
    }

    /** A call, for example {@code Head(<Set>, <Numeric Expression>)}. */
    public static String ofCall(OperationAtom atom, Expression[] args) {
        return FunctionPrinter.getSignature(atom, DataType.UNKNOWN, Expressions.categoriesOf(args));
    }

    /** A call with arguments of these categories. */
    public static String ofCall(OperationAtom atom, DataType[] argumentCategories) {
        return FunctionPrinter.getSignature(atom, DataType.UNKNOWN, argumentCategories);
    }

    /** A declared overload, for example {@code <Set> Head(<Set>, <Numeric Expression>)}. */
    public static String ofDeclaration(FunctionMetaData functionMetaData) {
        return FunctionPrinter.getSignature(functionMetaData);
    }

    /** Declarations, sorted, one per line. */
    public static String ofDeclarations(Collection<FunctionMetaData> functionMetaDatas) {
        return functionMetaDatas.stream()
                .map(SignatureText::ofDeclaration)
                .sorted()
                .reduce((a, b) -> a + System.lineSeparator() + b)
                .orElse("");
    }

    /** An atom, for example {@code Head (FunctionOperationAtom)}. */
    public static String ofAtom(OperationAtom atom) {
        return atom.name() + " (" + atom.getClass().getSimpleName() + ")";
    }

    /** The values, sorted, one per line. */
    public static String lines(List<String> values) {
        return values.stream().sorted().reduce((a, b) -> a + System.lineSeparator() + b).orElse("");
    }
}