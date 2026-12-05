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

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import org.eclipse.daanse.olap.api.calc.Calc;
import org.eclipse.daanse.olap.api.calc.ResultStyle;
import org.eclipse.daanse.olap.api.calc.compiler.ExpressionCompiler;
import org.eclipse.daanse.olap.api.connection.Connection;
import org.eclipse.daanse.olap.api.element.Hierarchy;
import org.eclipse.daanse.olap.api.evaluator.Evaluator;
import org.eclipse.daanse.olap.api.execution.ExecutionContext;
import org.eclipse.daanse.olap.api.execution.ExecutionMetadata;
import org.eclipse.daanse.olap.api.function.FunctionDefinition;
import org.eclipse.daanse.olap.api.query.component.Expression;
import org.eclipse.daanse.olap.api.query.component.Query;
import org.eclipse.daanse.olap.api.query.component.ResolvedFunCall;
import org.eclipse.daanse.olap.api.type.SetType;
import org.eclipse.daanse.olap.common.Util;
import org.eclipse.daanse.olap.testkit.core.RecordingCalc;

/**
 * An MDX expression resolved and compiled against a cube but not evaluated, with checks on the function it binds
 * to, on the calc it compiles to, on the hierarchies it depends on and on how often one evaluation evaluates an
 * argument, for example
 * {@code compile("Sum([Geo].[All Geo].[South].Children, [Measures].[Amount])").evaluatesArgument(1, 3)} or
 * {@code compile("[Measures].[Amount] IS EMPTY").resolvesTo(IsEmptyFunDef.class).isCalc(IsEmptyCalc.class)}.
 *
 * <p>The checks on the shape ({@link #resolvesTo}, {@link #isCalc}, {@link #argument}) tell which code the
 * engine chose for the text. A wrong choice that still yields a plausible value - a parser that reads
 * {@code IS EMPTY} as {@code IS NULL}, say - shows here and not in the value.
 */
public final class CompiledExpression {

    private static final String NL = System.lineSeparator();

    private final String expression;
    private final Connection connection;
    private final Query query;
    private final Expression resolved;
    private final Calc<?> calc;

    /** Resolves and compiles {@code expression} in the default context of the cube {@code cubeName}. */
    public static CompiledExpression of(Connection connection, String cubeName, String expression) {
        return new CompiledExpression(connection, cubeName, expression);
    }

    private CompiledExpression(Connection connection, String cubeName, String expression) {
        this.expression = expression;
        this.connection = connection;
        this.query = connection.parseQuery("SELECT FROM [" + cubeName + "]");
        query.resolve();
        this.resolved = query.createValidator().validate(connection.parseExpression(expression), false);
        this.calc = query.compileExpression(resolved, !isSet(), isSet() ? ResultStyle.ITERABLE : null);
    }

    /** The compiled expression. */
    public Calc<?> calc() {
        return calc;
    }

    /** The expression after resolution: a function call carries the definition it is bound to. */
    public Expression resolved() {
        return resolved;
    }

    /** Fails unless the outermost call is bound to a definition of this class (or a subclass). */
    public CompiledExpression resolvesTo(Class<? extends FunctionDefinition> type) {
        root().resolvesTo(type);
        return this;
    }

    /** Fails unless the compiled calc is of this class (or a subclass). */
    public CompiledExpression isCalc(Class<?> type) {
        root().isCalc(type);
        return this;
    }

    /** Argument {@code index} (from 0) of the outermost call, in the resolved tree and in the calc tree. */
    public Part argument(int index) {
        return root().argument(index);
    }

    private Part root() {
        return new Part(expression, "the expression", resolved, calc);
    }

    /**
     * One node of the expression: its resolved form and, as far as the calc tree follows the arguments, its calc.
     * The calc of argument {@code i} is child calc {@code i} of the calc above it, and only when that calc gives
     * as many child calcs as the call has arguments - otherwise the calc of the argument is unknown and
     * {@link #isCalc} says so instead of guessing.
     */
    public static final class Part {

        private final String expression;
        private final String path;
        private final Expression resolved;
        private final Calc<?> calc;

        private Part(String expression, String path, Expression resolved, Calc<?> calc) {
            this.expression = expression;
            this.path = path;
            this.resolved = resolved;
            this.calc = calc;
        }

        /** The resolved node. */
        public Expression resolved() {
            return resolved;
        }

        /** The calc of the node, or null when the calc tree does not follow the arguments down to it. */
        public Calc<?> calc() {
            return calc;
        }

        /** Fails unless the node is a call bound to a definition of this class (or a subclass). */
        public Part resolvesTo(Class<? extends FunctionDefinition> type) {
            if (!(resolved instanceof ResolvedFunCall call) || !type.isInstance(call.getFunDef())) {
                String actual = resolved instanceof ResolvedFunCall bound
                        ? bound.getFunDef().getClass().getSimpleName()
                        : "no function call but " + resolved.getClass().getSimpleName();
                String bound = resolved instanceof ResolvedFunCall c
                        ? NL + "Bound: " + c.getFunDef().getClass().getName() + " for "
                                + c.getFunDef().getFunctionMetaData().operationAtom()
                        : "";
                throw AssertionMessages.mismatch("bound function of " + path, "MDX", expression,
                        type.getSimpleName(), actual, "Node: " + Util.unparse(resolved) + bound);
            }
            return this;
        }

