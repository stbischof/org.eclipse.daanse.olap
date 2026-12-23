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
package org.eclipse.daanse.olap.itests.common.query;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.eclipse.daanse.olap.function.core.FunctionParameterR.param;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Optional;

import org.assertj.core.api.Assertions;
import org.eclipse.daanse.mdx.model.api.expression.operation.AmpersandQuotedPropertyOperationAtom;
import org.eclipse.daanse.mdx.model.api.expression.operation.FunctionOperationAtom;
import org.eclipse.daanse.mdx.model.api.expression.operation.InfixOperationAtom;
import org.eclipse.daanse.mdx.model.api.expression.operation.MethodOperationAtom;
import org.eclipse.daanse.mdx.model.api.expression.operation.OperationAtom;
import org.eclipse.daanse.mdx.model.api.expression.operation.PlainPropertyOperationAtom;
import org.eclipse.daanse.olap.api.DataType;
import org.eclipse.daanse.olap.api.calc.Calc;
import org.eclipse.daanse.olap.api.calc.compiler.ExpressionCompiler;
import org.eclipse.daanse.olap.api.function.ArgumentBinding;
import org.eclipse.daanse.olap.api.function.FunctionDefinition;
import org.eclipse.daanse.olap.api.function.FunctionMetaData;
import org.eclipse.daanse.olap.api.function.FunctionResolutionResult;
import org.eclipse.daanse.olap.api.function.FunctionResolver;
import org.eclipse.daanse.olap.api.function.FunctionService;
import org.eclipse.daanse.olap.api.function.ResolutionExplanation;
import org.eclipse.daanse.olap.api.query.Validator;
import org.eclipse.daanse.olap.api.query.component.Expression;
import org.eclipse.daanse.olap.api.query.component.Query;
import org.eclipse.daanse.olap.api.query.component.ResolvedFunCall;
import org.eclipse.daanse.olap.api.type.NumericType;
import org.eclipse.daanse.olap.calc.base.constant.ConstantDoubleCalc;
import org.eclipse.daanse.olap.common.ValidatorImpl;
import org.eclipse.daanse.olap.function.core.AbstractFunctionDefinition;
import org.eclipse.daanse.olap.function.core.FunctionMetaDataR;
import org.eclipse.daanse.olap.function.core.FunctionParameterR;
import org.eclipse.daanse.olap.function.core.FunctionServiceImpl;
import org.eclipse.daanse.olap.function.core.resolver.AbstractMetaDataMultiResolver;
import org.eclipse.daanse.olap.function.core.resolver.FunctionMetaDataMatcher;
import org.eclipse.daanse.olap.function.core.resolver.ParametersCheckingFunctionDefinitionResolver;
import org.eclipse.daanse.olap.function.def.cast.CaseTestResolver;
import org.eclipse.daanse.olap.function.def.coalesceempty.CoalesceEmptyResolver;
import org.eclipse.daanse.olap.function.services.standard.StandardFunctions;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.model.CatalogDef;
import org.eclipse.daanse.olap.testkit.world.MdxAssert;
import org.eclipse.daanse.olap.testkit.world.World;
import org.eclipse.daanse.olap.query.component.MemberExpressionImpl;
import org.eclipse.daanse.olap.query.component.NumericLiteralImpl;
import org.eclipse.daanse.olap.query.component.StringLiteralImpl;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * How a call finds its function: the overloads, the cost of the conversions, the matcher that binds arguments to
 * parameters, the arity of a signature, the question "is a scalar required here", and the resolvers themselves.
 *
 * <pre>
 * Product (All): Tea, Mug      Amount: Tea 10, Mug 7
 * probe functions (only where a world takes them): Twin(Numeric) twice, Pick(Numeric) = 1 / Pick(String) = 2,
 *                                                  Pick2(Numeric, Numeric) = 1 / Pick2(Numeric, String) = 2
 * </pre>
 */
class OverloadResolutionTest {

    static final CatalogDef SHOP = Olap.catalog("Shop")
            .cube("Sales", c -> c
                    .dimension("Product", d -> d.hierarchy(h -> h.allMember("All Product").level("Product")))
                    .measure("Amount"))
            .build();

