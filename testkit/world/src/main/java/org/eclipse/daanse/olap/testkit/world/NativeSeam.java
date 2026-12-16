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
package org.eclipse.daanse.olap.testkit.world;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;

import org.eclipse.daanse.olap.api.calc.Calc;
import org.eclipse.daanse.olap.api.catalog.CatalogReader;
import org.eclipse.daanse.olap.api.evaluator.Evaluator;
import org.eclipse.daanse.olap.api.evaluator.NativeEvaluator;
import org.eclipse.daanse.olap.api.function.FunctionDefinition;
import org.eclipse.daanse.olap.api.query.component.Expression;
import org.eclipse.daanse.olap.common.DelegatingCatalogReader;

/**
 * The seam a set function asks before it computes a set itself: a reader around another that answers
 * {@code getNativeSetEvaluator} for the functions a test named and writes down every ask, as in
 * {@code NativeSeam.around(world.reader()).answering("Crossjoin", FakeNativeEvaluator.returning(list))}.
 *
 * <p>A function that is not named is answered with nothing, which is what a provider without a native path
 * answers; the engine then computes the set itself.
 */
public final class NativeSeam extends DelegatingCatalogReader implements NativeAsks {

    /**
     * One ask of the seam.
     *
     * @param function the name of the function that asked, such as {@code "Crossjoin"}
     * @param args     its arguments as MDX
     * @param answered whether the seam handed back an evaluator
     */
    public record Ask(String function, List<String> args, boolean answered) {

        public Ask {
            args = List.copyOf(args);
        }

        /** The ask in one line, as {@code "Crossjoin([a], [b]) -> answered"}. */
        public String describe() {
            return function + "(" + String.join(", ", args) + ") -> " + (answered ? "answered" : "nothing");
        }
    }

    private final Map<String, NativeEvaluator> answers = new LinkedHashMap<>();
    private final List<Ask> asks = new CopyOnWriteArrayList<>();

    private NativeSeam(CatalogReader reader) {
        super(Objects.requireNonNull(reader, "reader"));
    }

    /** A seam in front of this reader that answers nothing until a function is named. */
    public static NativeSeam around(CatalogReader reader) {
        return new NativeSeam(reader);
    }

    /** As {@link NativeAnswers#answering}. */
    public NativeSeam answering(String function, NativeEvaluator evaluator) {
        answers.put(function.toLowerCase(Locale.ROOT), Objects.requireNonNull(evaluator, "evaluator"));
        return this;
    }

    @Override
    public List<Ask> asks() {
        return List.copyOf(asks);
    }

    @Override
    public String describe() {
        if (asks.isEmpty()) {
            return "the seam was never asked";
        }
        StringBuilder out = new StringBuilder();
        asks.forEach(ask -> out.append("  ").append(ask.describe()).append('\n'));
        return out.toString();
    }

    @Override
    public NativeEvaluator getNativeSetEvaluator(FunctionDefinition fun, Expression[] args, Evaluator evaluator,
            Calc calc) {
        String name = fun == null ? "" : fun.getFunctionMetaData().operationAtom().name();
        NativeEvaluator answer = answers.get(name.toLowerCase(Locale.ROOT));
        asks.add(new Ask(name, args == null ? List.of() : List.of(args).stream().map(String::valueOf).toList(),
                answer != null));
        return answer;
    }

    @Override
    public String toString() {
        return "native seam answering " + answers.keySet() + ", " + asks.size() + " asks";
    }
}
