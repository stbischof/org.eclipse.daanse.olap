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

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;

import org.eclipse.daanse.mdx.model.api.expression.operation.FunctionOperationAtom;
import org.eclipse.daanse.mdx.model.api.expression.operation.OperationAtom;
import org.eclipse.daanse.olap.api.DataType;
import org.eclipse.daanse.olap.api.calc.ResultStyle;
import org.eclipse.daanse.olap.api.function.FunctionDefinition;

/**
 * What one MDX function promises. A contract is data: build it with {@link #of(String)},
 * run it with {@link AbstractFunctionContractTest}. {@code FunctionContracts.all()} lists
 * all contracts for the coverage meta test.
 *
 * <p>The cases run in two stages. <b>Stage A</b> resolves a call with stub arguments against
 * the function registry; it needs no cube and covers {@code REGISTRATION}, {@code SIGNATURE},
 * {@code RESOLUTION} and the generated probes of {@code EDGE}. <b>Stage B</b> evaluates MDX
 * against a connection; it covers {@code RESULT}, {@code DEPENDENCIES}, {@code RESULT_SHAPE}
 * and the MDX cases of {@code EDGE}. Stage B tests are aborted when the test supplies no
 * connection.
 *
 * <p>{@code SIGNATURE}, {@code RESOLUTION}, {@code EDGE}, {@code RESULT}, {@code DEPENDENCIES}
 * and {@code RESULT_SHAPE} each need cases or a waiver with a reason; {@link Builder#build()}
 * rejects a contract that has neither.
 *
 * <p>How to write a contract: a class {@code XyzContract} holds a constant {@code CONTRACT},
 * built as {@code FunctionContract.of("Xyz").signatures(...).returns(...).arity(...)
 * .resolvesTo(...).rejects(...).autoEdgeCases().value(...).dependsOn(...).resultStyle(...)
 * .build()}. A test class {@code XyzContractTest} returns it from {@code contract()}, and
 * {@code FunctionContracts.all()} lists it.
 * <ul>
 * <li>{@code signatures(...)} lists all overloads of all resolvers of the atom.</li>
 * <li>{@code arity(min, max)} takes {@code Integer.MAX_VALUE} as {@code max} for a repeatable
 * parameter.</li>
 * <li>{@code value(...)} evaluates the expression as the formula of a calculated member
 * {@code [Measures].[Foo]}, the only cell of the query, so every other hierarchy is on its
 * default member.</li>
 * <li>A {@code ...KnownDefect} case states the correct expectation, not the value observed
 * today. Any failure, a parse error included, keeps it green, so check the MDX by hand.</li>
 * </ul>
 */
