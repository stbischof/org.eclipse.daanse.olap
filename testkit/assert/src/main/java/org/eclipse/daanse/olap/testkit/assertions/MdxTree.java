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
package org.eclipse.daanse.olap.testkit.assertions;

import java.util.Set;

import org.eclipse.daanse.mdx.model.api.expression.operation.OperationAtom;
import org.eclipse.daanse.mdx.parser.api.MdxParserException;
import org.eclipse.daanse.mdx.parser.api.MdxParserProvider;
import org.eclipse.daanse.olap.api.query.component.Expression;
import org.eclipse.daanse.olap.api.query.component.FunctionCall;
import org.eclipse.daanse.olap.common.Util;
import org.eclipse.daanse.olap.query.base.ExpressionProviderImpl;

/**
 * An MDX expression as the given parser reads it, turned into the engine's unresolved tree - before any cube,
 * function table or validation sees it. For example
 * {@code MdxTree.of("[A] * [B] AS S", parser).isOperator("AS").argument(0).isOperator("*")}.
 *
 * <p>The tree is what the parser decided; the engine only resolves it later. A form the parser reads wrongly
 * ({@code IS EMPTY} as {@code IS NULL}) or refuses shows here with the parser named, so the same check run over
 * every parser turns a disagreement between them into a red case instead of a surprise further down.
 */
public final class MdxTree {

    private final String mdx;
    private final String parserName;
    private final String path;
    private final Expression node;

    private MdxTree(String mdx, String parserName, String path, Expression node) {
        this.mdx = mdx;
        this.parserName = parserName;
        this.path = path;
        this.node = node;
    }

    /**
     * Parses {@code mdx} as an expression with {@code parser} and converts it; a parse error comes back as an
     * {@link AssertionError} that names the parser and keeps the parser's message.
     */
    public static MdxTree of(String mdx, MdxParserProvider parser) {
        String parserName = parser.getClass().getSimpleName();
        try {
            Expression tree = new ExpressionProviderImpl()
                    .createExpression(parser.newParser(mdx, Set.of()).parseExpression());
            return new MdxTree(mdx, parserName, "the expression", tree);
        } catch (MdxParserException | RuntimeException e) {
            throw new AssertionError(parserName + " does not read " + mdx + ": " + e.getMessage(), e);
        }
    }

    /** The node in the engine's unresolved form. */
    public Expression node() {
        return node;
    }

    /** The operation atom of the node, which must be a call. */
    public OperationAtom operator() {
        return call().getOperationAtom();
    }

    /** Fails unless the node is a call whose operator has this name (case ignored, as MDX does). */
    public MdxTree isOperator(String name) {
        if (!(node instanceof FunctionCall call) || !call.getOperationAtom().name().equalsIgnoreCase(name)) {
            throw AssertionMessages.mismatch("operator of " + path + " read by " + parserName, "MDX", mdx, name,
                    describe(node), "Node: " + Util.unparse(node));
        }
        return this;
    }

    /** Fails unless the node is a call whose operation atom is of this kind (function, method, infix, ...). */
    public MdxTree isOperatorKind(Class<? extends OperationAtom> kind) {
        if (!kind.isInstance(operator())) {
            throw AssertionMessages.mismatch("kind of operator of " + path + " read by " + parserName, "MDX", mdx,
                    kind.getSimpleName(), describe(node), "Node: " + Util.unparse(node));
        }
        return this;
    }

    /** Fails unless the node is a call with this many arguments. */
    public MdxTree hasArgumentCount(int count) {
        if (call().getArgCount() != count) {
            throw AssertionMessages.mismatch("arguments of " + path + " read by " + parserName, "MDX", mdx,
                    String.valueOf(count), String.valueOf(call().getArgCount()), "Node: " + Util.unparse(node));
        }
        return this;
    }

    /** Fails unless the node is of this class of the engine's tree (an Id, a literal, a call ...). */
    public MdxTree isNode(Class<?> type) {
        if (!type.isInstance(node)) {
            throw AssertionMessages.mismatch("node of " + path + " read by " + parserName, "MDX", mdx,
                    type.getSimpleName(), describe(node), "Node: " + Util.unparse(node));
        }
        return this;
    }

    /** Argument {@code index} (from 0) of the node, which must be a call. */
    public MdxTree argument(int index) {
        FunctionCall call = call();
        if (index < 0 || index >= call.getArgCount()) {
            throw new AssertionError(path + " of " + mdx + " read by " + parserName + " has "
                    + call.getArgCount() + " arguments, none at " + index + ": " + Util.unparse(node));
        }
        return new MdxTree(mdx, parserName, "argument " + index + " of " + path, call.getArg(index));
    }

    /** The node written back as MDX. */
    public String unparsed() {
        return Util.unparse(node);
    }

    private FunctionCall call() {
        if (node instanceof FunctionCall call) {
            return call;
        }
        throw new AssertionError(path + " of " + mdx + " read by " + parserName + " is no call but "
                + describe(node));
    }

    private static String describe(Expression node) {
        if (node instanceof FunctionCall call) {
            OperationAtom atom = call.getOperationAtom();
            return atom.getClass().getSimpleName() + "[" + atom.name() + "] with " + call.getArgCount()
                    + " arguments";
        }
        return node.getClass().getSimpleName() + " " + Util.unparse(node);
    }
}
