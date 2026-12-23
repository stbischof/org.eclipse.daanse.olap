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

import static org.eclipse.daanse.olap.testkit.function.FunctionAssertions.assertThatFunction;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

import org.eclipse.daanse.olap.api.DataType;
import org.eclipse.daanse.olap.api.calc.ResultStyle;
import org.eclipse.daanse.olap.api.connection.Connection;
import org.eclipse.daanse.olap.api.function.FunctionService;
import org.eclipse.daanse.olap.testkit.assertions.AssertionMessages;
import org.eclipse.daanse.olap.testkit.function.FunctionContract.CallCase;
import org.eclipse.daanse.olap.testkit.function.FunctionContract.DependencyCase;
import org.eclipse.daanse.olap.testkit.function.FunctionContract.Promise;
import org.eclipse.daanse.olap.testkit.function.FunctionContract.ResultStyleCase;
import org.eclipse.daanse.olap.testkit.function.FunctionContract.ValueCase;
import org.eclipse.daanse.olap.testkit.function.eval.CalcAssertions;
import org.eclipse.daanse.olap.testkit.function.eval.MdxValues;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;
import org.opentest4j.AssertionFailedError;

/**
 * Runs one {@link FunctionContract}. Subclass it once per function and return the contract
 * from {@link #contract()}; every promise becomes a test, and a waived
 * promise is reported as aborted with its reason.
 *
 * <p>The subclass supplies {@link #functionService()} and {@link #connection()}, because
 * this kit does not depend on the function module. Stage B tests are aborted when no
 * connection is supplied.
 */
public abstract class AbstractFunctionContractTest {

    protected abstract FunctionContract contract();

    /** The registry stage A runs against. */
    protected abstract FunctionService functionService();

    /**
     * A second registry, for example the OSGi one, in which the function must be registered
     * too; empty skips that test.
     */
    protected Optional<FunctionService> osgiFunctionService() {
        return Optional.empty();
    }

    /** The connection stage B runs against; empty aborts the stage B tests. */
    protected abstract Optional<Connection> connection();

    /** The cube the stage B queries select from. */
    protected String cubeName() {
        return "Sales";
    }

    // ---- REGISTRATION ------------------------------------------------------

    @Test
    void isRegistered() {
        skipIfWaived(Promise.REGISTRATION);
        assertThatFunction(functionService(), contract().name(), contract().atomClass()).isRegistered();
    }

    @Test
    void isRegisteredInBothServices() {
        skipIfWaived(Promise.REGISTRATION);
        FunctionService osgi = osgiFunctionService().orElse(null);
        Assumptions.assumeTrue(osgi != null, "no OSGi FunctionService supplied");
        assertThatFunction(osgi, contract().name(), contract().atomClass())
                .isAlsoRegisteredIn(functionService());
    }

    // ---- SIGNATURE ---------------------------------------------------------

    @Test
    void hasDeclaredSignature() {
        skipIfWaived(Promise.SIGNATURE);
        FunctionAssert assertion = assertThatFunction(functionService(), contract().name(),
                contract().atomClass()).isRegistered();
        if (!contract().declaredSignatures().isEmpty()) {
            assertion.hasSignatures(contract().declaredSignatures().toArray(String[]::new));
        }
        contract().returnCategory().ifPresent(assertion::hasReturnCategory);
        if (contract().minArity().isPresent() && contract().maxArity().isPresent()) {
            assertion.hasArity(contract().minArity().getAsInt(), contract().maxArity().getAsInt());
        }
        if (!contract().reservedWords().isEmpty()) {
            assertion.declaresReservedWords(contract().reservedWords().toArray(String[]::new));
        }
        assertion.hasNonBlankDescription();
    }

    @Test
    void declaredSignatureMatchesAcceptedCalls() {
        skipIfWaived(Promise.SIGNATURE);
        assertThatFunction(functionService(), contract().name(), contract().atomClass())
                .probeSignature()
                .overArities(0, 2)
                .isConsistent();
    }

    // ---- RESOLUTION --------------------------------------------------------

    @TestFactory
    Stream<DynamicTest> resolvesDeclaredCalls() {
        if (contract().isWaived(Promise.RESOLUTION)) {
            return Stream.of(waivedTest(Promise.RESOLUTION));
        }
        return contract().calls().stream().map(callCase -> DynamicTest.dynamicTest(
                contract().name() + " » resolution » " + describe(callCase),
                () -> runCall(callCase)));
    }

