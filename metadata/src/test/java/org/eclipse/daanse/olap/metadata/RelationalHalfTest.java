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
 *   SmartCity Jena - initial
 */
package org.eclipse.daanse.olap.metadata;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Arrays;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;

import org.eclipse.daanse.olap.metadata.model.Access;
import org.eclipse.daanse.olap.metadata.model.AggregatorDef;
import org.eclipse.daanse.olap.metadata.model.CatalogDef;
import org.eclipse.daanse.olap.metadata.model.ExplicitHierarchyDef;
import org.eclipse.daanse.olap.metadata.model.Grants;
import org.eclipse.daanse.olap.metadata.builder.MeasureGroupBuilder;
import org.eclipse.daanse.olap.metadata.model.FactRow;
import org.eclipse.daanse.olap.metadata.model.MeasureGroupDef;
import org.eclipse.daanse.olap.metadata.model.PhysicalCubeDef;
import org.eclipse.daanse.olap.metadata.model.ValueKind;
import org.eclipse.daanse.olap.metadata.relational.AggregationExcludeDef;
import org.eclipse.daanse.olap.metadata.relational.AggregationTableDef;
import org.eclipse.daanse.olap.metadata.relational.ColumnDef;
import org.eclipse.daanse.olap.metadata.relational.DatabaseSchemaDef;
import org.eclipse.daanse.olap.metadata.relational.HierarchyRows;
import org.eclipse.daanse.olap.metadata.relational.InlineTableDef;
import org.eclipse.daanse.olap.metadata.relational.LevelColumns;
import org.eclipse.daanse.olap.metadata.relational.RelationalSource;
import org.eclipse.daanse.olap.metadata.relational.TableDef;
import org.eclipse.daanse.olap.metadata.relational.UsageJoin;
import org.eclipse.daanse.olap.metadata.relational.WritebackTableDef;
import org.junit.jupiter.api.Test;

/**
 * The relational half of the description: schema, tables and columns as identities built in one go, sources
 * as values that re-alias without copying, and the optional bindings an OLAP element carries.
 */
class RelationalHalfTest {

    private static final DatabaseSchemaDef SHOP = DatabaseSchemaDef.build("shop", s -> s
            .table("sales", t -> t.column("store_id", ValueKind.INTEGER).column("amount", ValueKind.NUMERIC))
            .table("store", t -> t.column("id", ValueKind.INTEGER).column("city", ValueKind.STRING)));

    @Test
    void aSchemaHoldsItsTablesAndATableItsColumnsAsIdentities() {
        TableDef sales = SHOP.table("SALES").orElseThrow();
        assertThat(sales.schema()).contains(SHOP);
        assertThat(sales.columnNamed("amount").table()).isSameAs(sales);
        assertThat(sales.columnNamed("Amount")).isSameAs(sales.columnNamed("amount"));
        assertThat(sales.toString()).isEqualTo("shop.sales");
        assertThatThrownBy(() -> sales.columnNamed("price")).hasMessageContaining("has no column price")
                .hasMessageContaining("store_id");
        assertThatThrownBy(() -> DatabaseSchemaDef.build("x", s -> s.table("t", t -> t.column("a", null))
                .table("T", t -> { }))).hasMessageContaining("already has a table T");
    }

    @Test
    void reAliasingASourceSharesItsTableAndAnUnchangedAliasIsTheSameValue() {
        TableDef sales = SHOP.table("sales").orElseThrow();
        RelationalSource.Table plain = RelationalSource.Table.of(sales);
        assertThat(plain.sqlAlias()).isEqualTo("sales");
        RelationalSource.Table aliased = plain.withAlias("s");
        assertThat(aliased.table()).isSameAs(sales);
        assertThat(aliased.sqlAlias()).isEqualTo("s");
        assertThat(aliased.withAlias("s")).isSameAs(aliased);
        RelationalSource.Join join = new RelationalSource.Join(
                new RelationalSource.Element(null, sales.columnNamed("store_id"), plain),
                new RelationalSource.Element("st", SHOP.table("store").orElseThrow().columnNamed("id"),
                        RelationalSource.Table.of(SHOP.table("store").orElseThrow())));
        assertThat(join.withAlias("anything")).isSameAs(join);
        assertThat(join.right().sqlAlias()).isEqualTo("st");
    }

