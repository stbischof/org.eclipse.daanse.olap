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
package org.eclipse.daanse.olap.query.base;

import static org.assertj.core.api.Assertions.assertThat;
import static org.eclipse.daanse.olap.query.base.MdxStatements.id;
import static org.eclipse.daanse.olap.query.base.MdxStatements.number;
import static org.eclipse.daanse.olap.query.base.MdxStatements.ordinal;
import static org.eclipse.daanse.olap.query.base.MdxStatements.quoted;

import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

import org.eclipse.daanse.mdx.model.api.expression.MdxExpression;
import org.eclipse.daanse.mdx.model.api.expression.operation.AmpersandQuotedPropertyOperationAtom;
import org.eclipse.daanse.mdx.model.api.expression.operation.BracesOperationAtom;
import org.eclipse.daanse.mdx.model.api.expression.operation.CaseOperationAtom;
import org.eclipse.daanse.mdx.model.api.expression.operation.CastOperationAtom;
import org.eclipse.daanse.mdx.model.api.expression.operation.EmptyOperationAtom;
import org.eclipse.daanse.mdx.model.api.expression.operation.FunctionOperationAtom;
import org.eclipse.daanse.mdx.model.api.expression.operation.InfixOperationAtom;
import org.eclipse.daanse.mdx.model.api.expression.operation.InternalOperationAtom;
import org.eclipse.daanse.mdx.model.api.expression.operation.MethodOperationAtom;
import org.eclipse.daanse.mdx.model.api.expression.operation.OperationAtom;
import org.eclipse.daanse.mdx.model.api.expression.operation.ParenthesesOperationAtom;
import org.eclipse.daanse.mdx.model.api.expression.operation.PlainPropertyOperationAtom;
import org.eclipse.daanse.mdx.model.api.expression.operation.PostfixOperationAtom;
import org.eclipse.daanse.mdx.model.api.expression.operation.PrefixOperationAtom;
import org.eclipse.daanse.mdx.model.api.expression.operation.QuotedPropertyOperationAtom;
import org.eclipse.daanse.olap.api.query.component.CellProperty;
import org.eclipse.daanse.olap.api.query.component.Expression;
import org.eclipse.daanse.olap.api.query.component.Formula;
import org.eclipse.daanse.olap.api.query.component.QueryAxis;
import org.eclipse.daanse.olap.api.query.component.Subcube;
import org.eclipse.daanse.olap.api.query.component.UnresolvedFunCall;
import org.eclipse.daanse.olap.common.Util;
import org.eclipse.daanse.olap.query.component.QueryAxisImpl;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/** The clauses of a SELECT become the parts of a query tree, each in the order the statement writes them. */
class SelectConversionTest {

    @Nested
    class WhenTheStatementNamesItsAxes {

        @Test
        void everyAxisKeepsItsPlaceItsNonEmptyFlagAndItsDimensionProperties() {
            List<QueryAxis> axes = MdxToQueryConverter.convertQueryAxisList(new MdxStatements.Axes(List.of(
                    new MdxStatements.AxisClause(false, id("Measures", "Amount"), ordinal(0), null),
                    new MdxStatements.AxisClause(true, id("Store", "Store"), ordinal(1),
                            new MdxStatements.DimensionProperties(List.of(id("MEMBER_CAPTION")))))));

            assertThat(axes).hasSize(2);
            assertThat(axes.get(0).getAxisOrdinal().name()).isEqualTo("COLUMNS");
            assertThat(axes.get(0).isNonEmpty()).isFalse();
            assertThat(Util.unparse(axes.get(0).getSet())).isEqualTo("[Measures].[Amount]");
            assertThat(axes.get(1).getAxisOrdinal().name()).isEqualTo("ROWS");
            assertThat(axes.get(1).isNonEmpty()).isTrue();
            assertThat(((QueryAxisImpl) axes.get(1)).getDimensionProperties()).hasSize(1);
            assertThat(((QueryAxisImpl) axes.get(1)).getDimensionProperties()[0])
                    .hasToString("[MEMBER_CAPTION]");
        }
    }

    @Nested
    class WhenTheStatementNamesNoAxis {

        @Test
        void theAxisListIsEmptyWhetherTheStatementSaysNothingOrAnAsterisk() {
            assertThat(MdxToQueryConverter.convertQueryAxisList(new MdxStatements.NoAxes())).isEmpty();
            assertThat(MdxToQueryConverter.convertQueryAxisList(new MdxStatements.Asterisk())).isEmpty();
        }
    }

    @Nested
    class WhenTheStatementHasAWhereClause {

