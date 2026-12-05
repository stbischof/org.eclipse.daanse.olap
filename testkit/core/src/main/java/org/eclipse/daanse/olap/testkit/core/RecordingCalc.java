/*
 * Copyright (c) 2026 Contributors to the Eclipse Foundation.
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 */
package org.eclipse.daanse.olap.testkit.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

import org.eclipse.daanse.olap.api.calc.Calc;
import org.eclipse.daanse.olap.api.evaluator.Evaluator;

/**
 * Wraps a calc and counts its evaluations, to show that a child was evaluated n times or never, for
 * example {@code RecordingCalc<DoubleCalc> right = RecordingCalc.of(Calcs.of(3.0));}.
 *
 * @param <C> the calc interface of the wrapped calc
 */
public final class RecordingCalc<C extends Calc<?>> {

    private final String label;
    private final List<Evaluator> evaluators = Collections.synchronizedList(new ArrayList<>());
    private final C calc;

    private RecordingCalc(C delegate) {
        this.label = String.valueOf(delegate);
        this.calc = Calcs.delegating(delegate, label, (method, args) -> {
            if (method.getName().equals("evaluate")) {
                evaluators.add((Evaluator) args[0]);
            }
            return Optional.empty();
        });
    }

    /**
     * @return a recorder around the calc
     */
    public static <C extends Calc<?>> RecordingCalc<C> of(C delegate) {
        return new RecordingCalc<>(delegate);
    }

    /**
     * @return the recording calc, to hand to the calc under test in place of the wrapped one
     */
    public C calc() {
        return calc;
    }

    /**
     * @return how often the calc was evaluated
     */
    public int evaluationCount() {
        return evaluators.size();
    }

    /**
     * @return the evaluator of every evaluation, oldest first
     */
    public List<Evaluator> evaluators() {
        synchronized (evaluators) {
            return Collections.unmodifiableList(new ArrayList<>(evaluators));
        }
    }

    @Override
    public String toString() {
        return label + " evaluated " + evaluationCount() + " times";
    }
}
