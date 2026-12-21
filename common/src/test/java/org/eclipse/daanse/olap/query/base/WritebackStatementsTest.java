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
import static org.eclipse.daanse.olap.query.base.MdxStatements.quoted;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.List;
import java.util.Optional;

import org.eclipse.daanse.mdx.model.api.MdxStatement;
import org.eclipse.daanse.mdx.model.api.TransactionKind;
import org.eclipse.daanse.mdx.model.api.expression.MdxExpression;
import org.eclipse.daanse.mdx.model.api.expression.operation.ParenthesesOperationAtom;
import org.eclipse.daanse.mdx.parser.api.MdxParserProvider;
import org.eclipse.daanse.mdx.model.api.select.Allocation;
import org.eclipse.daanse.olap.api.Command;
import org.eclipse.daanse.olap.api.Context;
import org.eclipse.daanse.olap.api.query.component.QueryComponent;
import org.eclipse.daanse.olap.api.query.component.TransactionCommand;
import org.eclipse.daanse.olap.api.query.component.Update;
import org.eclipse.daanse.olap.api.query.component.UpdateClause;
import org.eclipse.daanse.olap.common.Util;
import org.eclipse.daanse.olap.connection.ProbeConnection;
import org.eclipse.daanse.olap.query.component.UpdateImpl;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** What brackets a write-back: the transaction commands and the update of a cube, as they arrive from a text. */
class WritebackStatementsTest {

    private static QueryComponent readAsIfItWere(MdxStatement statement, String text) {
        MdxParserProvider parser = ProbeConnection.parserHandingOut(statement);
        Context<?> context = mock(Context.class);
        when(context.getMdxParserProvider()).thenReturn(parser);
        return new ProbeConnection(context, null, null).read(text);
    }

    private static String textOf(QueryComponent component) {
        StringWriter text = new StringWriter();
        try (PrintWriter writer = new PrintWriter(text)) {
            component.unparse(writer);
        }
        return text.toString();
    }

    private static MdxStatements.Update updateOf(Allocation allocation, Optional<MdxStatements.Compound> weight) {
        return new MdxStatements.Update(quoted("C"), List.of(new MdxStatements.SetValue(
                new MdxStatements.Call(new ParenthesesOperationAtom(), List.of(id("Measures", "M1"))),
                number(42), allocation, weight.map(MdxExpression.class::cast))));
    }

    @Nested
    class WhenAConnectionReadsATransactionStatement {

        @ParameterizedTest(name = "{0}")
        @CsvSource({ "BEGIN, BEGIN TRANSACTION", "COMMIT, COMMIT TRANSACTION", "ROLLBACK, ROLLBACK TRANSACTION" })
        void thePassingCommandComesOutOfTheConnection(String kind, String text) {
            QueryComponent component = readAsIfItWere(
                    new MdxStatements.Transaction(TransactionKind.valueOf(kind)), text);

            assertThat(component).isInstanceOf(TransactionCommand.class);
            assertThat(((TransactionCommand) component).getCommand()).isEqualTo(Command.valueOf(kind));
        }
    }

    @Nested
    class WhenAConnectionReadsAnUpdateOfACube {

        @Test
        void theCubeNameTheTupleTheValueAndTheKindOfSharingArriveTogether() {
            QueryComponent component = readAsIfItWere(
                    updateOf(Allocation.USE_EQUAL_ALLOCATION, Optional.empty()),
                    "UPDATE CUBE [C] SET ([Measures].[M1]) = 42 USE_EQUAL_ALLOCATION");

            assertThat(component).isInstanceOf(Update.class);
            Update update = (Update) component;
            assertThat(update.getCubeName()).isEqualTo("C");
            assertThat(update.getUpdateClauses()).hasSize(1);
            UpdateClause clause = update.getUpdateClauses().get(0);
            assertThat(clause.getTupleExp()).isNotNull();
            assertThat(Util.unparse(clause.getValueExp())).isEqualTo("42");
            assertThat(clause.getAllocation()).isEqualTo(Allocation.USE_EQUAL_ALLOCATION);
        }

        @Test
        void theStatementWritesItselfBackWithItsClausesAndAMaskedBracket() {
            Update update = (Update) readAsIfItWere(updateOf(Allocation.USE_EQUAL_INCREMENT, Optional.empty()),
                    "UPDATE CUBE [C] SET ([Measures].[M1]) = 42 USE_EQUAL_INCREMENT");
            String text = textOf(update);

            assertThat(text).startsWith("UPDATE CUBE [C] SET ").contains("[Measures].[M1]").contains(" = 42 ")
                    .endsWith("USE_EQUAL_INCREMENT");
            assertThat(textOf(new UpdateImpl("Sa]les", List.of())))
                    .isEqualTo("UPDATE CUBE [Sa]]les]");
        }
    }

    @Nested
    class WhenTheUpdateNamesNoWeight {

        @Test
        void theWeightStaysEmptyAndTheStatementStillArrives() {
            Update update = new QueryProviderImpl()
                    .createUpdate(updateOf(Allocation.USE_EQUAL_ALLOCATION, Optional.empty()));

            assertThat(update.getUpdateClauses().get(0).getWeight()).isNull();
        }
    }

    @Nested
    class WhenTheUpdateNamesAWeightAfterBy {

        @Test
        void thatWeightIsTakenOver() {
            Update update = new QueryProviderImpl().createUpdate(
                    updateOf(Allocation.USE_WEIGHTED_ALLOCATION, Optional.of(id("Measures", "M2"))));

            assertThat(update.getUpdateClauses().get(0).getAllocation())
                    .isEqualTo(Allocation.USE_WEIGHTED_ALLOCATION);
            assertThat(Util.unparse(update.getUpdateClauses().get(0).getWeight())).isEqualTo("[Measures].[M2]");
        }
    }

    @Nested
    class WhenTheStatementHasNoClauseAtAll {

        @Test
        void theUpdateCarriesAnEmptyListInsteadOfNothing() {
            Update update = new QueryProviderImpl()
                    .createUpdate(new MdxStatements.Update(quoted("C"), null));

            assertThat(update.getCubeName()).isEqualTo("C");
            assertThat(update.getUpdateClauses()).isEmpty();
        }
    }
}