    // ---- EDGE --------------------------------------------------------------

    @TestFactory
    Stream<DynamicTest> survivesEdgeCases() {
        if (contract().isWaived(Promise.EDGE)) {
            return Stream.of(waivedTest(Promise.EDGE));
        }
        List<DynamicTest> tests = new ArrayList<>();

        for (EdgeCaseBattery.Probe probe : EdgeCaseBattery.forFunction(
                functionService(), contract().atom())) {
            tests.add(DynamicTest.dynamicTest(
                    contract().name() + " » edge » " + probe.label(),
                    () -> assertThatFunction(functionService(), contract().name(), contract().atomClass())
                            .calledWith(probe.args())
                            .resolutionDoesNotThrow()));
        }

        Connection connection = connection().orElse(null);
        for (FunctionContract.EdgeCase edgeCase : contract().edgeCases()) {
            if (edgeCase.mdx().isEmpty() && !edgeCase.argumentCategories().isEmpty()) {
                tests.add(DynamicTest.dynamicTest(
                        contract().name() + " » edge » " + edgeCase.label(),
                        () -> assertThatFunction(functionService(), contract().name(), contract().atomClass())
                                .calledWith(edgeCase.argumentCategories().toArray(DataType[]::new))
                                .resolutionDoesNotThrow()));
            }
            edgeCase.mdx().ifPresent(mdx -> tests.add(DynamicTest.dynamicTest(
                    contract().name() + " » edge » " + edgeCase.label(),
                    () -> {
                        Assumptions.assumeTrue(connection != null, "stage B: no Connection supplied");
                        if (edgeCase.knownCrash().isPresent()) {
                            assertStillCrashes(connection, mdx, edgeCase.label(),
                                    edgeCase.knownCrash().get());
                        } else {
                            assertNoUndiagnosedCrash(connection, mdx, edgeCase.label());
                        }
                    })));
        }
        return tests.stream();
    }

    // ---- RESULT ------------------------------------------------------------

    @TestFactory
    Stream<DynamicTest> returnsExpectedValues() {
        if (contract().isWaived(Promise.RESULT)) {
            return Stream.of(waivedTest(Promise.RESULT));
        }
        Connection connection = connection().orElse(null);
        return contract().values().stream().map(valueCase -> DynamicTest.dynamicTest(
                contract().name() + " » Result » " + valueCase.mdx(),
                () -> {
                    Assumptions.assumeTrue(connection != null, "stage B: no Connection supplied");
                    if (valueCase.knownDefect().isPresent()) {
                        runKnownDefect(valueCase.mdx(), valueCase.knownDefect().get(),
                                () -> runValue(connection, valueCase));
                    } else {
                        runValue(connection, valueCase);
                    }
                }));
    }

    // ---- DEPENDENCIES ------------------------------------------------------

    @TestFactory
    Stream<DynamicTest> dependsOnExpectedHierarchies() {
        if (contract().isWaived(Promise.DEPENDENCIES)) {
            return Stream.of(waivedTest(Promise.DEPENDENCIES));
        }
        Connection connection = connection().orElse(null);
        return contract().dependencies().stream().map(dependencyCase -> DynamicTest.dynamicTest(
                contract().name() + " » Dependencies » " + dependencyCase.mdx(),
                () -> {
                    Assumptions.assumeTrue(connection != null, "stage B: no Connection supplied");
                    if (dependencyCase.knownDefect().isPresent()) {
                        runKnownDefect(dependencyCase.mdx(), dependencyCase.knownDefect().get(),
                                () -> runDependency(connection, dependencyCase));
                    } else {
                        runDependency(connection, dependencyCase);
                    }
                }));
    }

    // ---- RESULT_SHAPE ------------------------------------------------------

    @TestFactory
    Stream<DynamicTest> honoursResultStyle() {
        if (contract().isWaived(Promise.RESULT_SHAPE)) {
            return Stream.of(waivedTest(Promise.RESULT_SHAPE));
        }
        Connection connection = connection().orElse(null);
        return contract().resultStyles().stream().map(styleCase -> DynamicTest.dynamicTest(
                contract().name() + " » Result format » " + styleCase.mdx(),
                () -> {
                    Assumptions.assumeTrue(connection != null, "stage B: no Connection supplied");
                    if (styleCase.knownDefect().isPresent()) {
                        runKnownDefect(styleCase.mdx(), styleCase.knownDefect().get(),
                                () -> runResultStyle(connection, styleCase));
                    } else {
                        runResultStyle(connection, styleCase);
                    }
                }));
    }

