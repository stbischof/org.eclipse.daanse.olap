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
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.eclipse.daanse.olap.query.base.MdxStatements.bare;
import static org.eclipse.daanse.olap.query.base.MdxStatements.id;
import static org.eclipse.daanse.olap.query.base.MdxStatements.quoted;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.List;
import java.util.Optional;

import org.eclipse.daanse.mdx.model.api.SelectStatement;
import org.eclipse.daanse.olap.api.catalog.CatalogReader;
import org.eclipse.daanse.olap.api.element.OlapElement;
import org.eclipse.daanse.olap.api.execution.Statement;
import org.eclipse.daanse.olap.api.query.component.DrillThrough;
import org.eclipse.daanse.olap.api.query.component.Explain;
import org.eclipse.daanse.olap.api.query.component.Query;
import org.eclipse.daanse.olap.api.query.component.QueryComponent;
import org.eclipse.daanse.olap.api.query.component.Refresh;
import org.eclipse.daanse.olap.testkit.core.Fake;
import org.eclipse.daanse.olap.testkit.core.FakeCube;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/** EXPLAIN, REFRESH and DRILLTHROUGH each become their own component, with what the statement wrote in them. */
class StatementComponentsTest {

    private static final FakeCube CUBE = Fake.cube("Sales").measures("Amount", "Other").build();
    private static final MdxStatements.Select EMPTY_SELECT = new MdxStatements.Select(List.of(),
            new MdxStatements.NoAxes(), new MdxStatements.CubeName(quoted("Sales")), Optional.empty(),
            Optional.empty());

    /**
     * Answers the inner SELECT with a query whose catalog reader finds the measures of {@link #CUBE}, so that
     * the parts around the SELECT can be read without an engine behind them.
     */
    private static final class ProviderOverASingleCube extends QueryProviderImpl {

        private final Query query = mock(Query.class);

        ProviderOverASingleCube() {
            CatalogReader reader = mock(CatalogReader.class);
            when(query.getCatalogReader(anyBoolean())).thenReturn(reader);
            when(query.getCube()).thenReturn(CUBE);
            when(reader.lookupCompound(any(), anyList(), anyBoolean(), any()))
                    .thenAnswer(call -> named(call.getArgument(1, List.class).toString()));
        }

        private static OlapElement named(String segments) {
            return segments.contains("Amount") ? CUBE.measure("Amount") : CUBE.measure("Other");
        }

        @Override
        public Query createQuery(Statement statement, SelectStatement select, boolean strictValidation) {
            return query;
        }

        Query innerQuery() {
            return query;
        }
    }

    private static String written(QueryComponent component) {
        StringWriter buffer = new StringWriter();
        PrintWriter writer = new PrintWriter(buffer);
        component.unparse(writer);
        writer.flush();
        return buffer.toString();
    }

    @Nested
    class WhenTheStatementRefreshesACube {

        @Test
        void theCubeNameIsKeptAndWrittenBackInBracketsWhetherOrNotItCameInThem() {
            Refresh fromBrackets = new QueryProviderImpl().createRefresh(new MdxStatements.Refresh(quoted("Sales")));
            Refresh fromBare = new QueryProviderImpl().createRefresh(new MdxStatements.Refresh(bare("Sales")));

            assertThat(fromBrackets.getCubeName()).isEqualTo("Sales");
            assertThat(fromBrackets.getChildren()).containsExactly("Sales");
            assertThat(written(fromBrackets)).isEqualTo("REFRESH CUBE [Sales]");
            assertThat(fromBare.getCubeName()).isEqualTo(fromBrackets.getCubeName());
            assertThat(written(fromBare)).isEqualTo(written(fromBrackets));
        }
    }

    @Nested
    class WhenTheStatementExplainsAQuery {

        @Test
        void theInnerQueryBecomesTheOneChildOfTheExplain() {
            ProviderOverASingleCube provider = new ProviderOverASingleCube();

            Explain explain = provider.createExplain(null, new MdxStatements.Explain(EMPTY_SELECT), false);

            assertThat(explain.getChildren()).containsExactly(provider.innerQuery());
            assertThat(written(explain)).startsWith("EXPLAIN PLAN FOR ");
        }

        @Test
        @Disabled("Expected: an inner statement that is neither a SELECT nor a DRILLTHROUGH is refused with a"
                + " message that names what was given, whether or not assertions are switched on. Today the"
                + " refusal is an assert in org.eclipse.daanse.olap.query.component.ExplainImpl, so it throws"
                + " an AssertionError without a message under -ea and lets the statement pass without it.")
        void anInnerStatementOfAnotherKindIsRefusedWithAMessage() {
            assertThatThrownBy(() -> new QueryProviderImpl().createExplain(null,
                    new MdxStatements.Explain(new MdxStatements.Refresh(quoted("Sales"))), false))
                    .hasMessageContaining("REFRESH");
        }
    }

    @Nested
    class WhenTheStatementDrillsThroughAQuery {

        @Test
        void theRowBoundsAndTheReturnedColumnsAreKeptInOrder() {
            DrillThrough drillThrough = new ProviderOverASingleCube().createDrillThrough(null,
                    new MdxStatements.Drillthrough(Optional.of(2), Optional.of(1), EMPTY_SELECT,
                            List.of(new MdxStatements.Return(id("Measures", "Other")),
                                    new MdxStatements.Return(id("Measures", "Amount")))),
                    false);

            assertThat(drillThrough.getMaxRowCount()).isEqualTo(2);
            assertThat(drillThrough.getFirstRowOrdinal()).isEqualTo(1);
            assertThat(drillThrough.getReturnList()).extracting(OlapElement::getName)
                    .containsExactly("Other", "Amount");
        }

        @Test
        void boundsTheStatementLeavesOutAreZeroAndNoReturnClauseIsAnEmptyList() {
            DrillThrough drillThrough = new ProviderOverASingleCube().createDrillThrough(null,
                    new MdxStatements.Drillthrough(Optional.empty(), Optional.empty(), EMPTY_SELECT, null), false);

            assertThat(drillThrough.getMaxRowCount()).isZero();
            assertThat(drillThrough.getFirstRowOrdinal()).isZero();
            assertThat(drillThrough.getReturnList()).isEmpty();
        }
    }
}
