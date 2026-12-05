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
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.on;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.eclipse.daanse.olap.aggregator.AbstractAggregator;
import org.eclipse.daanse.olap.api.Parameter;
import org.eclipse.daanse.olap.api.calc.Calc;
import org.eclipse.daanse.olap.api.calc.tuple.TupleList;
import org.eclipse.daanse.olap.api.connection.Connection;
import org.eclipse.daanse.olap.api.element.DrillThroughAction;
import org.eclipse.daanse.olap.api.evaluator.Evaluator;
import org.eclipse.daanse.olap.api.result.AllocationPolicy;
import org.eclipse.daanse.olap.api.result.Scenario;
import org.eclipse.daanse.olap.api.result.Cell;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.model.Access;
import org.eclipse.daanse.olap.metadata.model.AggregatorDef;
import org.eclipse.daanse.olap.metadata.model.CatalogDef;
import org.eclipse.daanse.olap.metadata.model.ElementInfo;
import org.eclipse.daanse.olap.metadata.model.Grants;
import org.eclipse.daanse.olap.metadata.model.RoleDef;
import org.eclipse.daanse.olap.metadata.model.ValueKind;
import org.eclipse.daanse.olap.provider.api.spi.CellQuery;
import org.eclipse.daanse.olap.provider.api.spi.CellSink;
import org.eclipse.daanse.olap.provider.api.spi.CellSource;
import org.eclipse.daanse.olap.provider.api.spi.DrillThroughSource;
import org.eclipse.daanse.olap.provider.api.spi.MeasureRef;
import org.eclipse.daanse.olap.provider.api.spi.MemberRef;
import org.eclipse.daanse.olap.provider.api.spi.QueryContext;
import org.eclipse.daanse.olap.provider.api.spi.WritebackSink;
import org.eclipse.daanse.olap.provider.memory.MemoryStore;
import org.eclipse.daanse.olap.testkit.result.MdxRun;
import org.eclipse.daanse.olap.testkit.result.QueryOutcome;
import org.junit.jupiter.api.Test;

class WorldTest {

    private static final String TOTAL = "SELECT {[Measures].[Amount]} ON 0 FROM [Sales]";
    private static final String GERMANY = TOTAL + " WHERE [Store].[DE]";

    @Test
    void theTreeShowsCubesHierarchiesMembersAndTheirValues() {
        try (World world = Shop.world()) {
            assertThat(world.tree()).isEqualTo("""
                    Shop
                    └── Sales
                        ├── [Store].[Store]
                        │   └── All Store  Amount=70
                        │       ├── DE  Amount=30
                        │       │   ├── Berlin  Amount=10
                        │       │   └── Jena  Amount=20
                        │       └── FR  Amount=40
                        │           └── Paris  Amount=40
                        └── [Measures]
                            ├── Amount
                            └── Double = ([Measures].[Amount] * 2)
                    """);
        }
    }

    @Test
    void aWorldWithoutDataHasOnlyTheAllMember() {
        try (World world = World.of(Shop.WITHOUT_ROLES)) {
            assertThat(world.tree()).contains("└── All Store\n").doesNotContain("Berlin");
            assertThatMdx(run(world.connection(), TOTAL)).cell(on("Measures", "Amount")).isEmpty();
        }
    }

    @Test
    void aSettingReachesTheEngineBeforeTheFirstQuery() {
        String unknownStore = "SELECT {[Store].[Nowhere]} ON 0 FROM [Sales]";
        try (World strict = Shop.world();
                World lenient = Shop.world().config("ignoreInvalidMembersDuringQuery", true)) {
            assertThatMdx(run(strict.connection(), unknownStore)).failed().withMessageContaining("[Store].[Nowhere]");
            assertThatMdx(run(lenient.connection(), unknownStore)).succeeded().columns().isEmpty();
        }
    }

    @Test
    void aConnectionWithARoleSeesWhatTheRoleSees() {
        try (World world = Shop.world()) {
            assertThatMdx(run(world.connection("Germany"), "SELECT {[Measures].[Amount]} ON 0,"
                    + " [Store].[Store].Members ON 1 FROM [Sales]")).rows().hasNames("All Store", "DE", "Berlin", "Jena");
            assertThatMdx(run(world.connection("Germany"), TOTAL)).cell(on("Measures", "Amount")).hasValue(30);
        }
    }

