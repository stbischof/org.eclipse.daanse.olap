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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.eclipse.daanse.olap.testkit.world.NativeAssert.assertThatNative;

import java.io.PrintWriter;

import org.eclipse.daanse.mdx.model.api.expression.operation.FunctionOperationAtom;
import org.eclipse.daanse.olap.api.DataType;
import org.eclipse.daanse.olap.api.calc.Calc;
import org.eclipse.daanse.olap.api.calc.ResultStyle;
import org.eclipse.daanse.olap.api.calc.compiler.ExpressionCompiler;
import org.eclipse.daanse.olap.api.calc.tuple.TupleIterable;
import org.eclipse.daanse.olap.api.calc.tuple.TupleList;
import org.eclipse.daanse.olap.api.evaluator.NativeEvaluator;
import org.eclipse.daanse.olap.api.function.FunctionDefinition;
import org.eclipse.daanse.olap.api.function.FunctionMetaData;
import org.eclipse.daanse.olap.api.query.Validator;
import org.eclipse.daanse.olap.api.query.component.Expression;
import org.eclipse.daanse.olap.api.query.component.ResolvedFunCall;
import org.eclipse.daanse.olap.function.core.FunctionMetaDataR;
import org.eclipse.daanse.olap.function.core.FunctionParameterR;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.opentest4j.AssertionFailedError;

class NativeSeamTest {

    private static final String CITIES =
            "SELECT {[Measures].[Amount]} ON 0, [Store].[Store].[City].Members ON 1 FROM [Sales]";

    private final World world = Shop.world();

    @AfterEach
    void close() {
        world.close();
    }

    @Test
    void aFunctionThatWasNamedGetsTheAnswerOfTheSeam() {
        FakeNativeEvaluator answer = FakeNativeEvaluator.returning(world, "[Store].[Store].[DE].[Berlin]");
        NativeSeam seam = NativeSeam.around(world.reader()).answering("Crossjoin", answer);

        NativeEvaluator found = seam.getNativeSetEvaluator(named("Crossjoin"), new Expression[0], null, null);

        assertThat(found).isSameAs(answer);
        assertThat(((TupleList) found.execute(ResultStyle.LIST)).size()).isEqualTo(1);
        assertThat(answer.askedFor()).containsExactly(ResultStyle.LIST);
        assertThat(seam.asks()).singleElement()
                .satisfies(ask -> assertThat(ask.describe()).isEqualTo("Crossjoin() -> answered"));
    }

    @Test
    void aFunctionThatWasNotNamedIsAnsweredWithNothingAndStillWrittenDown() {
        NativeSeam seam = NativeSeam.around(world.reader());

        assertThat(seam.getNativeSetEvaluator(named("Filter"), new Expression[0], null, null)).isNull();
        assertThat(seam.describe()).contains("Filter() -> nothing");
    }

    @Test
    void aSeamThatAnswersIterablesOnlyHandsBackSomethingThatIsNoList() {
        FakeNativeEvaluator answer = FakeNativeEvaluator
                .returning(world, "[Store].[Store].[DE].[Berlin]", "[Store].[Store].[DE].[Jena]")
                .asAnIterableOnly();

        Object set = answer.execute(ResultStyle.ITERABLE);

        assertThat(set).isInstanceOf(TupleIterable.class).isNotInstanceOf(TupleList.class);
        assertThat(answer.tupleNames()).containsExactly("[[Store].[Store].[DE].[Berlin]]",
                "[[Store].[Store].[DE].[Jena]]");
        assertThat(answer.executions()).isEqualTo(1);
    }

    @Test
    void theSetOfTheSeamAndTheSetTheEngineComputesAreTheSameTuples() {
        FakeNativeEvaluator answer = FakeNativeEvaluator.returning(world, "[Store].[Store].[DE].[Berlin]",
                "[Store].[Store].[DE].[Jena]", "[Store].[Store].[FR].[Paris]");

        assertThatNative(world.run(CITIES)).deliversTheTuplesOf(answer, 1).agreesWith(world.run(CITIES));
    }

    @Test
    void aSetThatDiffersFromTheEngineIsReportedWithBothSides() {
        FakeNativeEvaluator tooShort = FakeNativeEvaluator.returning(world, "[Store].[Store].[DE].[Berlin]");

        assertThatThrownBy(() -> assertThatNative(world.run(CITIES)).deliversTheTuplesOf(tooShort, 1))
                .isInstanceOf(AssertionFailedError.class)
                .hasMessageContainingAll("native answer:", "on the axis:", "[Store].[Store].[FR].[Paris]");
    }

    @Test
    void twoRunsThatDoNotAgreeAreReportedWithTheAxisThatDiffers() {
        assertThatThrownBy(() -> assertThatNative(world.run(CITIES)).agreesWith(world.run(
                "SELECT {[Measures].[Amount]} ON 0, [Store].[Store].[Country].Members ON 1 FROM [Sales]")))
                .hasMessageContainingAll("is not the set the engine computes", "ROWS", "[Store].[Store].[DE]");
    }

    @Test
    void aSeamThatWasNeverAskedIsReportedAsSuch() {
        NativeSeam seam = NativeSeam.around(world.reader());

        assertThatNative(world.run(CITIES)).neverAsked(seam);
        assertThatThrownBy(() -> assertThatNative(world.run(CITIES)).wentThrough(seam, "Crossjoin"))
                .hasMessageContainingAll("expected the seam to answer Crossjoin", "the seam was never asked");
    }

    @Test
    void aSeamPassesOnEverythingButTheNativeQuestion() {
        NativeSeam seam = NativeSeam.around(world.reader());

        assertThat(seam.getCubes()).hasSameSizeAs(world.reader().getCubes());
        assertThat(seam.toString()).contains("0 asks");
    }

    private static FunctionDefinition named(String name) {
        return new FunctionDefinition() {

            @Override
            public FunctionMetaData getFunctionMetaData() {
                return FunctionMetaDataR.of(new FunctionOperationAtom(name), name, DataType.SET,
                        new FunctionParameterR[0]);
            }

            @Override
            public Expression createCall(Validator validator, Expression[] args) {
                return null;
            }

            @Override
            public String getSignature() {
                return name;
            }

            @Override
            public void unparse(Expression[] args, PrintWriter pw) {
                pw.print(name);
            }

            @Override
            public Calc<?> compileCall(ResolvedFunCall call, ExpressionCompiler compiler) {
                return null;
            }
        };
    }
}