    @Test
    void anInlineTableHoldsAValueForEveryColumnOfEachRow() {
        TableDef colours = TableDef.build("colour", t -> t.column("id", ValueKind.INTEGER).column("name", ValueKind.STRING));
        assertThat(new InlineTableDef(colours, List.of(List.of(1, "red"), Arrays.asList(2, null))).rows())
                .hasSize(2);
        assertThatThrownBy(() -> new InlineTableDef(colours, List.of(List.of(1))))
                .hasMessageContaining("holds 1 values for 2 columns");
    }

    /**
     * A level keyed by several columns names a name column (Analysis Services: KeyColumns of more than one
     * column need a NameColumn), also below other levels: a month keyed by year and number under a fiscal
     * quarter whose key holds no calendar year.
     */
    @Test
    void aKeyOfSeveralColumnsNamesItsMembers() {
        TableDef sales = SHOP.table("sales").orElseThrow();
        TableDef store = SHOP.table("store").orElseThrow();
        LevelColumns twoKeys = new LevelColumns(List.of(store.columnNamed("city"), store.columnNamed("id")), null, null,
                null, List.of(), null);
        assertThatThrownBy(() -> Olap.catalog("Shop").cube("Sales", c -> c.facts(RelationalSource.Table.of(sales))
                .dimension("Store", d -> d.hierarchy(h -> h.rows(RelationalSource.Table.of(store), store.columnNamed("id"))
                        .level("City", l -> l.columns(twoKeys))))
                .join("Store", UsageJoin.by(sales.columnNamed("store_id"))).measure("Amount",
                        m -> m.column(sales.columnNamed("amount")))).build())
                .hasMessageContaining("level City: is keyed by several columns, but names no name column");
        LevelColumns named = new LevelColumns(List.of(store.columnNamed("city"), store.columnNamed("id")),
                store.columnNamed("city"), null, null, List.of(), null);
        assertThat(Olap.catalog("Shop").cube("Sales", c -> c.facts(RelationalSource.Table.of(sales))
                .dimension("Store", d -> d.hierarchy(h -> h.rows(RelationalSource.Table.of(store), store.columnNamed("id"))
                        .level("Id", l -> l.column(store.columnNamed("id"))).level("City", l -> l.columns(named))))
                .join("Store", UsageJoin.by(sales.columnNamed("store_id"))).measure("Amount",
                        m -> m.column(sales.columnNamed("amount")))).build().cubes()).hasSize(1);
        assertThatThrownBy(() -> new LevelColumns(List.of(), null, null, null, List.of(), null))
                .hasMessageContaining("keyed by one column at least");
    }

    /**
     * A dimension reached through another (a reference dimension) names an intermediate the group varies by with a
     * foreign key of its own, and a link column in the intermediate's rows.
     */
    @Test
    void aDimensionReachedThroughAnotherNamesItsWay() {
        TableDef sales = SHOP.table("sales").orElseThrow();
        TableDef store = SHOP.table("store").orElseThrow();
        assertThatThrownBy(() -> Olap.catalog("Shop").cube("Sales", c -> c
                .dimension("Store", d -> d.hierarchy(h -> h.rows(RelationalSource.Table.of(store),
                        store.columnNamed("id")).level("City", l -> l.column(store.columnNamed("city")))))
                .dimension("Town", d -> d.hierarchy(h -> h.rows(RelationalSource.Table.of(store),
                        store.columnNamed("id")).level("City", l -> l.column(store.columnNamed("city")))))
                .measureGroup("Sales", g -> g.facts(RelationalSource.Table.of(sales))
                        .dimensionBy("Store", sales.columnNamed("store_id"))
                        .dimensionThrough("Town", "Store", sales.columnNamed("amount")))
                .measure("Sales", "Amount", m -> m.column(sales.columnNamed("amount")))).build())
                .hasMessageContaining("measure group Sales / dimension Town: link column shop.sales.amount lies in none");
        assertThatThrownBy(() -> Olap.catalog("Shop").cube("Sales", c -> c
                .dimension("Store", d -> d.hierarchy(h -> h.rows(RelationalSource.Table.of(store),
                        store.columnNamed("id")).level("City", l -> l.column(store.columnNamed("city")))))
                .dimension("Town", d -> d.hierarchy(h -> h.rows(RelationalSource.Table.of(store),
                        store.columnNamed("id")).level("City", l -> l.column(store.columnNamed("city")))))
                .measureGroup("Sales", g -> g.facts(RelationalSource.Table.of(sales))
                        .dimensionThrough("Town", "Store", store.columnNamed("id")))
                .measure("Sales", "Amount", m -> m.column(sales.columnNamed("amount")))).build())
                .hasMessageContaining("dimension Town: is reached through Store, which the group does not vary by");
    }