    @Test
    void aRoleMayComeFromAnAccessSource() {
        RoleDef france = new RoleDef("tenant-fr", Access.Catalog.NONE,
                List.of(new Grants.CubeGrant("Sales", Access.Cube.ALL, List.of(), List.of(new Grants.HierarchyGrant(
                        "[Store]", Access.Hierarchy.CUSTOM, null, null, Access.Rollup.PARTIAL,
                        List.of(new Grants.MemberGrant("[Store].[FR]", Access.Member.ALL)))))),
                List.of(), ElementInfo.DEFAULT);
        try (World world = Shop.world()
                .access(name -> name.equals("tenant-fr") ? Optional.of(france) : Optional.empty())) {
            assertThatMdx(run(world.connection("tenant-fr"), TOTAL)).cell(on("Measures", "Amount")).hasValue(40);
        }
    }

    /** Refuses a set, so the source has to deliver every cell. */
    private static final class Largest extends AbstractAggregator {

        Largest() {
            super("largest", false);
        }

        @Override
        public Object aggregate(Evaluator evaluator, TupleList members, Calc<?> exp) {
            throw new UnsupportedOperationException("largest over a set");
        }
    }

    @Test
    void anAggregatorOfTheWorldAggregatesItsMeasures() {
        CatalogDef catalog = Olap.catalog("Shop").cube("Sales", c -> c
                .dimension("Store", d -> d.hierarchy(h -> h.level("City")))
                .measure("Top", m -> m.aggregator(new AggregatorDef.Custom("largest")))).build();
        try (World world = World.of(catalog, store -> store.aggregator("largest",
                values -> values.stream().mapToDouble(v -> ((Number) v).doubleValue()).max().orElse(0))
                .fact("Sales").at("Store", "Berlin").value("Top", 3).add()
                .fact("Sales").at("Store", "Jena").value("Top", 5).add())
                .aggregator("largest", new Largest())) {
            assertThatMdx(run(world.connection(), "SELECT {[Measures].[Top]} ON 0 FROM [Sales]"))
                    .cell(on("Measures", "Top")).hasValue(5);
        }
    }

    @Test
    void theRowsBehindACellMayComeFromASourceOfTheirOwn() {
        DrillThroughSource ninetyNine = new DrillThroughSource() {
            @Override
            public Rows rows(CellQuery cell, List<String> returns, int maxRows, QueryContext context) {
                throw new UnsupportedOperationException();
            }

            @Override
            public long count(CellQuery cell, QueryContext context) {
                return 99;
            }
        };
        try (World world = Shop.world().drillThrough(ninetyNine)) {
            assertThat(cell(world.connection(), GERMANY).getDrillThroughCount()).isEqualTo(99);
        }
    }

    @Test
    void writtenValuesMayGoToASinkOfTheirOwn() {
        List<Object> written = new ArrayList<>();
        WritebackSink sink = new WritebackSink() {
            @Override
            public void write(List<MemberRef> coordinate, MeasureRef measure, Object value, QueryContext context) {
                written.add(value);
            }

            @Override
            public void commit() {
            }

            @Override
            public void rollback() {
            }
        };
        try (World world = Shop.world().writeback(sink)) {
            Connection connection = world.connection();
            Scenario stand = connection.createScenario();
            connection.setScenario(stand);

            cell(connection, TOTAL + " WHERE [Store].[DE].[Berlin]").setValue(stand, 12,
                    AllocationPolicy.EQUAL_ALLOCATION);

            assertThat(written).as("a value tried out reaches nobody: it lives in the stand").isEmpty();

            stand.makePermanent("someone");

            assertThat(written).as("making the stand permanent is what the sink learns about").isNotEmpty();
        }
    }

    private static QueryOutcome run(Connection connection, String mdx) {
        return MdxRun.on(connection).mdx(mdx).execute();
    }

    /** The one cell of a query, for what a cell does rather than what it holds: drill-through, write-back. */
    private static Cell cell(Connection connection, String mdx) {
        return MdxRun.on(connection).mdx(mdx).onlyCell();
    }

    /** Passes the cells of the store on and counts what it was asked. */
    private static final class Counting implements CellSource {

        private final CellSource cells;
        private int fetches;

        Counting(CellSource cells) {
            this.cells = cells;
        }