        @Test
        void itBecomesTheSlicerAxisAndWithoutItThereIsNone() {
            QueryAxis slicer = MdxToQueryConverter.convertQueryAxis(
                    Optional.of(new MdxStatements.Slicer(id("Time", "2024"))));

            assertThat(slicer.getAxisOrdinal().name()).isEqualTo("SLICER");
            assertThat(slicer.isNonEmpty()).isFalse();
            assertThat(Util.unparse(slicer.getSet())).isEqualTo("[Time].[2024]");
            assertThat(MdxToQueryConverter.convertQueryAxis(Optional.empty())).isNull();
        }
    }

    @Nested
    class WhenTheStatementDefinesMembersAndSets {

        @Test
        void theFormulasFollowTheOrderOfTheTextAndCarryTheirProperties() {
            List<Formula> formulas = MdxToQueryConverter.convertFormulaList(List.of(
                    new MdxStatements.MemberBody(id("Measures", "Doubled"), number(42),
                            List.of(new MdxStatements.MemberProperty(quoted("FORMAT_STRING"),
                                    new MdxStatements.Text("#,##0.00")))),
                    new MdxStatements.SetBody(id("Cities"), id("Store", "Store"))));

            assertThat(formulas).hasSize(2);
            assertThat(formulas.get(0).isMember()).isTrue();
            assertThat(formulas.get(0).getIdentifier()).hasToString("[Measures].[Doubled]");
            assertThat(Util.unparse(formulas.get(0).getExp())).isEqualTo("42");
            assertThat(formulas.get(0).getPemberProperties()).hasSize(1);
            assertThat(formulas.get(0).getPemberProperties()[0].getName()).isEqualTo("FORMAT_STRING");
            assertThat(formulas.get(1).isMember()).isFalse();
            assertThat(formulas.get(1).getIdentifier()).hasToString("[Cities]");
        }
    }

    @Nested
    class WhenTheStatementAsksForCellProperties {

        @Test
        void everyPropertyBecomesOneOfItsOwn() {
            List<CellProperty> properties = MdxToQueryConverter.convertParameterList(
                    Optional.of(new MdxStatements.CellProperties(List.of("VALUE", "FORMATTED_VALUE"), true)));

            assertThat(properties).hasSize(2);
            assertThat(properties.get(0).isNameEquals("VALUE")).isTrue();
            assertThat(properties.get(1).isNameEquals("FORMATTED_VALUE")).isTrue();
            assertThat(MdxToQueryConverter.convertParameterList(Optional.empty())).isEmpty();
        }
    }

    @Nested
    class WhenTheStatementNamesACube {

        @Test
        void theSubcubeCarriesThatName() {
            Subcube subcube = MdxToQueryConverter.convertCubeClause(
                    new MdxStatements.CubeName(quoted("Sales")));

            assertThat(subcube.getCubeName()).isEqualTo("Sales");
        }
    }

    @Nested
    class WhenAnExpressionIsAnOperatorOfAnyForm {

        static Stream<Arguments> itBecomesAnUnresolvedCallWithTheSameArguments() {
            return Stream.of(
                    Arguments.of("infix", new InfixOperationAtom("+"), 2),
                    Arguments.of("prefix", new PrefixOperationAtom("-"), 1),
                    Arguments.of("postfix", new PostfixOperationAtom("IS EMPTY"), 1),
                    Arguments.of("function", new FunctionOperationAtom("Sum"), 2),
                    Arguments.of("method", new MethodOperationAtom("Lead"), 2),
                    Arguments.of("plain property", new PlainPropertyOperationAtom("Name"), 1),
                    Arguments.of("quoted property", new QuotedPropertyOperationAtom("Name"), 1),
                    Arguments.of("ampersand quoted property", new AmpersandQuotedPropertyOperationAtom("Name"), 1),
                    Arguments.of("braces", new BracesOperationAtom(), 2),
                    Arguments.of("parentheses", new ParenthesesOperationAtom(), 2),
                    Arguments.of("internal", new InternalOperationAtom("$Cache"), 1),
                    Arguments.of("case", new CaseOperationAtom("_CaseTest"), 3),
                    Arguments.of("cast", new CastOperationAtom(), 2),
                    Arguments.of("empty", new EmptyOperationAtom(), 0));
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource
        void itBecomesAnUnresolvedCallWithTheSameArguments(String form, OperationAtom atom, int argumentCount) {
            List<MdxExpression> arguments = Stream.of("A", "B", "C").limit(argumentCount)
                    .map(name -> (MdxExpression) id(name)).toList();

            Expression converted = MdxToQueryConverter.getExpression(new MdxStatements.Call(atom, arguments));

            assertThat(converted).isInstanceOf(UnresolvedFunCall.class);
            UnresolvedFunCall call = (UnresolvedFunCall) converted;
            assertThat(call.getOperationAtom()).isEqualTo(atom);
            assertThat(call.getArgs()).hasSize(argumentCount);
            for (int i = 0; i < argumentCount; i++) {
                assertThat(Util.unparse(call.getArg(i))).isEqualTo("[" + "ABC".charAt(i) + "]");
            }
        }
    }
}