    static World shop() {
        return World.of(SHOP, store -> store
                .fact("Sales").at("Product", "Tea").value("Amount", 10).add()
                .fact("Sales").at("Product", "Mug").value("Amount", 7).add());
    }

    /** The shop with the standard functions and the probe overloads of the picture. */
    static World shopWithProbes() {
        FunctionService service = StandardFunctions.standard();
        service.addResolver(resolverOf(probe("Twin", 1, param(DataType.NUMERIC))));
        service.addResolver(resolverOf(probe("Twin", 2, param(DataType.NUMERIC))));
        service.addResolver(resolverOf(probe("Pick", 1, param(DataType.NUMERIC))));
        service.addResolver(resolverOf(probe("Pick", 2, param(DataType.STRING))));
        service.addResolver(resolverOf(probe("Pick2", 1, param(DataType.NUMERIC), param(DataType.NUMERIC))));
        service.addResolver(resolverOf(probe("Pick2", 2, param(DataType.NUMERIC), param(DataType.STRING))));
        return shop().functions(service);
    }

    /** A function that answers a fixed number. */
    static final class Probe extends AbstractFunctionDefinition {
        private final double answer;

        Probe(FunctionMetaData metaData, double answer) {
            super(metaData);
            this.answer = answer;
        }

        @Override
        public Calc<?> compileCall(ResolvedFunCall call, ExpressionCompiler compiler) {
            return new ConstantDoubleCalc(NumericType.INSTANCE, answer);
        }
    }

    static Probe probe(String name, double answer, FunctionParameterR... parameters) {
        return new Probe(metaData(new FunctionOperationAtom(name), parameters), answer);
    }

    static FunctionResolver resolverOf(FunctionDefinition definition) {
        return new ParametersCheckingFunctionDefinitionResolver(definition);
    }

    static FunctionMetaDataR metaData(OperationAtom atom, FunctionParameterR... parameters) {
        return new FunctionMetaDataR(atom, "probe", DataType.NUMERIC, parameters);
    }

    static Expression num(long value) {
        return NumericLiteralImpl.create(BigDecimal.valueOf(value));
    }

    static Expression str(String text) {
        return StringLiteralImpl.create(text);
    }

    /** The validator of a plain query of this world, the one that resolves its calls. */
    static ValidatorImpl validator(World world) {
        Query query = (Query) world.connection().parseStatement("SELECT {[Measures].[Amount]} ON 0 FROM [Sales]");
        return (ValidatorImpl) query.createValidator();
    }

    static Object value(World world, String formula) {
        return world.run("WITH MEMBER [Measures].[X] AS " + formula + " SELECT {[Measures].[X]} ON 0 FROM [Sales]")
                .view().orElseThrow().cells().get(0).value();
    }