        /** Fails unless the calc of the node is of this class (or a subclass). */
        public Part isCalc(Class<?> type) {
            if (calc == null) {
                throw AssertionMessages.mismatch("calc of " + path, "MDX", expression, type.getName(),
                        "unknown: the calc above does not give one child calc per argument",
                        "Node: " + Util.unparse(resolved));
            }
            if (!type.isInstance(calc)) {
                throw AssertionMessages.mismatch("calc of " + path, "MDX", expression, type.getSimpleName(),
                        calc.getClass().getSimpleName(), "Node: " + Util.unparse(resolved) + NL + "Calc: "
                                + lineage(calc.getClass()));
            }
            return this;
        }

        /** Argument {@code index} (from 0) of this node, which must be a function call. */
        public Part argument(int index) {
            if (!(resolved instanceof ResolvedFunCall call)) {
                throw new IllegalStateException(path + " of " + expression + " is no function call, it has no"
                        + " argument " + index + ": " + Util.unparse(resolved));
            }
            if (index < 0 || index >= call.getArgCount()) {
                throw new IllegalStateException(path + " of " + expression + " has " + call.getArgCount()
                        + " arguments, none at " + index + ": " + Util.unparse(resolved));
            }
            Calc<?>[] children = childCalcs(calc);
            Calc<?> child = children != null && children.length == call.getArgCount() ? children[index] : null;
            return new Part(expression, "argument " + index + " of " + path, call.getArg(index), child);
        }

        /**
         * The class and its superclasses below Object: a definition often compiles to an anonymous subclass
         * ({@code IsEmptyFunDef$1}), whose own name hides the calc it is.
         */
        private static String lineage(Class<?> type) {
            StringBuilder text = new StringBuilder(type.getName());
            for (Class<?> up = type.getSuperclass(); up != null && up != Object.class; up = up.getSuperclass()) {
                text.append(" extends ").append(up.getName());
            }
            return text.toString();
        }

        /**
         * The child calcs, read through a public {@code getChildCalcs()} where the calc has one; the api's Calc
         * does not declare it, the nested calcs of common do.
         */
        private static Calc<?>[] childCalcs(Calc<?> calc) {
            if (calc == null) {
                return null;
            }
            try {
                Object children = calc.getClass().getMethod("getChildCalcs").invoke(calc);
                return children instanceof Calc<?>[] array ? array : null;
            } catch (ReflectiveOperationException | RuntimeException e) {
                return null;
            }
        }
    }

    /** A new evaluator in the default context of the cube. */
    public Evaluator evaluator() {
        return connection.getContext().createEvaluator(query.getStatement());
    }

    /** The value in the default context of the cube; a set gives its tuples. */
    public Object evaluate() {
        Evaluator evaluator = evaluator();
        return inExecutionScope(() -> calc.evaluate(evaluator));
    }

    /** Fails unless the expression depends on each of these hierarchies, given by unique name; others may follow. */
    public CompiledExpression dependsOn(String... hierarchyUniqueNames) {
        Set<String> actual = actualDependencies();
        Set<String> missing = hierarchiesOfTheCube(hierarchyUniqueNames);
        missing.removeAll(actual);
        if (!missing.isEmpty()) {
            throw AssertionMessages.mismatch("hierarchy dependencies", "MDX", expression,
                    lines(hierarchiesOfTheCube(hierarchyUniqueNames)) + NL + "(others allowed)", lines(actual),
                    "Missing: " + missing + NL + "Compiled: " + calc.getClass().getSimpleName());
        }
        return this;
    }

    /** Fails if the expression depends on any of these hierarchies, given by unique name. */
    public CompiledExpression doesNotDependOn(String... hierarchyUniqueNames) {
        Set<String> actual = actualDependencies();
        Set<String> unexpected = hierarchiesOfTheCube(hierarchyUniqueNames);
        unexpected.retainAll(actual);
        if (!unexpected.isEmpty()) {
            Set<String> allowed = new LinkedHashSet<>(actual);
            allowed.removeAll(unexpected);
            throw AssertionMessages.mismatch("hierarchy dependencies", "MDX", expression,
                    lines(allowed) + NL + "(without " + unexpected + ")", lines(actual),
                    "Unexpected: " + unexpected + NL + "Compiled: " + calc.getClass().getSimpleName());
        }
        return this;
    }

    /** Fails unless the expression depends on exactly these hierarchies, given by unique name. */
    public CompiledExpression dependsOnExactly(String... hierarchyUniqueNames) {
        Set<String> expected = hierarchiesOfTheCube(hierarchyUniqueNames);
        Set<String> actual = actualDependencies();
        if (!expected.equals(actual)) {
            throw AssertionMessages.mismatch("hierarchy dependencies", "MDX", expression, lines(expected),
                    lines(actual), "Compiled: " + calc.getClass().getSimpleName());
        }
        return this;
    }

