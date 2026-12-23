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

import org.eclipse.daanse.olap.testkit.function.FunctionContract.CallCase;
import org.eclipse.daanse.olap.testkit.function.FunctionContract.DependencyCase;
import org.eclipse.daanse.olap.testkit.function.FunctionContract.EdgeCase;
import org.eclipse.daanse.olap.testkit.function.FunctionContract.Promise;
import org.eclipse.daanse.olap.testkit.function.FunctionContract.ResultStyleCase;
import org.eclipse.daanse.olap.testkit.function.FunctionContract.ValueCase;
import java.util.ArrayList;
import java.util.EnumMap;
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
 * Fluent builder of a {@link FunctionContract}; start with {@link FunctionContract#of(String)}.
 *
 * <p>Methods are grouped by {@link Promise}. {@link #build()} fails when one of
 * {@code SIGNATURE}, {@code RESOLUTION}, {@code EDGE}, {@code RESULT}, {@code DEPENDENCIES}
 * or {@code RESULT_SHAPE} has neither cases nor a {@link #waive waiver}.
 *
 * <p>A {@code ...KnownDefect} or {@code ...KnownToCrash} case records a failing case with a
 * reason. It still runs, and the test fails once the case passes, so the record is removed
 * when the defect is fixed. Prefer it over waiving the whole promise. State the correct
 * expectation, not the value observed today. Any failure, a parse error included, counts as
 * the recorded defect, so check the MDX by hand.
 */
public final class Builder {

    private final String name;
    private Class<? extends OperationAtom> atomClass = FunctionOperationAtom.class;
    private final List<String> declaredSignatures = new ArrayList<>();
    private Optional<DataType> returnCategory = Optional.empty();
    private OptionalInt minArity = OptionalInt.empty();
    private OptionalInt maxArity = OptionalInt.empty();
    private final List<String> reservedWords = new ArrayList<>();
    private final List<CallCase> calls = new ArrayList<>();
    private final List<EdgeCase> edgeCases = new ArrayList<>();
    private final List<ValueCase> values = new ArrayList<>();
    private final List<DependencyCase> dependencies = new ArrayList<>();
    private final List<ResultStyleCase> resultStyles = new ArrayList<>();
    private final Map<Promise, String> waivers = new EnumMap<>(Promise.class);
    private boolean autoEdgeCases;

    Builder(String name) {
        this.name = name;
    }

    // ---- REGISTRATION and SIGNATURE ----------------------------------------

    /** The atom class the function is registered under; default {@code FunctionOperationAtom}. */
    public Builder atom(Class<? extends OperationAtom> value) { this.atomClass = value; return this; }
    /**
     * All signatures the resolvers of the atom declare, each in the form
     * {@code <Set> Head(<Set>, <Numeric Expression>)}; order does not matter. A mismatch prints
     * the declared list.
     */
    public Builder signatures(String... declared) { declaredSignatures.addAll(List.of(declared)); return this; }
    /** Every declared overload returns this category. */
    public Builder returns(DataType category) { returnCategory = Optional.of(category); return this; }
    /**
     * The smallest and the largest parameter count over all declared overloads; pass
     * {@code Integer.MAX_VALUE} as {@code max} for a repeatable parameter.
     */
    public Builder arity(int min, int max) { minArity = OptionalInt.of(min); maxArity = OptionalInt.of(max); return this; }
    /** Exactly the reserved words of all resolvers of the atom, ignoring case and order. */
    public Builder reservedWords(String... words) { reservedWords.addAll(List.of(words)); return this; }

    // ---- RESOLUTION --------------------------------------------------------

    /** A call with these argument categories resolves uniquely to {@code definition}. */
    public Builder resolvesTo(Class<? extends FunctionDefinition> definition, DataType... args) {
        calls.add(new CallCase(List.of(args), false, Optional.of(definition), Optional.empty(),
                Optional.empty(), OptionalInt.empty(), false, Optional.empty()));
        return this;
    }

    /** Like {@link #resolvesTo}, and the resolved call returns {@code returnCategory}. */
    public Builder resolvesToReturning(DataType returnCategory,
            Class<? extends FunctionDefinition> definition, DataType... args) {
        calls.add(new CallCase(List.of(args), false, Optional.of(definition), Optional.empty(),
                Optional.of(returnCategory), OptionalInt.empty(), false, Optional.empty()));
        return this;
    }

    /** Like {@link #resolvesTo}, with the call validated in scalar context. */
    public Builder resolvesToInScalarContext(Class<? extends FunctionDefinition> definition, DataType... args) {
        calls.add(new CallCase(List.of(args), true, Optional.of(definition), Optional.empty(),
                Optional.empty(), OptionalInt.empty(), false, Optional.empty()));
        return this;
    }

    /** A call with these argument categories resolves to the overload with this signature. */
    public Builder resolvesToOverload(String declaredSignature, DataType... args) {
        calls.add(new CallCase(List.of(args), false, Optional.empty(), Optional.of(declaredSignature),
                Optional.empty(), OptionalInt.empty(), false, Optional.empty()));
        return this;
    }

    /**
     * Like {@link #resolvesTo}, and the conversion costs of all arguments add up to
     * {@code cost}. The cost of one conversion is set in {@code TypeUtil.canConvert}; 0 means
     * no conversion.
     */
    public Builder resolvesWithCost(int cost, Class<? extends FunctionDefinition> definition, DataType... args) {
        calls.add(new CallCase(List.of(args), false, Optional.of(definition), Optional.empty(),
                Optional.empty(), OptionalInt.of(cost), false, Optional.empty()));
        return this;
    }

    /** No overload accepts a call with these argument categories. */
    public Builder rejects(DataType... args) {
        calls.add(new CallCase(List.of(args), false, Optional.empty(), Optional.empty(),
                Optional.empty(), OptionalInt.empty(), true, Optional.empty()));
        return this;
    }

    /** Like {@link #rejects}, and the rejection message contains {@code messageSubstring}. */
    public Builder rejectsWith(String messageSubstring, DataType... args) {
        calls.add(new CallCase(List.of(args), false, Optional.empty(), Optional.empty(),
                Optional.empty(), OptionalInt.empty(), true, Optional.of(messageSubstring)));
        return this;
    }

    /** Waives {@code RESOLUTION} for a {@code NonFunctionResolver} entry, which is listed only. */
    public Builder neverResolves() {
        return waive(Promise.RESOLUTION, "NonFunctionResolver: catalogue entry only, resolves via another atom");
    }

    // ---- EDGE --------------------------------------------------------------

    /**
     * Names the generated stage A probes of {@code EdgeCaseBattery} as the edge cases of this
     * contract, so that {@code EDGE} needs no MDX case. The probes run for every contract that
     * does not waive {@code EDGE}, with or without this call.
     */
    public Builder autoEdgeCases() { this.autoEdgeCases = true; return this; }

    /** A labelled stage A edge case: resolving a call with these categories does not throw. */
    public Builder edgeCase(String label, DataType... args) {
        edgeCases.add(new EdgeCase(label, List.of(args), Optional.empty()));
        return this;
    }

    /** A stage B edge case: the MDX yields a value, MDX NULL included, or a diagnosed exception. */
    public Builder edgeCaseMdx(String label, String mdx) {
        edgeCases.add(new EdgeCase(label, List.of(), Optional.of(mdx)));
        return this;
    }

    /**
     * An MDX edge case that crashes with an undiagnosed exception.
     *
     * @param reason why the defect is open
     */
    public Builder edgeCaseMdxKnownToCrash(String label, String mdx, String reason) {
        edgeCases.add(new EdgeCase(label, List.of(), Optional.of(mdx), Optional.of(reason)));
        return this;
    }

    // ---- RESULT ------------------------------------------------------------

    /**
     * The MDX expression evaluates to this formatted value. The expression is the formula of a
     * calculated member {@code [Measures].[Foo]}, the only cell of the query, so every other
     * hierarchy is on its default member.
     */
    public Builder value(String mdx, String expectedFormattedValue) {
        values.add(new ValueCase(mdx, expectedFormattedValue, Optional.empty()));
        return this;
    }

    /**
     * Like {@link #value(String, String)}, with an explicit {@code FORMAT_STRING} on the
     * probing calculated member. The in-memory provider of module function ignores the format
     * string and prints a number in plain notation without trailing zeros ({@code 2.5},
     * {@code 120}); use this form only for a provider that formats cells.
     */
    public Builder value(String mdx, String formatString, String expectedFormattedValue) {
        values.add(new ValueCase(mdx, expectedFormattedValue, Optional.of(formatString)));
        return this;
    }

    /** A value case that fails for the given reason. */
    public Builder valueKnownDefect(String mdx, String expectedFormattedValue, String reason) {
        values.add(new ValueCase(mdx, expectedFormattedValue, Optional.empty(),
                Optional.of(reason)));
        return this;
    }

    /** The MDX expression evaluates to MDX NULL, which formats as the empty string. */
    public Builder valueIsNull(String mdx) { return value(mdx, ""); }

    // ---- DEPENDENCIES ------------------------------------------------------

    /** The set expression depends on exactly these hierarchies, given by unique name. */
    public Builder dependsOn(String mdx, String... hierarchyUniqueNames) {
        dependencies.add(new DependencyCase(mdx, false, List.of(hierarchyUniqueNames), List.of()));
        return this;
    }

    /** The scalar expression depends on exactly these hierarchies. */
    public Builder scalarDependsOn(String mdx, String... hierarchyUniqueNames) {
        dependencies.add(new DependencyCase(mdx, true, List.of(hierarchyUniqueNames), List.of()));
        return this;
    }

    /**
     * The scalar expression does not depend on these hierarchies; other dependencies are not
     * checked. Use it for functions that bind the hierarchies of a set argument.
     */
    public Builder scalarDoesNotDependOn(String mdx, String... hierarchyUniqueNames) {
        dependencies.add(new DependencyCase(mdx, true, List.of(), List.of(hierarchyUniqueNames)));
        return this;
    }

    /**
     * Set-expression counterpart of {@link #scalarDoesNotDependOn}. Use it when a member
     * argument is coerced to a scalar, which depends on every hierarchy except its own, so
     * that the exact list of {@link #dependsOn} would change with the cube.
     */
    public Builder doesNotDependOn(String mdx, String... hierarchyUniqueNames) {
        dependencies.add(new DependencyCase(mdx, false, List.of(), List.of(hierarchyUniqueNames)));
        return this;
    }

    /** A {@link #dependsOn} case that fails for the given reason. */
    public Builder dependsOnKnownDefect(String mdx, String reason, String... hierarchyUniqueNames) {
        dependencies.add(new DependencyCase(mdx, false, List.of(hierarchyUniqueNames), List.of(),
                Optional.of(reason)));
        return this;
    }

    /** Scalar counterpart of {@link #dependsOnKnownDefect}. */
    public Builder scalarDependsOnKnownDefect(String mdx, String reason,
            String... hierarchyUniqueNames) {
        dependencies.add(new DependencyCase(mdx, true, List.of(hierarchyUniqueNames), List.of(),
                Optional.of(reason)));
        return this;
    }

    // ---- RESULT_SHAPE ------------------------------------------------------

    /**
     * The set expression, compiled with {@code requested}, reports exactly {@code expected},
     * which must be at least as strong as {@code requested}.
     */
    public Builder resultStyle(String mdx, ResultStyle requested, ResultStyle expected) {
        resultStyles.add(new ResultStyleCase(mdx, requested, expected, false));
        return this;
    }

    /** A {@link #resultStyle} case that fails for the given reason. */
    public Builder resultStyleKnownDefect(String mdx, ResultStyle requested, ResultStyle expected,
            String reason) {
        resultStyles.add(new ResultStyleCase(mdx, requested, expected, false, Optional.of(reason)));
        return this;
    }

    /**
     * The scalar expression compiles to a call, not a constant, that reports {@code VALUE}
     * or {@code VALUE_NOT_NULL}. Use it for functions that return no set.
     */
    public Builder scalarResultStyle(String mdx) {
        resultStyles.add(new ResultStyleCase(mdx, ResultStyle.VALUE, ResultStyle.VALUE, false,
                Optional.empty(), true));
        return this;
    }

    /** An {@link #independentMutableList} case that fails for the given reason. */
    public Builder independentMutableListKnownDefect(String mdx, String reason) {
        resultStyles.add(new ResultStyleCase(mdx, ResultStyle.MUTABLE_LIST,
                ResultStyle.MUTABLE_LIST, true, Optional.of(reason)));
        return this;
    }

    /**
     * The set expression reports {@code MUTABLE_LIST}, the list accepts modification, and
     * modifying it does not change the next evaluation.
     */
    public Builder independentMutableList(String mdx) {
        resultStyles.add(new ResultStyleCase(mdx, ResultStyle.MUTABLE_LIST, ResultStyle.MUTABLE_LIST, true));
        return this;
    }

    // ---- waivers -----------------------------------------------------------

    /** Skips the checks of {@code promise}; the reason must not be blank. */
    public Builder waive(Promise promise, String reason) {
        if (reason == null || reason.isBlank()) {
            throw new IllegalArgumentException("a waiver needs a reason: " + name + " / " + promise);
        }
        waivers.put(promise, reason);
        return this;
    }

    /**
     * Builds the contract.
     *
     * @throws IllegalStateException when a promise has neither cases nor a waiver
     */
    public FunctionContract build() {
        List<EdgeCase> allEdgeCases = new ArrayList<>(edgeCases);
        if (autoEdgeCases) {
            allEdgeCases.add(new EdgeCase("<generated from declared parameters>", List.of(), Optional.empty()));
        }
        FunctionContract contract = new FunctionContract(name, atomClass, List.copyOf(declaredSignatures),
                returnCategory, minArity, maxArity, List.copyOf(reservedWords), List.copyOf(calls),
                List.copyOf(allEdgeCases), List.copyOf(values), List.copyOf(dependencies),
                List.copyOf(resultStyles), Map.copyOf(waivers));
        validate(contract);
        return contract;
    }

    /** Rejects a contract in which a promise has neither cases nor a waiver. */
    private static void validate(FunctionContract contract) {
        List<String> problems = new ArrayList<>();
        checkPromise(contract, Promise.SIGNATURE, !contract.declaredSignatures().isEmpty(), problems,
                ".signatures(...)");
        checkPromise(contract, Promise.RESOLUTION, !contract.calls().isEmpty(), problems,
                ".resolvesTo(...) / .rejects(...)");
        checkPromise(contract, Promise.EDGE, !contract.edgeCases().isEmpty(), problems,
                ".autoEdgeCases() / .edgeCaseMdx(...)");
        checkPromise(contract, Promise.RESULT, !contract.values().isEmpty(), problems,
                ".value(...)");
        checkPromise(contract, Promise.DEPENDENCIES, !contract.dependencies().isEmpty(), problems,
                ".dependsOn(...) / .scalarDependsOn(...)");
        checkPromise(contract, Promise.RESULT_SHAPE, !contract.resultStyles().isEmpty(), problems,
                ".resultStyle(...) / .independentMutableList(...)");
        if (!problems.isEmpty()) {
            throw new IllegalStateException("FunctionContract for '" + contract.name()
                    + "' is incomplete" + System.lineSeparator()
                    + String.join(System.lineSeparator(), problems) + System.lineSeparator()
                    + "A promise with no cases and no waiver would pass silently and give false confidence.");
        }
    }

    private static void checkPromise(FunctionContract contract, Promise promise, boolean hasCases,
            List<String> problems, String how) {
        if (hasCases && contract.isWaived(promise) && promise != Promise.SIGNATURE) {
            // a waiver beside cases would let the cases go unrun without a word;
            // SIGNATURE differs: its declarations are still checked, only the probe is waived (/003)
            problems.add("  Promise " + promise + " is waived and has cases; keep one of the two.");
        }
        if (!hasCases && !contract.isWaived(promise)) {
            problems.add("  Promise " + promise + " has neither cases nor a waiver."
                    + System.lineSeparator() + "    Add " + how
                    + " or .waive(Promise." + promise + ", \"<reason>\").");
        }
    }
}