        @Override
        public void fetch(CellQuery query, QueryContext context, CellSink sink) {
            fetches++;
            cells.fetch(query, context, sink);
        }
    }

    @Test
    void theWorldHandsBackWhatTheWrapperOfItsSourcesMade() {
        try (World world = Shop.world().cellsThrough(Counting::new)) {
            world.run(TOTAL);

            assertThat(world.cellSource(Counting.class).fetches).isEqualTo(1);
            assertThat(world.memberSource(MemoryStore.class)).isSameAs(world.store());
            assertThatIllegalStateException().isThrownBy(() -> world.cellSource(SlowCellSource.class))
                    .withMessageContaining("cellsThrough").withMessageContaining("Counting");
        }
    }

    @Test
    void theParametersOfTheCatalogAreReadAndSetThroughTheWorld() {
        try (World world = World.of(Olap.catalog("Shop")
                .parameter("Threshold", ValueKind.NUMERIC, "50", true)
                .parameter("Fixed", ValueKind.NUMERIC, "1", false)
                .cube("Sales", c -> c.dimension("Store", d -> d.hierarchy(h -> h.level("City")))
                        .measure("Amount"))
                .build())) {
            assertThat(world.parameters()).extracting(Parameter::getName).containsExactly("Threshold", "Fixed");
            assertThat(world.parameter("Threshold").getValue()).isNull();

            world.parameter("Threshold", 30);

            assertThat(world.parameter("Threshold").getValue()).isEqualTo(30);
            assertThatThrownBy(() -> world.parameter("Fixed", 1)).hasMessageContaining("Fixed");
            assertThatIllegalArgumentException().isThrownBy(() -> world.parameter("Nowhere"))
                    .withMessageContaining("[Threshold, Fixed]");
        }
    }

    @Test
    void theActionsOfTheCatalogBelongToTheCube() {
        try (World world = Shop.world()) {
            assertThat(world.cube("Sales").getDrillThroughActions()).extracting(DrillThroughAction::getName)
                    .containsExactly("Facts", "Cities");
            assertThat(world.cube(null).getDefaultDrillThroughAction().getName()).isEqualTo("Facts");
        }
    }

    @Test
    void aMemberIsFoundByItsMdxName() {
        try (World world = Shop.world()) {
            assertThat(world.member("[Store].[DE].[Berlin]").getUniqueName())
                    .isEqualTo("[Store].[Store].[DE].[Berlin]");
            assertThat(world.member("[Measures].[Double]").isCalculated()).isTrue();
            assertThatIllegalArgumentException().isThrownBy(() -> world.cube("Returns")).withMessageContaining(
                    "[Sales]");
        }
    }

    @Test
    void aFreshWorldHasTheSameDescriptionAndAStoreOfItsOwn() {
        World world = Shop.world().config("ignoreInvalidMembersDuringQuery", true);
        try (World fresh = world.fresh()) {
            assertThat(fresh.store()).isNotSameAs(world.store());
            assertThat(fresh.context().getConfig().ignoreInvalidMembersDuringQuery()).isTrue();
            assertThatMdx(run(fresh.connection(), TOTAL)).cell(on("Measures", "Amount")).hasValue(70);
        } finally {
            world.close();
        }
    }

    @Test
    void optionsAreTakenOnlyBeforeTheStart() {
        try (World world = Shop.world()) {
            world.connection();
            assertThatIllegalStateException().isThrownBy(() -> world.config("resultLimit", 1))
                    .withMessageContaining("fresh()");
            assertThatIllegalStateException().isThrownBy(() -> world.maxCachedCells(10));
        }
    }

    @Test
    void aRunIsMeasuredAndSeesWhatItsRolesSee() {
        try (World world = Shop.world()) {
            QueryOutcome all = world.run(TOTAL);
            assertThat(all.succeeded()).isTrue();
            assertThat(all.duration()).isPositive();
            assertThatMdx(all).values(70);
            assertThatMdx(world.run(TOTAL, "Germany")).values(30);
            assertThatMdx(world.run("SELECT {[Store].[Nowhere]} ON 0 FROM [Sales]")).failed()
                    .withMessageContaining("Nowhere");
            assertThatThrownBy(() -> assertThatMdx(world.run(TOTAL)).values(71)).hasMessageContaining("71");
        }
    }
}