public record FunctionContract(
        String name,
        Class<? extends OperationAtom> atomClass,
        List<String> declaredSignatures,
        Optional<DataType> returnCategory,
        OptionalInt minArity,
        OptionalInt maxArity,
        List<String> reservedWords,
        List<CallCase> calls,
        List<EdgeCase> edgeCases,
        List<ValueCase> values,
        List<DependencyCase> dependencies,
        List<ResultStyleCase> resultStyles,
        Map<Promise, String> waivers) {

    /**
     * The promises a contract makes.
     * <ul>
     * <li>{@code REGISTRATION}: the function is registered under its name and atom.</li>
     * <li>{@code SIGNATURE}: declared signatures, return category, arity, reserved words and
     * a description match the registry, and the declared signatures match the calls the
     * resolver accepts. That comparison covers calls with zero to two arguments of the 14
     * probe categories, in set context.</li>
     * <li>{@code RESOLUTION}: a call with given argument categories resolves to exactly one
     * definition, or is rejected.</li>
     * <li>{@code RESULT}: an MDX expression evaluates to the expected formatted value.</li>
     * <li>{@code EDGE}: an edge case yields a value or a diagnosed exception.</li>
     * <li>{@code DEPENDENCIES}: the compiled expression depends on the expected
     * hierarchies.</li>
     * <li>{@code RESULT_SHAPE}: the compiled expression answers in the expected
     * {@code ResultStyle}.</li>
     * </ul>
     */
    public enum Promise {
        REGISTRATION, SIGNATURE, RESOLUTION, RESULT, EDGE, DEPENDENCIES, RESULT_SHAPE
    }

    /**
     * A call with stub arguments of the given categories (stage A). Present expectations
     * are checked; {@code expectRejection} expects that no overload accepts the call.
     */
    public record CallCase(
            List<DataType> argumentCategories,
            boolean scalarContext,
            Optional<Class<? extends FunctionDefinition>> expectedDefinition,
            Optional<String> expectedOverload,
            Optional<DataType> expectedReturnCategory,
            OptionalInt expectedConversionCost,
            boolean expectRejection,
            Optional<String> expectedRejectionMessage) {
    }

    /**
     * An edge case. Only a case with MDX runs (stage B); the stage A edge probes are generated
     * by {@code EdgeCaseBattery}.
     *
     * @param knownCrash when present, the reason why this case crashes undiagnosed. The
     *                   case still runs and the test fails once the crash is gone.
     */
    public record EdgeCase(String label, List<DataType> argumentCategories, Optional<String> mdx,
            Optional<String> knownCrash) {

        public EdgeCase(String label, List<DataType> argumentCategories, Optional<String> mdx) {
            this(label, argumentCategories, mdx, Optional.empty());
        }

    }

    /**
     * An MDX expression and its expected formatted value (stage B).
     *
     * @param formatString when present, the {@code FORMAT_STRING} of the probing calculated
     *                     member; whether it changes the text depends on the
     *                     provider.
     * @param knownDefect  see {@link DependencyCase#knownDefect()}
     */
    public record ValueCase(String mdx, String expectedFormattedValue, Optional<String> formatString,
            Optional<String> knownDefect) {

        public ValueCase(String mdx, String expectedFormattedValue, Optional<String> formatString) {
            this(mdx, expectedFormattedValue, formatString, Optional.empty());
        }
    }

    /**
     * An MDX expression and the hierarchies it depends on (stage B). A non-empty
     * {@code hierarchyUniqueNames}, or an empty forbidden list, asserts the exact dependency
     * set; {@code forbiddenHierarchyUniqueNames} asserts independence from those hierarchies.
     *
     * @param scalar      compile as scalar expression instead of set expression
     * @param knownDefect when present, the reason why this case fails. The case still runs
     *                    and the test fails once it passes.
     */
    public record DependencyCase(String mdx, boolean scalar, List<String> hierarchyUniqueNames,
            List<String> forbiddenHierarchyUniqueNames, Optional<String> knownDefect) {

        public DependencyCase(String mdx, boolean scalar, List<String> hierarchyUniqueNames,
                List<String> forbiddenHierarchyUniqueNames) {
            this(mdx, scalar, hierarchyUniqueNames, forbiddenHierarchyUniqueNames,
                    Optional.empty());
        }
    }

    /**
     * An MDX expression and its result style (stage B).
     *
     * @param requireIndependentMutableList each evaluation returns a new list that the
     *                                      caller may modify
     * @param knownDefect                   see {@link DependencyCase#knownDefect()}
     * @param scalar                        a scalar expression that answers {@code VALUE}
     *                                      or {@code VALUE_NOT_NULL}
     */
    public record ResultStyleCase(String mdx, ResultStyle requested, ResultStyle expected,
            boolean requireIndependentMutableList, Optional<String> knownDefect, boolean scalar) {

        public ResultStyleCase(String mdx, ResultStyle requested, ResultStyle expected,
                boolean requireIndependentMutableList) {
            this(mdx, requested, expected, requireIndependentMutableList, Optional.empty(), false);
        }

        public ResultStyleCase(String mdx, ResultStyle requested, ResultStyle expected,
                boolean requireIndependentMutableList, Optional<String> knownDefect) {
            this(mdx, requested, expected, requireIndependentMutableList, knownDefect, false);
        }
    }

    public static Builder of(String name) {
        return new Builder(name);
    }

    public boolean isWaived(Promise promise) {
        return waivers.containsKey(promise);
    }

    public String waiverReason(Promise promise) {
        return waivers.get(promise);
    }

    /** The key of the coverage meta test, for example {@code "Head (FunctionOperationAtom)"}. */
    public String key() {
        return name + " (" + atomClass.getSimpleName() + ")";
    }

    public OperationAtom atom() {
        return atomClass == FunctionOperationAtom.class
                ? new FunctionOperationAtom(name)
                : FunctionRegistryIndex.syntheticAtom(name, atomClass);
    }
}