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
package org.eclipse.daanse.olap.function.navigation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.eclipse.daanse.olap.function.TestCatalogExpressions.compile;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

import org.eclipse.daanse.olap.api.calc.Calc;
import org.eclipse.daanse.olap.api.catalog.CatalogReader;
import org.eclipse.daanse.olap.api.evaluator.Evaluator;
import org.eclipse.daanse.olap.api.execution.ExecutionContext;
import org.eclipse.daanse.olap.api.execution.ExecutionMetadata;
import org.eclipse.daanse.olap.calc.base.AbstractNestedCalc;
import org.eclipse.daanse.olap.testkit.assertions.CompiledExpression;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * Each written form of a navigation function compiles into the one step that belongs to it, and that step
 * asks the catalog reader with the evaluator only where the query wants non-empty rows.
 *
 * <pre>
 * Geo            Amount      Measures (no All member)
 * All Geo         150        ├─ Amount
 * ├─ North         30        └─ Gaps
 * │  ├─ A 10  └─ B 20
 * └─ South        120
 *    ├─ C 30  ├─ D 40  └─ E 50
 * </pre>
 */
class NavigationAsksTheCatalogReaderTest {

    private static final String CHILDREN_OF_NORTH = "[Geo].[All Geo].[North].Children";
    private static final String WITH_EVALUATOR = "getMemberChildren(Member, Evaluator)";
    private static final String WITHOUT_EVALUATOR = "getMemberChildren(Member)";

    @Nested
    class WhenTheEvaluatorWantsNonEmptyRows {

        @Test
        void childrenCarryTheEvaluatorToTheCatalogReader() {
            assertThat(callsOf(CHILDREN_OF_NORTH, true)).contains(WITH_EVALUATOR)
                    .doesNotContain(WITHOUT_EVALUATOR);
        }

        @Test
        void theMembersOfALevelCarryItAsWell() {
            assertThat(callsOf("[Geo].[Geo].[City].Members", true))
                    .contains("getLevelMembers(Level, Evaluator)");
        }
    }

    @Nested
    class WhenTheEvaluatorTakesEveryRow {

        @Test
        void childrenLeaveTheEvaluatorOut() {
            assertThat(callsOf(CHILDREN_OF_NORTH, false)).contains(WITHOUT_EVALUATOR)
                    .doesNotContain(WITH_EVALUATOR);
        }

        @Test
        void theMembersOfALevelLeaveItOutToo() {
            assertThat(callsOf("[Geo].[Geo].[City].Members", false))
                    .contains("getLevelMembers(Level, boolean)");
        }
    }

    @Nested
    class WhenSiblingsAreWorkedOut {

        @Test
        void aMemberWithAParentAsksForTheChildrenOfThatParent() {
            assertThat(callsOf("[Geo].[All Geo].[North].[A].Siblings", false)).contains(WITHOUT_EVALUATOR);
        }

        @Test
        void aMemberWithoutAParentAsksForTheRootsOfItsHierarchy() {
            assertThat(callsOf("[Measures].[Amount].Siblings", false))
                    .contains("getHierarchyRootMembers(Hierarchy)").doesNotContain(WITHOUT_EVALUATOR);
        }
    }

    @Nested
    class WhenTheFormOfDescendantsDecidesTheStep {

        @Test
        void aLevelCompilesIntoTheStepThatCutsAtALevel() {
            assertThat(stepOf("Descendants([Geo].[All Geo], [Geo].[Geo].[City])")).isEqualTo("DescendantsCalc");
        }

        @Test
        void aDistanceCompilesIntoTheStepThatCountsLevels() {
            assertThat(stepOf("Descendants([Geo].[All Geo], 2)")).isEqualTo("DescendantsByDepthCalc");
        }

        @Test
        void leavesWithADistanceCompilesIntoTheStepOfItsOwn() {
            assertThat(stepOf("Descendants([Geo].[All Geo], 2, LEAVES)"))
                    .isEqualTo("DescendantsLeavesByDepthCalc");
        }
    }

    @Nested
    class WhenTheFormOfTheOtherFunctionsDecidesTheStep {