    // ---- meta --------------------------------------------------------------

    @Test
    void waiversAreJustified() {
        contract().waivers().forEach((promise, reason) -> {
            if (reason == null || reason.isBlank()) {
                throw new AssertionFailedError("waiver for " + promise + " has no reason",
                        "a reason", String.valueOf(reason));
            }
        });
    }

    // ---- internals ---------------------------------------------------------

    private void runCall(CallCase callCase) {
        DataType[] args = callCase.argumentCategories().toArray(DataType[]::new);
        CallAssert call = assertThatFunction(functionService(), contract().name(), contract().atomClass())
                .calledWith(args);
        if (callCase.scalarContext()) {
            call = call.inScalarContext();
        }
        if (callCase.expectRejection()) {
            if (callCase.expectedRejectionMessage().isPresent()) {
                call.isRejectedBecause(callCase.expectedRejectionMessage().get());
            } else {
                call.isRejected();
            }
            return;
        }
        call.resolvesUniquely();
        callCase.expectedDefinition().ifPresent(call::resolvesTo);
        callCase.expectedOverload().ifPresent(call::resolvesToOverload);
        callCase.expectedReturnCategory().ifPresent(call::resolvesToReturnCategory);
        if (callCase.expectedConversionCost().isPresent()) {
            call.resolvesWithConversionCost(callCase.expectedConversionCost().getAsInt());
        }
    }

    private void runValue(Connection connection, ValueCase valueCase) {
        String actual = valueCase.formatString().isPresent()
                ? MdxValues.formattedValueOf(connection, cubeName(), valueCase.mdx(), valueCase.formatString().get())
                : MdxValues.formattedValueOf(connection, cubeName(), valueCase.mdx());
        // A formula the parser cannot read is taken as a string literal, and the cell holds
        // the expression text. Report that instead of a plain value mismatch.
        if (actual.equals(valueCase.mdx())
                && !valueCase.expectedFormattedValue().equals(actual)) {
            throw AssertionMessages.failed(
                    "the expression was never evaluated" + System.lineSeparator()
                            + "MDX:" + System.lineSeparator() + valueCase.mdx()
                            + System.lineSeparator() + System.lineSeparator()
                            + """
                            The cell holds the text of the expression, character for character.
                            A calculated member whose formula the parser cannot read is taken as a
                            string literal rather than refused, so the query returns data instead
                            of an error and the function under test is never called.
                            """,
                    valueCase.expectedFormattedValue(), "the expression text itself");
        }
        if (!valueCase.expectedFormattedValue().equals(actual)) {
            throw AssertionMessages.mismatch(
                    "formatted value", "MDX", valueCase.mdx(),
                    valueCase.expectedFormattedValue(), actual, null);
        }
    }

    /** Runs a case that is recorded as failing; fails when the case passes. */
    private void runKnownDefect(String mdx, String reason, Runnable body) {
        try {
            body.run();
        } catch (RuntimeException | AssertionError expected) {
            return;
        }
        throw AssertionMessages.failed(
                "a recorded defect is gone" + System.lineSeparator()
                        + "MDX:" + System.lineSeparator() + mdx
                        + System.lineSeparator() + System.lineSeparator()
                        + "This case is recorded as failing today:" + System.lineSeparator()
                        + "    " + reason + System.lineSeparator() + System.lineSeparator()
                        + """
                        It passes now. Remove the record so the behaviour is guarded from here on.
                        """,
                "the recorded failure", "a passing case");
    }

    private void runDependency(Connection connection, DependencyCase dependencyCase) {
        var assertion = dependencyCase.scalar()
                ? CalcAssertions.assertThatScalarExpr(connection, cubeName(), dependencyCase.mdx())
                : CalcAssertions.assertThatSetExpr(connection, cubeName(), dependencyCase.mdx());
        if (!dependencyCase.forbiddenHierarchyUniqueNames().isEmpty()) {
            assertion.doesNotDependOn(
                    dependencyCase.forbiddenHierarchyUniqueNames().toArray(String[]::new));
        }
        if (!dependencyCase.hierarchyUniqueNames().isEmpty()
                || dependencyCase.forbiddenHierarchyUniqueNames().isEmpty()) {
            assertion.dependsOnExactly(dependencyCase.hierarchyUniqueNames().toArray(String[]::new));
        }
    }

