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
package org.eclipse.daanse.olap.function.def.correlation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Function;

import org.eclipse.daanse.mdx.model.api.expression.operation.FunctionOperationAtom;
import org.eclipse.daanse.olap.api.DataType;
import org.eclipse.daanse.olap.api.calc.Calc;
import org.eclipse.daanse.olap.api.calc.DoubleCalc;
import org.eclipse.daanse.olap.api.calc.compiler.ExpressionCompiler;
import org.eclipse.daanse.olap.api.calc.tuple.TupleList;
import org.eclipse.daanse.olap.api.calc.tuple.TupleListCalc;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.query.component.Expression;
import org.eclipse.daanse.olap.api.query.component.ResolvedFunCall;
import org.eclipse.daanse.olap.api.type.NumericType;
import org.eclipse.daanse.olap.calc.base.type.tuplebase.UnaryTupleList;
import org.eclipse.daanse.olap.exceptions.ResourceLimitExceededException;
import org.eclipse.daanse.olap.function.core.FunctionMetaDataR;
import org.eclipse.daanse.olap.function.core.FunctionParameterR;
import org.eclipse.daanse.olap.function.def.linreg.LinRegCalc;
import org.eclipse.daanse.olap.function.def.linreg.LinRegFunDef;
import org.eclipse.daanse.olap.function.def.percentile.PercentileCalc;
import org.eclipse.daanse.olap.testkit.core.Calcs;
import org.eclipse.daanse.olap.testkit.core.Fake;
import org.eclipse.daanse.olap.testkit.core.FakeCube;
import org.eclipse.daanse.olap.testkit.core.FakeEvaluator;
import org.eclipse.daanse.olap.testkit.core.FakeHierarchy;
import org.junit.jupiter.api.Test;

/**
 * What Correlation, a LinReg function and Percentile do while they evaluate: NON EMPTY is off while the
 * pairs are built and as before afterwards, also after an exception; every element is set as the context
 * and the context is put back; the iteration limit and a cancelled statement speak up; and the result
 * depends on every hierarchy X, Y or the percentage use, not on the hierarchy of the set.
 */
class WhatAStatisticDoesWhileEvaluatingTest {

    private static final FakeCube CUBE = Fake.cube("Sales").measures("X")
            .hierarchy(Fake.hierarchy("Geo").level("City").members("A", "B", "C"))
            .hierarchy(Fake.hierarchy("Other").level("Kind").members("K")).build();
    private static final FakeHierarchy GEO = CUBE.hierarchy("Geo");
    private static final FakeHierarchy OTHER = CUBE.hierarchy("Other");

    private static TupleList three() {
        TupleList list = new UnaryTupleList(new ArrayList<>());
        for (String name : List.of("A", "B", "C")) {
            list.add(List.of(GEO.member(name)));
        }
        return list;
    }

    private static FakeEvaluator evaluator() {
        return Fake.evaluator().config("checkCancelOrTimeoutInterval", 1000).config("iterationLimit", 0).cube(CUBE)
                .context(GEO.member("A")).build();
    }

    private static DoubleCalc reading(Function<Member, Object> cells) {
        return Calcs.answering(DoubleCalc.class, evaluator -> cells.apply(evaluator.getContext(GEO)));
    }

    private static final DoubleCalc X = reading(member -> (double) member.getName().charAt(0));

    /** Correlation's calc, compiled over fakes: the set, Y and X. */
    private static Calc<?> correlation(TupleListCalc set, Calc<?> y, Calc<?> x) {
        var metaData = FunctionMetaDataR.of(new FunctionOperationAtom("Correlation"), "",
                DataType.NUMERIC, FunctionParameterR.param(DataType.SET), FunctionParameterR.param(DataType.NUMERIC), FunctionParameterR.param(DataType.NUMERIC));
        ResolvedFunCall call = mock(ResolvedFunCall.class);
        Expression setExp = mock(Expression.class);
        Expression yExp = mock(Expression.class);
        Expression xExp = mock(Expression.class);
        lenient().when(call.getArgCount()).thenReturn(3);
        lenient().when(call.getArg(0)).thenReturn(setExp);
        lenient().when(call.getArg(1)).thenReturn(yExp);
        lenient().when(call.getArg(2)).thenReturn(xExp);
        lenient().when(call.getType()).thenReturn(NumericType.INSTANCE);
        ExpressionCompiler compiler = mock(ExpressionCompiler.class);
        lenient().when(compiler.compileList(setExp)).thenReturn(set);
        lenient().when(compiler.compileExactScalar(yExp)).thenReturn((Calc) y);
        lenient().when(compiler.compileExactScalar(xExp)).thenReturn((Calc) x);
        return new CorrelationFunDef(metaData).compileCall(call, compiler);
    }

    private static TupleListCalc set() {
        return Calcs.answering(TupleListCalc.class, e -> three());
    }