    /**
     * Fails unless one evaluation in the default context evaluates argument {@code index} (from 0) of the outer
     * function exactly {@code times} times.
     */
    public CompiledExpression evaluatesArgument(int index, int times) {
        int actual = evaluationsOfArgument(index);
        if (actual != times) {
            throw AssertionMessages.mismatch("evaluations of argument " + index, "MDX", expression,
                    argumentText(index) + " evaluated " + times + " times",
                    argumentText(index) + " evaluated " + actual + " times");
        }
        return this;
    }

    /** Fails if one evaluation in the default context evaluates argument {@code index} (from 0) at all. */
    public CompiledExpression neverEvaluatesArgument(int index) {
        return evaluatesArgument(index, 0);
    }

    /**
     * The outermost call compiled once more, with argument {@code index} (from 0) counted: evaluate it in the
     * contexts the test sets up and read how often the argument ran, for example to see that a cached expression
     * computes its inner expression once per context.
     */
    public CountedArgument countingArgument(int index) {
        ResolvedFunCall call = outerCall();
        Expression argument = call.getArg(index);
        List<RecordingCalc<?>> recorders = new ArrayList<>();
        Calc<?> recording = call.getFunDef().compileCall(call, recordingCompiler(argument, recorders));
        if (recorders.isEmpty()) {
            throw new IllegalStateException("argument " + index + " of " + expression
                    + " is not compiled through the expression compiler, so its evaluations cannot be counted");
        }
        return new CountedArgument(recording, recorders);
    }

    /** An outer calc whose argument counts its evaluations. */
    public static final class CountedArgument {

        private final Calc<?> calc;
        private final List<RecordingCalc<?>> recorders;

        private CountedArgument(Calc<?> calc, List<RecordingCalc<?>> recorders) {
            this.calc = calc;
            this.recorders = recorders;
        }

        /** The outer calc. */
        public Calc<?> calc() {
            return calc;
        }

        /** Evaluates the outer calc with this evaluator, inside an execution. */
        public Object evaluate(Evaluator evaluator) {
            return inExecutionScope(() -> calc.evaluate(evaluator));
        }

        /** How often the argument ran so far, over every evaluation. */
        public int evaluations() {
            return recorders.stream().mapToInt(RecordingCalc::evaluationCount).sum();
        }
    }

    private int evaluationsOfArgument(int index) {
        CountedArgument counted = countingArgument(index);
        counted.evaluate(evaluator());
        return counted.evaluations();
    }

    private ExpressionCompiler recordingCompiler(Expression argument, List<RecordingCalc<?>> recorders) {
        ExpressionCompiler compiler = query.createCompiler();
        return (ExpressionCompiler) Proxy.newProxyInstance(ExpressionCompiler.class.getClassLoader(),
                new Class<?>[] { ExpressionCompiler.class }, (proxy, method, args) -> {
                    Object result;
                    try {
                        result = method.invoke(compiler, args);
                    } catch (InvocationTargetException e) {
                        throw e.getCause();
                    }
                    if (method.getName().startsWith("compile") && args != null && args.length > 0
                            && args[0] == argument && result instanceof Calc<?> compiled) {
                        RecordingCalc<Calc<?>> recorder = RecordingCalc.of(compiled);
                        recorders.add(recorder);
                        return recorder.calc();
                    }
                    return result;
                });
    }

    private ResolvedFunCall outerCall() {
        if (resolved instanceof ResolvedFunCall call) {
            return call;
        }
        throw new IllegalStateException(expression + " is not a function call, it has no arguments to count");
    }

    private String argumentText(int index) {
        return Util.unparse(outerCall().getArg(index));
    }

    private boolean isSet() {
        return resolved.getType() instanceof SetType;
    }

    private Set<String> actualDependencies() {
        Set<String> actual = new LinkedHashSet<>();
        for (Hierarchy hierarchy : query.getCube().getHierarchies()) {
            if (calc.dependsOn(hierarchy)) {
                actual.add(hierarchy.getUniqueName());
            }
        }
        return actual;
    }

    private Set<String> hierarchiesOfTheCube(String... hierarchyUniqueNames) {
        Set<String> all = new LinkedHashSet<>();
        for (Hierarchy hierarchy : query.getCube().getHierarchies()) {
            all.add(hierarchy.getUniqueName());
        }
        Set<String> given = new LinkedHashSet<>(List.of(hierarchyUniqueNames));
        for (String name : given) {
            if (!all.contains(name)) {
                throw new IllegalArgumentException("no hierarchy " + name + " in the cube; it has " + all);
            }
        }
        return given;
    }

    private static String lines(Set<String> names) {
        return names.isEmpty() ? "(none)" : names.stream().sorted().collect(Collectors.joining(NL));
    }

    private static <T> T inExecutionScope(Supplier<T> body) {
        if (ExecutionContext.currentOrNull() != null) {
            return body.get();
        }
        AtomicReference<T> result = new AtomicReference<>();
        ExecutionContext.where(ExecutionContext.root(Optional.empty(), ExecutionMetadata.empty()),
                () -> result.set(body.get()));
        return result.get();
    }
}
