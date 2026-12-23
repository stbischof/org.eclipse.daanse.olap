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

import org.eclipse.daanse.mdx.model.api.expression.operation.OperationAtom;
import org.eclipse.daanse.olap.api.DataType;
import org.eclipse.daanse.olap.api.exception.OlapRuntimeException;
import org.eclipse.daanse.olap.api.function.ArgumentBinding;
import org.eclipse.daanse.olap.api.function.FunctionDefinition;
import org.eclipse.daanse.olap.api.function.FunctionResolutionResult;
import org.eclipse.daanse.olap.api.function.FunctionResolver;
import org.eclipse.daanse.olap.api.function.FunctionService;
import org.eclipse.daanse.olap.api.function.ResolutionExplanation;
import org.eclipse.daanse.olap.api.query.component.Expression;
import org.eclipse.daanse.olap.testkit.assertions.AssertionMessages;
import org.eclipse.daanse.olap.testkit.function.stub.ResolutionOnlyValidator;

/**
 * Assertions about how one call of a function resolves. Obtain it from
 * {@link FunctionAssert#calledWith(DataType...)}; nothing is compiled or evaluated.
 */
public final class CallAssert {

    private static final String NL = System.lineSeparator();

    private final FunctionService functionService;
    private final OperationAtom atom;
    private final Expression[] args;
    private final boolean scalarContext;

    CallAssert(FunctionService functionService, OperationAtom atom, Expression[] args, boolean scalarContext) {
        this.functionService = functionService;
        this.atom = atom;
        this.args = args;
        this.scalarContext = scalarContext;
    }

    // ---- context -----------------------------------------------------------

    /** Resolves in set context, where a bare {@code *} may resolve to CrossJoin. The default. */
    public CallAssert inSetContext() {
        return new CallAssert(functionService, atom, args, false);
    }

    /** Resolves in scalar context, where a bare {@code *} resolves to multiplication. */
    public CallAssert inScalarContext() {
        return new CallAssert(functionService, atom, args, true);
    }


    // ---- resolution --------------------------------------------------------

    /** Exactly one overload matches the call at the lowest conversion cost. */
    public CallAssert resolvesUniquely() {
        ResolutionExplanation explanation = explanation();
        int matches = explanation.bestMatches().size();
        if (matches == 1) {
            return this;
        }
        if (matches == 0) {
            throw AssertionMessages.mismatch("call resolution", "Call", callSignature(),
                    "exactly one match", "0 matches",
                    ResolutionExplanationPrinter.render(explanation));
        }
        throw AssertionMessages.mismatch("call resolution", "Call", callSignature(),
                "exactly one match",
                matches + " matches at equal cost " + explanation.bestMatches().get(0).cost(),
                ResolutionExplanationPrinter.render(explanation) + NL + """
                ValidatorImpl.getDef would fail here with "More than one function matches signature".
                Two overloads at equal conversion cost means the caller cannot disambiguate.
                Either the overloads must differ in cost, or one of them must not be registered.
                """);
    }

    /** The call resolves uniquely to an instance of {@code expected}. */
    public CallAssert resolvesTo(Class<? extends FunctionDefinition> expected) {
        resolvesUniquely();
        FunctionDefinition actual = winner().definition();
        if (!expected.isInstance(actual)) {
            throw AssertionMessages.mismatch("resolved definition", "Call", callSignature(),
                    expected.getName(), actual.getClass().getName(),
                    ResolutionExplanationPrinter.render(explanation()));
        }
        return this;
    }

    /** The matched overload has this signature, in the text form of {@link SignatureText}. */
    public CallAssert resolvesToOverload(String declaredSignature) {
        resolvesUniquely();
        String actual = SignatureText.ofDeclaration(winner().matchedMetaData());
        if (!declaredSignature.equals(actual)) {
            throw AssertionMessages.mismatch("matched overload", "Call", callSignature(),
                    declaredSignature, actual,
                    ResolutionExplanationPrinter.render(explanation()));
        }
        return this;
    }

    /** A resolver of type {@code expected} is among the resolvers that match the call. */
    public CallAssert resolvesVia(Class<? extends FunctionResolver> expected) {
        resolvesUniquely();
        boolean found = explanation().candidates().stream()
                .filter(c -> c.result().isPresent())
                .anyMatch(c -> expected.isInstance(c.resolver()));
        if (!found) {
            throw AssertionMessages.mismatch("matching resolver", "Call", callSignature(),
                    expected.getName(),
                    explanation().candidates().stream()
                            .filter(c -> c.result().isPresent())
                            .map(c -> c.resolver().getClass().getName())
                            .reduce((a, b) -> a + NL + b).orElse("(none)"),
                    ResolutionExplanationPrinter.render(explanation()));
        }
        return this;
    }