    private void runResultStyle(Connection connection, ResultStyleCase styleCase) {
        if (styleCase.scalar()) {
            // VALUE_NOT_NULL is a stronger form of VALUE, so both count as a scalar answer.
            CalcAssertions.assertThatScalarExpr(connection, cubeName(), styleCase.mdx())
                    .isNotACompiledConstant()
                    .hasResultStyleIn(ResultStyle.VALUE, ResultStyle.VALUE_NOT_NULL);
            return;
        }
        var assertion = CalcAssertions.assertThatSetExpr(connection, cubeName(), styleCase.mdx(),
                styleCase.requested());
        // The general rule first, then the exact style the contract names.
        assertion.satisfiesRequestedStyle();
        assertion.hasResultStyle(styleCase.expected());
        if (styleCase.requireIndependentMutableList()) {
            assertion.producesIndependentMutableList();
        }
    }

    /** Inverse of {@link #assertNoUndiagnosedCrash}: fails when the recorded crash is gone. */
    private void assertStillCrashes(Connection connection, String mdx, String label,
            String reason) {
        CrashPolicy policy = CrashPolicy.standard();
        Optional<Throwable> thrown = MdxValues.errorOf(connection, cubeName(), mdx);
        if (thrown.isEmpty() || policy.isDiagnosed(thrown.get())) {
            throw AssertionMessages.failed(
                    "a recorded defect is gone" + System.lineSeparator()
                            + "Call:" + System.lineSeparator() + mdx + "   [" + label + ']'
                            + System.lineSeparator() + System.lineSeparator()
                            + "This edge case is recorded as known to crash undiagnosed:"
                            + System.lineSeparator() + "    " + reason
                            + System.lineSeparator() + System.lineSeparator()
                            + """
                            It no longer does. Remove the record: replace
                            edgeCaseMdxKnownToCrash(...) with edgeCaseMdx(...) in the contract, so
                            the fixed behaviour is guarded from here on.
                            """,
                    "an undiagnosed crash, as recorded",
                    thrown.map(t -> t.getClass().getName()).orElse("no exception at all"));
        }
    }

    /** The MDX yields a value or an exception that {@link CrashPolicy} counts as diagnosed. */
    private void assertNoUndiagnosedCrash(Connection connection, String mdx, String label) {
        CrashPolicy policy = CrashPolicy.standard();
        Optional<Throwable> thrown = MdxValues.errorOf(connection, cubeName(), mdx);
        if (thrown.isPresent() && !policy.isDiagnosed(thrown.get())) {
            throw AssertionMessages.failed(
                    "edge case crashed" + System.lineSeparator()
                            + "Call:" + System.lineSeparator() + mdx + "   [" + label + ']'
                            + System.lineSeparator() + System.lineSeparator()
                            + """
                            An edge case must either produce a value (MDX NULL and the empty cell count
                            as values) or fail with a diagnosed exception. It failed with an
                            undiagnosed one.

                            allowed:   OlapRuntimeException with a non-blank message (this includes
                                       the cancellation and limit exceptions of
                                       org.eclipse.daanse.olap.exceptions)
                            forbidden: JDK runtime exceptions that escaped by accident

                            """ + policy.explain(thrown.get()),
                    "a value or a diagnosed exception", thrown.get().getClass().getName(), thrown.get());
        }
    }

    private void skipIfWaived(Promise promise) {
        if (contract().isWaived(promise)) {
            Assumptions.abort("waived: " + contract().waiverReason(promise));
        }
    }

    private DynamicTest waivedTest(Promise promise) {
        return DynamicTest.dynamicTest(
                contract().name() + " » " + promise + " » waived",
                () -> Assumptions.abort("waived: " + contract().waiverReason(promise)));
    }

    private static String describe(CallCase callCase) {
        String args = callCase.argumentCategories().stream()
                .map(c -> "<" + c.getPrettyName() + ">")
                .reduce((a, b) -> a + ", " + b).orElse("");
        String suffix = callCase.expectRejection() ? " rejected" : " resolves";
        return "(" + args + ")" + suffix + (callCase.scalarContext() ? " [scalar context]" : "");
    }
}