    /** NON EMPTY is off while the set is read and the pairs are built, and as before afterwards. */
    @Test
    void nonEmptyIsOffWhileThePairsAreBuilt() {
        FakeEvaluator evaluator = evaluator();
        evaluator.setNonEmpty(true);
        AtomicBoolean duringSet = new AtomicBoolean(true);
        AtomicBoolean duringPairs = new AtomicBoolean(true);
        TupleListCalc set = Calcs.answering(TupleListCalc.class, e -> {
            duringSet.set(e.isNonEmpty());
            return three();
        });
        DoubleCalc y = reading(member -> {
            duringPairs.set(evaluator.isNonEmpty());
            return 2.0 * member.getName().charAt(0);
        });

        assertThat(correlation(set, y, X).evaluate(evaluator)).isEqualTo(1.0);
        assertThat(duringSet).isFalse();
        assertThat(duringPairs).isFalse();
        assertThat(evaluator.isNonEmpty()).isTrue();
    }

    /** Every element is set as the context, and the context is put back, also after an exception. */
    @Test
    void theContextIsSetPerElementAndPutBackAlsoAfterAnException() {
        FakeEvaluator evaluator = evaluator();
        List<Member> seen = new ArrayList<>();
        DoubleCalc y = reading(member -> {
            seen.add(member);
            if (seen.size() == 2) {
                throw new IllegalStateException("boom");
            }
            return 1.0;
        });

        assertThatThrownBy(() -> correlation(set(), y, X).evaluate(evaluator)).hasMessage("boom");
        assertThat(seen).containsExactly(GEO.member("A"), GEO.member("B"));
        assertThat(evaluator.getContext(GEO)).isSameAs(GEO.member("A"));
        assertThat(evaluator.calls()).anyMatch(call -> call.startsWith("restore"));
    }

    /** The iteration limit speaks up when the set is too long for it. */
    @Test
    void theIterationLimitSpeaksUp() {
        FakeEvaluator evaluator = Fake.evaluator().config("checkCancelOrTimeoutInterval", 1000).config("iterationLimit", 2).cube(CUBE)
                .context(GEO.member("A")).build();
        evaluator.setIterationLength(2);

        assertThatThrownBy(() -> correlation(set(), X, X).evaluate(evaluator)).isInstanceOf(ResourceLimitExceededException.class);
    }

    /** A cancelled statement stops the walk over the pairs. */
    @Test
    void aCancelledStatementStopsTheWalk() {
        FakeEvaluator evaluator = Fake.evaluator().config("checkCancelOrTimeoutInterval", 1).config("iterationLimit", 0).cube(CUBE)
                .context(GEO.member("A")).cancelled().build();
        List<Member> seen = new ArrayList<>();
        DoubleCalc y = reading(member -> {
            seen.add(member);
            return 1.0;
        });

        assertThatThrownBy(() -> correlation(set(), y, X).evaluate(evaluator)).isInstanceOf(RuntimeException.class);
        assertThat(seen).hasSizeLessThan(3);
    }

    /** The result depends on the hierarchies X and Y use, not on the hierarchy of the set. */
    @Test
    void theResultDependsOnWhatXAndYUseNotOnTheSetsHierarchy() {
        // constants, so that each side depends on exactly what it is told to depend on; the set itself
        // depends on nothing -- its hierarchy is in its type, which is what takes it out of the result
        TupleListCalc set = Calcs.dependingOn(set());
        DoubleCalc y = Calcs.dependingOn(Calcs.of(1.0), OTHER);
        Calc<?> calc = correlation(set, y, Calcs.dependingOn(Calcs.of(2.0), CUBE.measure("X").getHierarchy()));

        assertThat(calc.dependsOn(OTHER)).isTrue();
        assertThat(calc.dependsOn(CUBE.measure("X").getHierarchy())).isTrue();
        assertThat(calc.dependsOn(GEO)).isFalse();
    }

    /** Percentile over its own calc, and a LinReg function, keep the same discipline: the context is put back. */
    @Test
    void percentileAndLinRegPutTheContextBack() {
        FakeEvaluator evaluator = evaluator();
        PercentileCalc percentile = new PercentileCalc(NumericType.INSTANCE, set(), X, Calcs.of(50.0));
        assertThat(percentile.evaluate(evaluator)).isEqualTo((double) 'B');
        assertThat(evaluator.getContext(GEO)).isSameAs(GEO.member("A"));

        ResolvedFunCall call = mock(ResolvedFunCall.class);
        lenient().when(call.getType()).thenReturn(NumericType.INSTANCE);
        LinRegCalc slope = new LinRegCalc(call, set(), reading(m -> 2.0 * m.getName().charAt(0)), X, LinRegFunDef.SLOPE);
        assertThat(slope.evaluate(evaluator)).isEqualTo(2.0);
        assertThat(evaluator.getContext(GEO)).isSameAs(GEO.member("A"));
    }
}