    /** No overload matches the call. */
    public CallAssert isRejected() {
        ResolutionExplanation explanation = explanation();
        if (!explanation.bestMatches().isEmpty()) {
            FunctionResolutionResult result = explanation.bestMatches().get(0);
            throw AssertionMessages.mismatch("call rejection", "Call", callSignature(),
                    "no match", SignatureText.ofDeclaration(result.matchedMetaData()),
                    ResolutionExplanationPrinter.render(explanation) + NL
                            + conversionNarrative(result));
        }
        return this;
    }

    /** The call is rejected and the message of the validator contains {@code messageSubstring}. */
    public CallAssert isRejectedBecause(String messageSubstring) {
        isRejected();
        try {
            validator().getDef(args, atom);
        } catch (OlapRuntimeException e) {
            String message = String.valueOf(e.getMessage());
            if (!message.contains(messageSubstring)) {
                throw AssertionMessages.mismatch("rejection message", "Call", callSignature(),
                        messageSubstring, message, null);
            }
            return this;
        }
        throw AssertionMessages.failed(
                "call was expected to be rejected with a message containing '" + messageSubstring + '\''
                        + NL + "Call:" + NL + callSignature() + NL + NL
                        + "Validator.getDef returned a definition instead of throwing.",
                messageSubstring, "<no exception>");
    }

    /** Two or more overloads match at the same lowest cost. */
    public CallAssert isAmbiguous() {
        int matches = explanation().bestMatches().size();
        if (matches < 2) {
            throw AssertionMessages.mismatch("ambiguity", "Call", callSignature(),
                    "more than one best match", matches + " best match(es)",
                    ResolutionExplanationPrinter.render(explanation()));
        }
        return this;
    }

    /** Same as {@link #isRejected()}; for {@code NonFunctionResolver} entries, which are listed only. */
    public CallAssert neverResolves() {
        return isRejected();
    }


    // ---- type, bindings and cost -------------------------------------------

    /** The matched overload declares this return category. */
    public CallAssert resolvesToReturnCategory(DataType expected) {
        resolvesUniquely();
        DataType actual = winner().matchedMetaData().returnCategory();
        if (actual != expected) {
            throw AssertionMessages.mismatch("declared return category", "Call", callSignature(),
                    expected.name(), actual.name(),
                    """
                    This is the category declared on the matched overload. The type the call
                    actually produces comes from FunctionDefinition.createCall and needs a cube;
                    assert it with CalcAssert.hasType(...) in stage B.
                    """);
        }
        return this;
    }

    /**
     * Argument i binds to parameter i, which has category {@code parameterCategories[i]}.
     */
    public CallAssert bindsArgumentsTo(DataType... parameterCategories) {
        resolvesUniquely();
        List<ArgumentBinding> bindings = winner().bindings();
        if (bindings.isEmpty()) {
            throw AssertionMessages.failed(
                    "no argument bindings available" + NL + "Call:" + NL + callSignature() + NL + NL
                            + """
                            FunctionResolutionResult.bindings() is empty. Hand-written resolvers that
                            build their result with FunctionResolutionResultR.of(definition, conversions)
                            instead of going through FunctionMetaDataMatcher carry no binding trace.
                            Assert resolvesToOverload(...) instead.
                            """,
                    "one binding per argument", "0 bindings");
        }
        boolean matches = bindings.size() == parameterCategories.length;
        for (int i = 0; matches && i < parameterCategories.length; i++) {
            ArgumentBinding binding = bindings.get(i);
            matches = binding.argumentIndex() == i && binding.parameterIndex() == i
                    && binding.parameterCategory() == parameterCategories[i];
        }
        if (!matches) {
            String expected = renderExpectedBindings(parameterCategories);
            String actual = ResolutionExplanationPrinter.renderBindings(winner());
            throw AssertionMessages.mismatch("argument bindings", "Call", callSignature(),
                    expected, actual, null);
        }
        return this;
    }