    @Test
    void theValidatorNamesAColumnOutsideTheTablesItIsReadFrom() {
        TableDef sales = SHOP.table("sales").orElseThrow();
        TableDef store = SHOP.table("store").orElseThrow();
        assertThatThrownBy(() -> Olap.catalog("Shop").cube("Sales", c -> c.facts(RelationalSource.Table.of(sales))
                .dimension("Store", d -> d.hierarchy(h -> h.level("City", l -> l.column(store.columnNamed("city")))))
                .join("Store", UsageJoin.by(store.columnNamed("id")))
                .measure("Amount", m -> m.column(store.columnNamed("city")))).build())
                .hasMessageContaining("cube Sales / dimension Store / hierarchy Store / level City: key column shop.store.city"
                        + " lies in none of the tables it is read from ([shop.sales]): Table 'store' not found")
                .hasMessageContaining("dimension Store: foreign key shop.store.id lies in none")
                .hasMessageContaining("measure Amount: column shop.store.city lies in none");
        assertThatThrownBy(() -> Olap.catalog("Shop").cube("Sales", c -> c
                .dimension("Store", d -> d.hierarchy(h -> h.level("City", l -> l.column(store.columnNamed("city")))))
                .join("Store", UsageJoin.by(sales.columnNamed("store_id"))).measure("Amount")).build())
                .hasMessageContaining("joins by a foreign key, but the cube names no fact table")
                .hasMessageContaining("reads columns, but neither its hierarchy nor the cube names a table");
        // a source of SQL text is not checked: its columns are what the SQL says -- for the facts and for a hierarchy
        Olap.catalog("Shop").cube("Sales", c -> c.facts(RelationalSource.Table.of(sales))
                .dimension("Store", d -> d.hierarchy(h -> h.rows(new RelationalSource.SqlSelect("v", List.of()), null)
                        .level("City", l -> l.column(store.columnNamed("city")))))
                .measure("Amount", m -> m.column(sales.columnNamed("amount")))).build();
        Olap.catalog("Shop").cube("Sales", c -> c.facts(new RelationalSource.SqlSelect("f", List.of()))
                .dimension("Store", d -> d.hierarchy(h -> h.level("City", l -> l.column(store.columnNamed("city")))))
                .measure("Amount", m -> m.column(sales.columnNamed("amount")))).build();
    }

