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

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;

import org.eclipse.daanse.olap.api.evaluator.Evaluator;
import org.eclipse.daanse.olap.api.evaluator.NativeEvaluator;
import org.eclipse.daanse.olap.api.function.FunctionDefinition;
import org.eclipse.daanse.olap.api.query.component.Expression;
import org.eclipse.daanse.olap.evaluator.NativeEvaluatorFactory;

/**
 * The native answers a context is given: the factory the set functions of the engine reach through the
 * reader of the running query, as in
 * {@code World.of(...).nativeEvaluator(NativeAnswers.inTheWay().answering("Crossjoin", fake))}.
 *
 * <p>It answers the functions a test named and writes down every ask, so a case can say both things: that
 * the engine asked, and that what came back is the same set the engine would have computed. A function
 * that is not named is answered with nothing, which is what a provider without a native path answers.
 */
public final class NativeAnswers extends NativeEvaluatorFactory implements NativeAsks {

    private final Map<String, NativeEvaluator> answers = new LinkedHashMap<>();
    private final List<NativeSeam.Ask> asks = new CopyOnWriteArrayList<>();

    private NativeAnswers() {
        setEnabled(true);
    }

    /** Answers nothing until a function is named, and is switched on. */
    public static NativeAnswers inTheWay() {
        return new NativeAnswers();
    }

    /** The function of this name is answered with that evaluator; the case of the name does not matter. */
    public NativeAnswers answering(String function, NativeEvaluator evaluator) {
        answers.put(function.toLowerCase(Locale.ROOT), Objects.requireNonNull(evaluator, "evaluator"));
        return this;
    }

    @Override
    public NativeEvaluator createEvaluator(Evaluator evaluator, FunctionDefinition fun, Expression[] args,
            boolean enableNativeFilter) {
        String name = fun == null ? "" : fun.getFunctionMetaData().operationAtom().name();
        NativeEvaluator answer = answers.get(name.toLowerCase(Locale.ROOT));
        asks.add(new NativeSeam.Ask(name,
                args == null ? List.of() : List.of(args).stream().map(String::valueOf).toList(), answer != null));
        return answer;
    }

    @Override
    public List<NativeSeam.Ask> asks() {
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
    public String toString() {
        return "native answers for " + answers.keySet() + ", " + asks.size() + " asks";
    }
}