    /** The argument at {@code argumentIndex} binds to the parameter at {@code parameterIndex}. */
    public CallAssert bindsArgumentToParameter(int argumentIndex, int parameterIndex) {
        resolvesUniquely();
        boolean ok = winner().bindings().stream()
                .anyMatch(b -> b.argumentIndex() == argumentIndex && b.parameterIndex() == parameterIndex);
        if (!ok) {
            throw AssertionMessages.mismatch("argument binding", "Call", callSignature(),
                    "arg#" + argumentIndex + " -> param#" + parameterIndex,
                    ResolutionExplanationPrinter.renderBindings(winner()), null);
        }
        return this;
    }

    public CallAssert resolvesWithoutConversion() {
        return resolvesWithConversionCost(0);
    }

    /** The call resolves uniquely with this total conversion cost. */
    public CallAssert resolvesWithConversionCost(int expected) {
        resolvesUniquely();
        int actual = winner().cost();
        if (actual != expected) {
            throw AssertionMessages.mismatch("conversion cost", "Call", callSignature(),
                    "conversion cost " + expected, "conversion cost " + actual,
                    conversionNarrative(winner()));
        }
        return this;
    }

    /**
     * No resolver of the atom throws for this call. {@code FunctionResolver.resolve} returns
     * a match or {@code Optional.empty()}, never an exception.
     */
    public CallAssert resolutionDoesNotThrow() {
        for (FunctionResolver resolver : functionService.getResolvers(atom)) {
            try {
                resolver.resolve(args, validator());
            } catch (RuntimeException | StackOverflowError thrown) {
                throw AssertionMessages.failed(
                        "FunctionResolver.resolve threw instead of returning Optional.empty()" + NL
                                + "Call:" + NL + callSignature() + NL + NL
                                + """
                                resolve(...) is a pure predicate: it must return a match or
                                Optional.empty() for every input. Throwing makes the whole query fail
                                during validation with a stack trace instead of a diagnosed
                                "No function matches signature" message.

                                resolver: %s
                                """.formatted(resolver.getClass().getName()),
                        "Optional.empty() or a match", thrown.getClass().getName(), thrown);
            }
        }
        return this;
    }

    // ---- diagnostics -------------------------------------------------------

    /** The rendered candidate report, for custom assertions and debugging. */
    public String explain() {
        return ResolutionExplanationPrinter.render(explanation());
    }

    /** All candidates and best matches of the call. */
    public ResolutionExplanation explanation() {
        return validator().explainDef(args, atom);
    }

    /** The unique best match; fails when there is none or more than one. */
    public FunctionResolutionResult winner() {
        return explanation().winner().orElseThrow(
                () -> AssertionMessages.failed("call does not resolve uniquely" + NL + explain(),
                        "exactly one match", explanation().bestMatches().size() + " matches"));
    }

    // ---- internals ---------------------------------------------------------

    private ResolutionOnlyValidator validator() {
        return scalarContext
                ? ResolutionOnlyValidator.inScalarContext(functionService)
                : ResolutionOnlyValidator.inSetContext(functionService);
    }

    private String callSignature() {
        return SignatureText.ofCall(atom, args);
    }

    private String renderExpectedBindings(DataType[] parameterCategories) {
        StringBuilder buf = new StringBuilder();
        for (int i = 0; i < parameterCategories.length; i++) {
            buf.append("          arg#").append(i).append(' ')
               .append("<").append(args[i].getCategory().getPrettyName()).append(">")
               .append(" -> param#").append(i).append(' ')
               .append("<").append(parameterCategories[i].getPrettyName()).append(">").append(NL);
        }
        return buf.toString();
    }

    private String conversionNarrative(FunctionResolutionResult result) {
        if (result.conversions().isEmpty()) {
            return "No implicit conversion was needed.";
        }
        StringBuilder buf = new StringBuilder("Conversions applied:").append(NL);
        for (ArgumentBinding binding : result.bindings()) {
            if (binding.conversionCost() > 0) {
                buf.append("  arg#").append(binding.argumentIndex()).append(' ')
                   .append("<").append(binding.argumentCategory().getPrettyName()).append("> -> <")
                   .append(binding.parameterCategory().getPrettyName()).append(">  cost ")
                   .append(binding.conversionCost()).append(NL);
            }
        }
        buf.append("""
                Total cost %d. The conversion table is TypeUtil.canConvert
                (common/src/main/java/org/eclipse/daanse/olap/util/type/TypeUtil.java).
                """.formatted(result.cost()));
        return buf.toString();
    }
}