    /**
     * A cube over two fact tables: it names no facts of its own, each group names its table, and each group
     * reaches the dimensions it varies by from its own table -- by a foreign key of its own, or by the cube usage's
     * where that column lies in the group's table. A key in another table is named, and so is a group that reads the
     * cube's facts where the cube names none.
     */
    @Test
    void aGroupWithAFactTableOfItsOwnReachesItsDimensionsFromThatTable() {
        DatabaseSchemaDef trade = DatabaseSchemaDef.build("trade", s -> s
                .table("sales", t -> t.column("store_id", ValueKind.INTEGER).column("amount", ValueKind.NUMERIC))
                .table("stock", t -> t.column("shop_id", ValueKind.INTEGER).column("units", ValueKind.NUMERIC))
                .table("store", t -> t.column("id", ValueKind.INTEGER).column("city", ValueKind.STRING)));
        TableDef sales = trade.table("sales").orElseThrow();
        TableDef stock = trade.table("stock").orElseThrow();
        TableDef store = trade.table("store").orElseThrow();
        CatalogDef catalog = Olap.catalog("Trade").cube("Trade", c -> c
                .dimension("Store", d -> d.hierarchy(h -> h.rows(RelationalSource.Table.of(store), store.columnNamed("id"))
                        .level("City", l -> l.column(store.columnNamed("city")))))
                .join("Store", UsageJoin.by(sales.columnNamed("store_id")))
                .measureGroup("Sales", g -> g.facts(RelationalSource.Table.of(sales)))
                .measureGroup("Stock", g -> g.facts(RelationalSource.Table.of(stock))
                        .dimensionBy("Store", stock.columnNamed("shop_id")))
                .measure("Sales", "Amount", m -> m.column(sales.columnNamed("amount")))
                .measure("Stock", "Units", m -> m.column(stock.columnNamed("units")))).build();
        PhysicalCubeDef cube = (PhysicalCubeDef) catalog.cube("Trade").orElseThrow();
        assertThat(cube.facts()).isEmpty();
        assertThat(cube.measureGroups()).allMatch(MeasureGroupDef::hasFactsOfItsOwn);
        assertThat(cube.measureGroups().get(1).joinOf("Store")).get()
                .extracting(UsageJoin::foreignKey).isSameAs(stock.columnNamed("shop_id"));
        assertThat(cube.measureGroups().get(0).joinOf("Store")).isEmpty();

        // the Stock group reaching Store by the cube usage's key, which lies in the sales table
        assertThatThrownBy(() -> Olap.catalog("Trade").cube("Trade", c -> c
                .dimension("Store", d -> d.hierarchy(h -> h.rows(RelationalSource.Table.of(store), store.columnNamed("id"))
                        .level("City", l -> l.column(store.columnNamed("city")))))
                .join("Store", UsageJoin.by(sales.columnNamed("store_id")))
                .measureGroup("Sales", g -> g.facts(RelationalSource.Table.of(sales)))
                .measureGroup("Stock", g -> g.facts(RelationalSource.Table.of(stock)))
                .measure("Sales", "Amount", m -> m.column(sales.columnNamed("amount")))
                .measure("Stock", "Units", m -> m.column(stock.columnNamed("units")))).build())
                .hasMessageContaining("cube Trade / measure group Stock / dimension Store: foreign key trade.sales.store_id"
                        + " lies in none of the tables it is read from ([trade.stock])")
                .satisfies(e -> assertThat(e.getMessage()).doesNotContain("measure group Sales"));
        // a group that reads the cube's facts where the cube names none
        assertThatThrownBy(() -> Olap.catalog("Trade").cube("Trade", c -> c
                .dimension("Store", d -> d.hierarchy(h -> h.rows(RelationalSource.Table.of(store), store.columnNamed("id"))
                        .level("City", l -> l.column(store.columnNamed("city")))))
                .join("Store", UsageJoin.by(sales.columnNamed("store_id")))
                .measureGroup("Stock", g -> g.facts(RelationalSource.Table.of(stock))
                        .dimensionBy("Store", stock.columnNamed("shop_id")))
                .measure("Sales", "Amount", m -> m.column(sales.columnNamed("amount")))
                .measure("Stock", "Units", m -> m.column(stock.columnNamed("units")))).build())
                .hasMessageContaining("dimension Store: joins by a foreign key, but the cube names no fact table");
    }

    /**
     * A dimension in the fact table of a group (in Analysis Services a degenerate measure group dimension):
     * its rows are the group's facts and it needs no join. Only groups over that table vary by it, or a group that
     * names foreign keys of its own into those rows; a group over another table that does neither is named.
     */
    @Test
    void aDimensionInTheFactTableOfAGroupIsVariedByThatGroupOnly() {
        DatabaseSchemaDef trade = DatabaseSchemaDef.build("trade", s -> s
                .table("sales", t -> t.column("order_no", ValueKind.STRING).column("amount", ValueKind.NUMERIC))
                .table("stock", t -> t.column("units", ValueKind.NUMERIC).column("order_no", ValueKind.STRING)));
        TableDef sales = trade.table("sales").orElseThrow();
        TableDef stock = trade.table("stock").orElseThrow();
        Consumer<MeasureGroupBuilder> stockGroup =
                g -> g.facts(RelationalSource.Table.of(stock));
        Function<Consumer<MeasureGroupBuilder>,
                CatalogDef> catalog = stockTraits -> Olap.catalog("Trade").cube("Trade", c -> c
                        .dimension("Order", d -> d.hierarchy(h -> h.rows(RelationalSource.Table.of(sales), null)
                                .level("Order No", l -> l.column(sales.columnNamed("order_no")))))
                        .dimension("Kind", d -> d.hierarchy(h -> h.rows(RelationalSource.Table.of(stock), null)
                                .level("Kind", l -> l.column(stock.columnNamed("units")))))
                        .measureGroup("Sales", g -> g.facts(RelationalSource.Table.of(sales)).dimension("Order"))
                        .measureGroup("Stock", stockTraits)
                        .measure("Sales", "Amount", m -> m.column(sales.columnNamed("amount")))
                        .measure("Stock", "Units", m -> m.column(stock.columnNamed("units")))).build();

        catalog.apply(g -> g.facts(RelationalSource.Table.of(stock)).dimension("Kind"));
        assertThatThrownBy(() -> catalog.apply(stockGroup))
                .hasMessageContaining("cube Trade / measure group Stock / dimension Order: varies by a dimension that lies"
                        + " in the fact table of measure group Sales");
        // with a foreign key of its own into those rows (SSAS: a regular relationship to the fact dimension, as the
        // bridge of a many-to-many dimension has to the order lines) the other group varies by it
        catalog.apply(g -> g.facts(RelationalSource.Table.of(stock)).dimensionBy("Order", stock.columnNamed("order_no")));
    }

