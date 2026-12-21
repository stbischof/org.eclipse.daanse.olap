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
 *   Stefan Bischof (bipolis.org) - initial
 */
package org.eclipse.daanse.olap.itests.provider.metadata;

import static org.assertj.core.api.Assertions.assertThat;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.on;

import java.util.ArrayList;
import java.util.List;
import org.eclipse.daanse.olap.aggregator.AbstractAggregator;
import org.eclipse.daanse.olap.api.calc.Calc;
import org.eclipse.daanse.olap.api.calc.tuple.TupleList;
import org.eclipse.daanse.olap.api.evaluator.Evaluator;
import org.eclipse.daanse.olap.api.result.NotLoaded;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.model.AggregatorDef;
import org.eclipse.daanse.olap.metadata.model.CatalogDef;
import org.eclipse.daanse.olap.metadata.model.ValueKind;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;

/** A measure over text gives text in every cell; a whole-number key wider than an int stays whole. */
class TextMeasuresAndWideKeysTest {

    @Test
    void aTextMeasureGivesTextAlsoAtTheAllMember() {
        CatalogDef catalog = Olap.catalog("Shop").cube("Sales", c -> c
                .dimension("H", d -> d.hierarchy(h -> h.level("Leaf")))
                .measure("Label", m -> m.kind(ValueKind.STRING).aggregator(AggregatorDef.Standard.MAX))).build();
        try (World world = World.of(catalog, store -> store
                .fact("Sales").at("H", "a").value("Label", "x").add()
                .fact("Sales").at("H", "b").value("Label", "y").add())) {
            // the leaves first: the total is then worked out of cells already known, the way that has to
            // cope with text
            var leaves = assertThatMdx(world.run("SELECT {[Measures].[Label]} ON 0, [H].[H].[Leaf].Members ON 1 FROM [Sales]"));
            leaves.cell(on("H", "a"), on("Measures", "Label")).hasValue("x").hasValueOfType(String.class);
            leaves.cell(on("H", "b"), on("Measures", "Label")).hasValue("y");
            assertThatMdx(world.run("SELECT {[Measures].[Label]} ON 0 FROM [Sales]"))
                    .cell(on("Measures", "Label")).hasValue("y").hasValueOfType(String.class);
            assertThat(world.member("[Measures].[Label]").getPropertyValue("DATATYPE")).isEqualTo("String");
        }
    }

    /** The engine's side of the list aggregation: the texts of the tuples, sorted and joined by commas. */
    private static final class ListOfTexts extends AbstractAggregator {
        ListOfTexts() {
            super("list", false);
        }

        @Override
        public Object aggregate(Evaluator evaluator,
                TupleList members,
                Calc<?> exp) {
            List<String> texts = new ArrayList<>();
            for (int i = 0; i < members.size(); i++) {
                evaluator.setContext(members.get(i));
                Object value = exp.evaluate(evaluator);
                if (value == NotLoaded.INSTANCE) {
                    return value;
                }
                if (value != null) {
                    texts.add(String.valueOf(value));
                }
            }
            return String.join(",", texts.stream().sorted().toList());
        }
    }

    /** A list aggregation over text facts gives text at the leaves and at the All member. */
    @Test
    void aListAggregationOverTextGivesTextAlsoAtTheAllMember() {
        CatalogDef catalog = Olap.catalog("Shop").cube("Sales", c -> c
                .dimension("H", d -> d.hierarchy(h -> h.allMember("All H").level("Leaf")))
                .measure("Names", m -> m.kind(ValueKind.STRING)
                        .aggregator(new AggregatorDef.Custom("list"))))
                .build();
        try (World world = World.of(catalog, store -> store
                .aggregator("list", values -> String.join(",", values.stream().map(String::valueOf).sorted().toList()))
                .fact("Sales").at("H", "a").value("Names", "x").add()
                .fact("Sales").at("H", "b").value("Names", "y").add()).aggregator("list", new ListOfTexts())) {
            var leaves = assertThatMdx(world.run("SELECT {[Measures].[Names]} ON 0, [H].[H].[Leaf].Members ON 1 FROM [Sales]"));
            leaves.cell(on("H", "a"), on("Measures", "Names")).hasValue("x").hasValueOfType(String.class);
            assertThatMdx(world.run("SELECT {[Measures].[Names]} ON 0 FROM [Sales]"))
                    .cell(on("Measures", "Names")).hasValue("x,y").hasValueOfType(String.class);
            assertThat(world.member("[Measures].[Names]").getPropertyValue("DATATYPE")).isEqualTo("String");
        }
    }

    @Test
    void aKeyWiderThanAnIntIsReadWhole() {
        CatalogDef catalog = Olap.catalog("Shop").cube("Sales", c -> c
                .dimension("K", d -> d.hierarchy(h -> h.noAllMember()
                        .level("Big", l -> l.keyKind(ValueKind.INTEGER)).level("Id")))
                .measure("Amount")).build();
        try (World world = World.of(catalog, store -> store
                .fact("Sales").at("K", 1234L, "i1").value("Amount", 1).add()
                .fact("Sales").at("K", 1234567890123L, "i2").value("Amount", 2).add())) {
            assertThatMdx(world.run("SELECT {[Measures].[Amount]} ON 0, [K].[K].[Big].Members ON 1 FROM [Sales]"))
                    .rows().hasNames("1234", "1234567890123");
            assertThatMdx(world.run("SELECT {[Measures].[Amount]} ON 0 FROM [Sales] WHERE [K].[K].[1234567890123]"))
                    .cell(on("Measures", "Amount")).hasValue(2);
            // a key names the level it belongs to: [K].[K].&[k] alone looks in the bottom level
            assertThatMdx(world.run("SELECT {[Measures].[Amount]} ON 0 FROM [Sales] WHERE [K].[K].[Big].&[1234567890123]"))
                    .cell(on("Measures", "Amount")).hasValue(2);
        }
    }
}