        @Test
        void childrenCompileIntoTheirOwnStep() {
            assertThat(stepOf(CHILDREN_OF_NORTH)).isEqualTo("ChildrenCalc");
        }

        @Test
        void aHierarchyWhereAMemberIsExpectedCompilesIntoTheSameStep() {
            assertThat(stepOf("[Geo].[Geo].Children")).isEqualTo("ChildrenCalc");
        }

        @Test
        void theMembersOfAHierarchyAndOfALevelCompileIntoTwoDifferentSteps() {
            assertThat(stepOf("[Geo].[Geo].Members")).isEqualTo("MembersCalc");
            assertThat(stepOf("[Geo].[Geo].[City].Members")).isEqualTo("LevelMembersCalc");
        }

        @Test
        void siblingsCompileIntoTheirOwnStep() {
            assertThat(stepOf("[Geo].[All Geo].[North].Siblings")).isEqualTo("SiblingsCalc");
        }
    }

    @Nested
    class WhenAStepIsAskedForTheParent {

        @Test
        void itIsTheStepThatCarriesThatWork() {
            assertThat(stepsOf("[Geo].[All Geo].[North].Parent")).contains("ParentCalc");
        }
    }

    private static String stepOf(String expression) {
        Class<?> step = compile(expression).calc().getClass();
        return step.isAnonymousClass() ? step.getSuperclass().getSimpleName() : step.getSimpleName();
    }

    /** Every step of the compiled expression, the value wrapper of a scalar context included. */
    private static List<String> stepsOf(String expression) {
        List<String> steps = new ArrayList<>();
        collectSteps(compile(expression).calc(), steps);
        return steps;
    }

    private static void collectSteps(Calc<?> calc, List<String> steps) {
        Class<?> step = calc.getClass();
        steps.add(step.isAnonymousClass() ? step.getSuperclass().getSimpleName() + " (unnamed)"
                : step.getSimpleName());
        if (calc instanceof AbstractNestedCalc<?> nested) {
            for (Calc<?> child : nested.getChildCalcs()) {
                if (child != null) {
                    collectSteps(child, steps);
                }
            }
        }
    }

    private static List<String> callsOf(String expression, boolean nonEmpty) {
        CompiledExpression compiled = compile(expression);
        Watcher watcher = new Watcher(compiled.evaluator(), nonEmpty);
        Calc<?> calc = compiled.calc();
        inExecutionScope(() -> {
            Object value = calc.evaluate(watcher.evaluator);
            if (value instanceof Iterable<?> rows) {
                rows.forEach(row -> {
                });
            }
        });
        return watcher.calls;
    }

    private static void inExecutionScope(Runnable body) {
        if (ExecutionContext.currentOrNull() != null) {
            body.run();
            return;
        }
        ExecutionContext.where(ExecutionContext.root(Optional.empty(), ExecutionMetadata.empty()), body);
    }

    /** Writes down every call a compiled step makes to the catalog reader, the evaluator left as it is. */
    private static final class Watcher {

        private final List<String> calls = new ArrayList<>();
        private final Evaluator evaluator;

        private Watcher(Evaluator real, boolean nonEmpty) {
            CatalogReader reader = (CatalogReader) Proxy.newProxyInstance(
                    CatalogReader.class.getClassLoader(), new Class<?>[] { CatalogReader.class },
                    (proxy, method, args) -> {
                        calls.add(signatureOf(method));
                        return call(real.getCatalogReader(), method, args);
                    });
            evaluator = (Evaluator) Proxy.newProxyInstance(Evaluator.class.getClassLoader(),
                    new Class<?>[] { Evaluator.class }, (proxy, method, args) -> switch (method.getName()) {
                        case "getCatalogReader" -> reader;
                        case "isNonEmpty" -> nonEmpty;
                        default -> call(real, method, args);
                    });
        }

        private static String signatureOf(Method method) {
            return method.getName() + Arrays.stream(method.getParameterTypes()).map(Class::getSimpleName)
                    .collect(Collectors.joining(", ", "(", ")"));
        }

        private static Object call(Object target, Method method, Object[] args) throws Throwable {
            try {
                return method.invoke(target, args);
            } catch (InvocationTargetException failed) {
                throw failed.getCause();
            }
        }
    }
}