    /** A group names a set of facts of its own, and which of its rows it reads, for an art that is handed its facts. */
    @Test
    void aGroupNamesASetOfFactsOfItsOwn() {
        Predicate<FactRow> filter = row -> true;
        CatalogDef catalog = Olap.catalog("Trade").cube("Trade", c -> c
                .dimension("Store", d -> d.hierarchy(h -> h.level("City")))
                .measureGroup("Stock", g -> g.factSet("Inventory", filter)).measure("Stock", "Units", m -> { })
                .measure("Amount")).build();
        PhysicalCubeDef cube = (PhysicalCubeDef) catalog.cube("Trade").orElseThrow();
        var stockGroup = cube.measureGroups().stream().filter(g -> g.name().equals("Stock")).findFirst().orElseThrow();
        assertThat(stockGroup.hasFactsOfItsOwn()).isTrue();
        assertThat(stockGroup.factSet()).isEqualTo("Inventory");
        assertThat(stockGroup.factFilter()).isSameAs(filter);
        assertThat(cube.measureGroups().stream().filter(g -> g.name().equals("Trade")).findFirst().orElseThrow()
                .hasFactsOfItsOwn()).isFalse();
    }

    @Test
    void aggregationTablesAndTheWritebackTableHangOnTheFacts() {
        TableDef sales = SHOP.table("sales").orElseThrow();
        var noCount = new AggregationTableDef.ByName(sales, null,
                new AggregationTableDef.Columns(null, List.of(), List.of(),
                        List.of(), List.of(), List.of()));
        var writeback = new WritebackTableDef("sales_wb", null,
                List.of(new WritebackTableDef.Attribute("Shelf",
                        sales.columnNamed("store_id"))),
                List.of(new WritebackTableDef.Measure("Price",
                        sales.columnNamed("amount"), true)));
        assertThatThrownBy(() -> Olap.catalog("Shop").cube("Sales", c -> c.facts(RelationalSource.Table.of(sales))
                .aggregationTable(noCount).writeback(writeback).measure("Amount")).build())
                .hasMessageContaining("aggregation table shop.sales: has no fact count column")
                .hasMessageContaining("writes Shelf, which the cube does not use")
                .hasMessageContaining("writes Price, which is no measure of the cube");
        assertThatThrownBy(() -> Olap.catalog("Shop").cube("Sales", c -> c.writeback(writeback).measure("Amount"))
                .build()).hasMessageContaining("names aggregation tables or a writeback table, but no facts");
        PhysicalCubeDef cube = (PhysicalCubeDef) Olap.catalog("Shop").cube("Sales", c -> c
                .facts(RelationalSource.Table.of(sales)).aggregationExclude(
                        new AggregationExcludeDef(null, "agg_.*_old", true))
                .measure("Amount")).build().cubes().get(0);
        assertThat(cube.facts().orElseThrow().aggregationExcludes()).hasSize(1);
    }