    // ---- 001 no overload matches ----------------------------------------------------------------------------

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = ';', value = {
            "Descendants without flag ; SELECT Descendants([Product].[Product].[Tea], ) ON 0 FROM [Sales] ; No function matches signature 'Descendants(<Member>, <Empty>)'",
            "Parameter without type   ; WITH MEMBER [Measures].[X] AS Parameter(\"P\", 3) SELECT {[Measures].[X]} ON 0 FROM [Sales] ; No function matches signature 'Parameter(<String>, <Numeric Expression>)'",
            "CASE, else not numeric   ; WITH MEMBER [Measures].[X] AS CASE 1 WHEN 1 THEN 2 ELSE \"foo\" END SELECT {[Measures].[X]} ON 0 FROM [Sales] ; No function matches signature",
            "CASE, two branch types   ; WITH MEMBER [Measures].[X] AS CASE 1 WHEN 1 THEN 2 WHEN 2 THEN \"foo\" ELSE 3 END SELECT {[Measures].[X]} ON 0 FROM [Sales] ; No function matches signature" })
    void aCallNoOverloadAcceptsIsRefusedWithItsSignature(String form, String mdx, String message) {
        try (World world = shop()) {
            MdxAssert.that(world, mdx).fails().withMessageContaining(message);
        }
    }

    @Test
    void theExplanationOfACallWithoutMatchHasNoWinner() {
        try (World world = shop()) {
            ResolutionExplanation explanation = validator(world).explainDef(new Expression[] { str("P"), num(3) },
                    new FunctionOperationAtom("Parameter"));
            assertThat(explanation.signature()).isEqualTo("Parameter(<String>, <Numeric Expression>)");
            assertThat(explanation.bestMatches()).isEmpty();
            assertThat(explanation.winner()).isEmpty();
            assertThat(explanation.candidates()).isNotEmpty().allMatch(c -> c.result().isEmpty());
        }
    }

    // ---- 002 the cheapest overload wins, a tie is refused -----------------------------------------------------

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = ';', value = {
            "Generate with a text       ; Generate({[Product].[Product].[Tea], [Product].[Product].[Mug]}, [Product].[Product].CurrentMember.Name, \", \") ; Tea, Mug",
            "Replace with 3 arguments   ; Replace(\"xyzxyz\", \"xy\", \"a\")        ; azaz",
            // VBA: with a start the result begins at the start (fun.text)
            "Replace with 4 arguments   ; Replace(\"xyzxyz\", \"xy\", \"a\", 2)     ; yzaz",
            "Replace with 5 arguments   ; Replace(\"xyzxyz\", \"xy\", \"a\", 1, 1)  ; azxyz",
            "= with two texts           ; \"foo\" = \"bar\"                         ; false",
            "<> with two texts          ; \"foo\" <> \"bar\"                        ; true" })
    void theOverloadThatFitsTheArgumentsIsTaken(String form, String formula, String expected) {
        try (World world = shop()) {
            assertThat(String.valueOf(value(world, formula))).isEqualTo(expected);
        }
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({ "=", "<>" })
    void aComparisonOfTwoTextsTakesTheTextVariantWithoutCost(String operator) {
        try (World world = shop()) {
            ResolutionExplanation explanation = validator(world).explainDef(new Expression[] { str("foo"), str("bar") },
                    new InfixOperationAtom(operator));
            FunctionResolutionResult winner = explanation.winner().orElseThrow();
            assertThat(winner.matchedMetaData().parameterDataTypes()).containsExactly(DataType.STRING, DataType.STRING);
            assertThat(winner.cost()).isZero();
        }
    }

    @Test
    void theCheapestOverloadWinsAndItsCostIsTheSumOfItsConversions() {
        try (World world = shopWithProbes()) {
            Expression tea = new MemberExpressionImpl(world.member("[Product].[Product].[Tea]"));
            Expression mug = new MemberExpressionImpl(world.member("[Product].[Product].[Mug]"));
            ValidatorImpl validator = validator(world);

            FunctionResolutionResult pick = validator.explainDef(new Expression[] { tea }, new FunctionOperationAtom("Pick"))
                    .winner().orElseThrow();
            assertThat(pick.matchedMetaData().parameterDataTypes()).as("member to number (3) before member to text (4)")
                    .containsExactly(DataType.NUMERIC);
            assertThat(pick.cost()).isEqualTo(3);

            FunctionResolutionResult pick2 = validator.explainDef(new Expression[] { tea, mug }, new FunctionOperationAtom("Pick2"))
                    .winner().orElseThrow();
            assertThat(pick2.matchedMetaData().parameterDataTypes()).containsExactly(DataType.NUMERIC, DataType.NUMERIC);
            assertThat(pick2.cost()).as("3 + 3 against 3 + 4").isEqualTo(6);
            assertThat(pick2.bindings()).extracting(ArgumentBinding::conversionCost).containsExactly(3, 3);

            assertThat(value(world, "Pick([Product].[Product].[Tea])")).isEqualTo(1.0);
        }
    }

    @Test
    void twoOverloadsOfEqualCostAreRefusedAsAmbiguous() {
        try (World world = shopWithProbes()) {
            ResolutionExplanation explanation = validator(world).explainDef(new Expression[] { num(1) },
                    new FunctionOperationAtom("Twin"));
            assertThat(explanation.bestMatches()).hasSize(2);
            assertThat(explanation.winner()).isEmpty();
            MdxAssert.that(world, "WITH MEMBER [Measures].[X] AS Twin(1) SELECT {[Measures].[X]} ON 0 FROM [Sales]")
                    .fails().withMessageContaining("More than one function matches signature 'Twin(<Numeric Expression>)'");
        }
    }

    /** A text beside a number takes the value overload: the chosen branch as it is, as SSAS's Variant. */
    @Test
    void anIifBetweenATextAndANumberTakesTheVariantOfTheirCommonType() {
        try (World world = shop()) {
            assertThat(value(world, "IIf(1 = 1, \"a\", 1)")).isEqualTo("a");
            // an integer literal is a Short, as Analysis Services types it
            assertThat(value(world, "IIf(1 = 2, \"a\", 1)")).isEqualTo((short) 1);
            // the numeric overload works in doubles, whatever its literals are
            assertThat(value(world, "IIf(1 = 1, 2, 3)")).as("one kind keeps its own overload").isEqualTo(2.0);
        }
    }

    // ---- 003 the matcher ---------------------------------------------------------------------------------------

    static Optional<FunctionMetaDataMatcher.Match> match(Validator validator, FunctionParameterR[] parameters, Expression... args) {
        return FunctionMetaDataMatcher.match(metaData(new FunctionOperationAtom("M"), parameters), args, validator);
    }

    static List<Integer> boundParameters(Optional<FunctionMetaDataMatcher.Match> match) {
        return match.orElseThrow().bindings().stream().map(ArgumentBinding::parameterIndex).toList();
    }

    @Test
    void theMatcherBindsGreedilyUnitByUnitAndRollsBackHalfUnits() {
        try (World world = shop()) {
            ValidatorImpl v = validator(world);
            Expression tea = new MemberExpressionImpl(world.member("[Product].[Product].[Tea]"));
            FunctionParameterR number = param(DataType.NUMERIC);
            FunctionParameterR text = param(DataType.STRING);

            // arity outside minArity..maxArity
            assertThat(match(v, new FunctionParameterR[] { number }, num(1), num(2))).as("too many").isEmpty();
            assertThat(match(v, new FunctionParameterR[] { number })).as("too few").isEmpty();

            // an optional or skippable parameter is passed over without using up the argument
            assertThat(boundParameters(match(v, new FunctionParameterR[] { number.asOptional(), text }, str("x"))))
                    .as("optional passed over").containsExactly(1);
            assertThat(boundParameters(match(v, new FunctionParameterR[] { number.asSkippable(), text }, str("x"))))
                    .as("skippable passed over").containsExactly(1);

            // greedy, no backtracking
            assertThat(match(v, new FunctionParameterR[] { number.asOptional(), number }, num(1)))
                    .as("[optional number, number] with one argument").isEmpty();

            // a repeat group binds unit by unit while enough remains for what follows
            assertThat(boundParameters(match(v, new FunctionParameterR[] { number.repeatable(1), text.repeatable(1), number },
                    num(1), str("a"), num(2), str("b"), num(3)))).containsExactly(0, 1, 0, 1, 2);

            // a half-bound unit goes back together with its conversions
            Optional<FunctionMetaDataMatcher.Match> rolledBack = match(v,
                    new FunctionParameterR[] { number.repeatable(1), number.repeatable(1), number.asOptional() }, tea, tea, tea);
            assertThat(boundParameters(rolledBack)).containsExactly(0, 1, 2);
            assertThat(rolledBack.orElseThrow().conversions()).as("one conversion per bound member").hasSize(3);

            // a required group without a unit, and arguments left over
            assertThat(match(v, new FunctionParameterR[] { number.repeatable(1), text }, str("a"), str("b"))).as("required group without a unit").isEmpty();
            assertThat(match(v, new FunctionParameterR[] { number.asOptional() }, str("a"))).as("argument left over").isEmpty();
        }
    }

    // ---- 004 arity and calling object --------------------------------------------------------------------------

    @Test
    void theMinimalArityCountsEveryRequiredParameterOfAUnit() {
        FunctionMetaData caseTest = new CaseTestResolver().getRepresentativeFunctionMetaDatas().get(0);
        assertThat(caseTest.minArity()).as("CASE WHEN c THEN v: condition and value").isEqualTo(2);
        FunctionMetaDataR pair = metaData(new FunctionOperationAtom("Pair"),
                param(DataType.LOGICAL).repeatable(1), param(DataType.VALUE).repeatable(1));
        assertThat(pair.minArity()).isEqualTo(2);
    }

    @Test
    void theMaximalArityIsOpenOnlyForARepeatableParameter() {
        assertThat(metaData(new FunctionOperationAtom("R"), param(DataType.NUMERIC).repeatable(1)).maxArity())
                .isEqualTo(Integer.MAX_VALUE);
        assertThat(metaData(new FunctionOperationAtom("F"), param(DataType.NUMERIC), param(DataType.STRING).asOptional())
                .maxArity()).isEqualTo(2);
    }

    @Test
    void theMinimalArityOfAMissingParameterListIsNoNullPointer() {
        FunctionMetaDataR bare = new FunctionMetaDataR(new FunctionOperationAtom("Bare"), "d", DataType.NUMERIC, null);
        Assertions.assertThatCode(bare::minArity).doesNotThrowAnyException();
        assertThat(bare.minArity()).isZero();
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = ';', value = {
            "method .Name         ; METHOD    ; MEMBER",
            "property .Members    ; PROPERTY  ; LEVEL",
            "&-property           ; AMPERSAND ; MEMBER",
            "function             ; FUNCTION  ; -" })
    void theCallingObjectIsTheReceiverOfAMethodOrProperty(String form, String kind, String expected) {
        OperationAtom atom = switch (kind) {
            case "METHOD" -> new MethodOperationAtom("Name");
            case "PROPERTY" -> new PlainPropertyOperationAtom("Members");
            case "AMPERSAND" -> new AmpersandQuotedPropertyOperationAtom("Key");
            default -> new FunctionOperationAtom("Abs");
        };
        DataType receiver = "-".equals(expected) ? DataType.NUMERIC : DataType.valueOf(expected);
        FunctionMetaDataR metaData = metaData(atom, param(receiver), param(DataType.STRING).asOptional());
        assertThat(metaData.callingObject()).isEqualTo("-".equals(expected) ? Optional.empty() : Optional.of(receiver));
    }

    // ---- 005 is a scalar required at position k -----------------------------------------------------------------

    static FunctionResolver multiResolver(FunctionParameterR... parameters) {
        return new AbstractMetaDataMultiResolver(List.of(metaData(new FunctionOperationAtom("S"), parameters))) {
            @Override
            protected FunctionDefinition createFunDef(Expression[] args, FunctionMetaData functionMetaData,
                    FunctionMetaData fmdTarget) {
                return new Probe(fmdTarget, 0);
            }
        };
    }

    @ParameterizedTest(name = "{0} at {1}")
    @CsvSource(delimiter = ';', value = {
            "SET, NUMERIC                     ; 0 ; false",
            "SET, NUMERIC                     ; 1 ; true",
            "optional NUMERIC, SET            ; 0 ; false",
            "optional NUMERIC, SET            ; 1 ; false",
            "optional NUMERIC, SET, NUMERIC   ; 2 ; true",
            "NUMERIC, NUMERIC                 ; 0 ; true" })
    void aScalarIsRequiredExactlyWhereNoOverloadAllowsASet(String parameters, int position, boolean scalarRequired) {
        FunctionParameterR[] params = Arrays.stream(parameters.split(",")).map(String::trim).map(p -> {
            boolean optional = p.startsWith("optional ");
            FunctionParameterR parameter = param(DataType.valueOf(optional ? p.substring("optional ".length()) : p));
            return optional ? parameter.asOptional() : parameter;
        }).toArray(FunctionParameterR[]::new);
        assertThat(multiResolver(params).requiresScalarExpressionOnArgument(position)).isEqualTo(scalarRequired);
    }

    // ---- 006 building and asking a resolver ---------------------------------------------------------------------

    @Test
    void aResolverRefusesMixedOperatorsAndAnEmptyListWithAMessage() {
        Throwable mixed = catchThrowable(() -> new AbstractMetaDataMultiResolver(List.of(
                metaData(new FunctionOperationAtom("A"), param(DataType.NUMERIC)),
                metaData(new FunctionOperationAtom("B"), param(DataType.NUMERIC)))) {
            @Override
            protected FunctionDefinition createFunDef(Expression[] args, FunctionMetaData m, FunctionMetaData t) {
                return null;
            }
        });
        assertThat(mixed).hasMessageContaining("must have same OperationAtom");

        Throwable empty = catchThrowable(() -> new AbstractMetaDataMultiResolver(List.of()) {
            @Override
            protected FunctionDefinition createFunDef(Expression[] args, FunctionMetaData m, FunctionMetaData t) {
                return null;
            }
        });
        assertThat(empty).as("an empty list").isNotNull().isNotInstanceOf(NoSuchElementException.class);
        assertThat(empty.getMessage()).isNotBlank();
    }

    @Test
    void anOverloadWithoutDefinitionLetsTheNextOneTry() {
        try (World world = shop()) {
            FunctionOperationAtom atom = new FunctionOperationAtom("Twice");
            FunctionMetaData first = new FunctionMetaDataR(atom, "first", DataType.NUMERIC, new FunctionParameterR[] { param(DataType.NUMERIC) });
            FunctionMetaData second = new FunctionMetaDataR(atom, "second", DataType.NUMERIC, new FunctionParameterR[] { param(DataType.NUMERIC) });
            FunctionResolver resolver = new AbstractMetaDataMultiResolver(List.of(first, second)) {
                @Override
                protected FunctionDefinition createFunDef(Expression[] args, FunctionMetaData m, FunctionMetaData t) {
                    return m == first ? null : new Probe(t, 2);
                }
            };
            FunctionResolutionResult result = resolver.resolve(new Expression[] { num(1) }, validator(world)).orElseThrow();
            assertThat(result.matchedMetaData()).isSameAs(second);
        }
    }

    @Test
    void aResolverWhoseExpressionCheckFailsHasNoMatch() {
        try (World world = shop()) {
            Probe probe = probe("Checked", 1, param(DataType.NUMERIC));
            FunctionResolver refusing = new ParametersCheckingFunctionDefinitionResolver(probe) {
                @Override
                protected boolean checkExpressions(Expression[] expressions) {
                    return false;
                }
            };
            assertThat(refusing.resolve(new Expression[] { num(1) }, validator(world))).isEmpty();
            assertThat(resolverOf(probe).resolve(new Expression[] { num(1) }, validator(world))).isPresent();
        }
    }

    @Test
    void aResolverWithoutOverridesHasNoWordsNoMetadataAndStaysResolvable() {
        FunctionOperationAtom atom = new FunctionOperationAtom("Bare");
        FunctionResolver bare = new FunctionResolver() {
            @Override
            public OperationAtom getFunctionAtom() {
                return atom;
            }

            @Override
            public Optional<FunctionResolutionResult> resolve(Expression[] args, Validator validator) {
                return Optional.empty();
            }

            @Override
            public boolean requiresScalarExpressionOnArgument(int positionOfArgument) {
                return true;
            }
        };
        assertThat(bare.getReservedWords()).isEmpty();
        assertThat(bare.getRepresentativeFunctionMetaDatas()).isEmpty();
        FunctionServiceImpl service = new FunctionServiceImpl();
        service.addResolver(bare);
        assertThat(service.getFunctionMetaDatas()).extracting(m -> m.operationAtom().name()).doesNotContain("Bare");
        assertThat(service.getResolvers(atom)).containsExactly(bare);
    }

    @Test
    void aMatchOfAHandWrittenResolverCarriesItsBindings() {
        try (World world = shop()) {
            FunctionResolutionResult result = new CoalesceEmptyResolver()
                    .resolve(new Expression[] { num(1), num(2) }, validator(world)).orElseThrow();
            assertThat(result.bindings()).as("CoalesceEmpty(1, 2)").extracting(ArgumentBinding::argumentIndex).containsExactly(0, 1);
        }
    }
}