    @Test
    void aRoleSaysWhatItMayReadOfSchemasTablesAndColumns() {
        TableDef sales = SHOP.table("sales").orElseThrow();
        CatalogDef catalog = Olap.catalog("Shop").schema(SHOP).cube("Sales", c -> c.measure("Amount"))
                .role("Clerk", r -> r.databaseSchema(SHOP, Access.Database.CUSTOM,
                        List.of(new Grants.TableGrant(sales,
                                Access.Database.CUSTOM,
                                List.of(new Grants.ColumnGrant(
                                        sales.columnNamed("amount"),
                                        Access.Database.NONE))))))
                .build();
        var grant = catalog.roles().get(0).databaseGrants().get(0);
        assertThat(grant.schema()).isSameAs(SHOP);
        assertThat(grant.tables().get(0).columns().get(0).column()).isSameAs(sales.columnNamed("amount"));
        assertThatThrownBy(() -> new Grants.ColumnGrant(sales.columnNamed("amount"),
                Access.Database.CUSTOM)).hasMessageContaining("CUSTOM says nothing");
    }

    @Test
    void theOlapElementsCarryTheirBindingsAndAnArtWithoutTablesCarriesNone() {
        TableDef sales = SHOP.table("sales").orElseThrow();
        TableDef store = SHOP.table("store").orElseThrow();
        CatalogDef catalog = Olap.catalog("Shop").schema(SHOP)
                .cube("Sales", c -> c.facts(RelationalSource.Table.of(sales))
                        .dimension("Store", d -> d.hierarchy(h -> h.rows(RelationalSource.Table.of(store),
                                store.columnNamed("id")).level("City", l -> l.columns(LevelColumns.of(
                                        store.columnNamed("city"), null, null, List.of(), null)))))
                        .join("Store", UsageJoin.by(sales.columnNamed("store_id")))
                        .measure("Amount", m -> m.column(sales.columnNamed("amount"))
                                .aggregator(AggregatorDef.Standard.SUM)))
                .build();
        assertThat(catalog.schemas()).containsExactly(SHOP);
        PhysicalCubeDef cube = (PhysicalCubeDef) catalog.cubes().get(0);
        assertThat(cube.facts().orElseThrow().source()).isEqualTo(RelationalSource.Table.of(sales));
        assertThat(cube.dimensions().get(0).join().foreignKeyColumn()).contains(sales.columnNamed("store_id"));
        ExplicitHierarchyDef geo = (ExplicitHierarchyDef) cube.dimensions().get(0).dimension().hierarchies().get(0);
        assertThat(geo.rows().orElseThrow().primaryKey()).isSameAs(store.columnNamed("id"));
        assertThat(geo.levels().get(0).columns().orElseThrow().firstKey()).isSameAs(store.columnNamed("city"));
        assertThat(cube.measures().get(0).column()).contains(sales.columnNamed("amount"));

        CatalogDef programmatic = Olap.catalog("Shop").cube("Sales", c -> c
                .dimension("Store", d -> d.hierarchy(h -> h.level("City"))).measure("Amount")).build();
        PhysicalCubeDef plain = (PhysicalCubeDef) programmatic.cubes().get(0);
        assertThat(plain.facts()).isEmpty();
        assertThat(plain.measures().get(0).column()).isEmpty();
        assertThat(plain.dimensions().get(0).join()).isNull();
        assertThat(programmatic.schemas()).isEmpty();
        assertThat(ColumnDef.field("Seq").table()).isNull();
    }

    /** A key of several columns: the first one, then the further ones in their order, on both sides of the join. */
    @Test
    void aJoinOverSeveralColumnsKeepsThemInOrder() {
        DatabaseSchemaDef dw = DatabaseSchemaDef.build(null, s -> s
                .table("lines", t -> t.column("line", ValueKind.INTEGER).column("number", ValueKind.STRING))
                .table("reasons", t -> t.column("line", ValueKind.INTEGER).column("number", ValueKind.STRING)));
        TableDef lines = dw.table("lines").orElseThrow();
        TableDef reasons = dw.table("reasons").orElseThrow();
        UsageJoin join = UsageJoin.by(reasons.columnNamed("line"), reasons.columnNamed("number"));
        HierarchyRows rows = new HierarchyRows(RelationalSource.Table.of(lines), lines.columnNamed("line"), null, null,
                List.of(lines.columnNamed("number")));
        assertThat(join.foreignKeys()).extracting(ColumnDef::name).containsExactly("line", "number");
        assertThat(rows.primaryKeys()).extracting(ColumnDef::name).containsExactly("line", "number");
        assertThat(UsageJoin.by(reasons.columnNamed("line")).furtherForeignKeys()).isEmpty();
    }
}
