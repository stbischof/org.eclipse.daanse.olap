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
package org.eclipse.daanse.olap.metadata;

import static org.assertj.core.api.Assertions.assertThat;
import static org.eclipse.daanse.olap.metadata.FindingAssert.assertThatModel;

import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import org.eclipse.daanse.olap.metadata.builder.CatalogBuilder;
import org.eclipse.daanse.olap.metadata.builder.PerspectiveBuilder;
import org.eclipse.daanse.olap.metadata.model.CatalogDef;
import org.eclipse.daanse.olap.metadata.model.PerspectiveDef;
import org.eclipse.daanse.olap.metadata.model.PerspectiveDimensionDef;
import org.eclipse.daanse.olap.metadata.model.PerspectiveMeasureGroupDef;
import org.junit.jupiter.api.Test;

/**
 * A perspective is described beside the cubes: a name under which a client sees part of one cube. It names its cube
 * and, of that cube, only what is there; naming nothing of a kind shows all of it, as in SSAS. The validator names
 * every name that is not there, with its path.
 */
class APerspectiveIsDescribedTest {

    private static final String BAD = "catalog Shop / perspective Bad";

    /** Sales: Geo with two hierarchies, the measure groups Sales and Plan, a calculated member, a set, a KPI, an action. */
    private static CatalogBuilder shop() {
        return Olap.catalog("Shop").cube("Sales", c -> c
                .dimension("Geo", d -> d.hierarchy(h -> h.level("City")).hierarchy("Region", h -> h.level("Region")))
                .measure("Amount").measure("Count")
                .measure("Plan", "Target", m -> {
                })
                .calculatedMember("Margin", "[Measures].[Amount] * 2")
                .namedSet("Top", "{[Geo].[Geo].[City].Members}")
                .kpi("Growth", k -> k.value("[Measures].[Amount]"))
                .drillThrough("Rows", false, "[Geo].[Geo].[City]"));
    }

    private static CatalogDef shopWith(String perspectiveName, Consumer<PerspectiveBuilder> perspective) {
        return shop().perspective(perspectiveName, perspective).build();
    }

    @Test
    void aPerspectiveIsBuiltWithWhatItShows() {
        CatalogDef catalog = shopWith("Direct", p -> p.cube("Sales").caption("Direct Sales").defaultMeasure("Amount")
                .dimension("Geo", d -> d.hierarchy("Region").defaultMember("Region", "[Geo].[Region].[North]"))
                .measureGroup("Sales", "Amount").calculatedMember("Margin").namedSet("Top").kpi("Growth")
                .action("Rows"));

        PerspectiveDef direct = catalog.perspective("Direct").orElseThrow();
        assertThat(direct.cube()).isEqualTo("Sales");
        assertThat(direct.info().caption().text()).isEqualTo("Direct Sales");
        assertThat(direct.defaultMeasure()).isEqualTo("Amount");
        assertThat(direct.dimensions()).containsExactly(
                new PerspectiveDimensionDef("Geo", List.of("Region"), Map.of("Region", "[Geo].[Region].[North]")));
        assertThat(direct.measureGroups()).containsExactly(new PerspectiveMeasureGroupDef("Sales", List.of("Amount")));
        assertThat(direct.calculatedMembers()).containsExactly("Margin");
        assertThat(direct.namedSets()).containsExactly("Top");
        assertThat(direct.kpis()).containsExactly("Growth");
        assertThat(direct.actions()).containsExactly("Rows");
        assertThat(catalog.perspectives()).containsExactly(direct);
    }

    @Test
    void aPerspectiveNamingNothingShowsAllOfItsCube() {
        CatalogDef catalog = shopWith("Everything", p -> p.cube("Sales"));

        PerspectiveDef everything = catalog.perspective("Everything").orElseThrow();
        assertThat(everything.dimensions()).isEmpty();
        assertThat(everything.measureGroups()).isEmpty();
        assertThat(everything.defaultMeasure()).as("the cube's").isNull();
        assertThatModel(catalog).isValid();
    }

    @Test
    void aPerspectiveNamesOnlyWhatItsCubeHas() {
        assertThatModel(() -> shopWith("Bad", p -> p.cube("Sales").defaultMeasure("Count")
                .dimension("Nope")
                .dimension("Geo", d -> d.hierarchy("Region").hierarchy("Nope").defaultMember("Geo", "[Geo].[Geo].[X]"))
                .measureGroup("Nope")
                .measureGroup("Sales", "Amount", "Target")
                .calculatedMember("Nope").namedSet("Nope").kpi("Nope").action("Nope")))
                .fails()
                .withProblem(DescriptionRules.M070, BAD + " / dimension Nope", "is not a dimension of cube Sales")
                .withProblem(DescriptionRules.M071, BAD + " / dimension Geo",
                        "shows hierarchy Nope, which dimension Geo does not have")
                .withProblem(DescriptionRules.M072, BAD + " / dimension Geo",
                        "gives a default member to hierarchy Geo, which the perspective does not show")
                .withProblem(DescriptionRules.M073, BAD + " / measure group Nope",
                        "is not a measure group of cube Sales")
                .withProblem(DescriptionRules.M074, BAD + " / measure group Sales",
                        "shows measure Target, which is not a measure of the group")
                .withProblem(DescriptionRules.M075, BAD,
                        "shows calculated member Nope, which is not a calculated member of cube Sales")
                .withProblem(DescriptionRules.M075, BAD, "shows named set Nope, which is not a named set of cube Sales")
                .withProblem(DescriptionRules.M075, BAD, "shows KPI Nope, which is not a KPI of cube Sales")
                .withProblem(DescriptionRules.M075, BAD, "shows action Nope, which is not a action of cube Sales")
                .withProblem(DescriptionRules.M076, BAD,
                        "defaults to measure Count, which the perspective does not show")
                .withProblemCount(10);
    }

    @Test
    void aPerspectiveDefaultsToAMeasureItShows() {
        assertThatModel(shopWith("Margins", p -> p.cube("Sales").defaultMeasure("Margin"))).as("a calculated one")
                .isValid();
        assertThatModel(shopWith("Plan", p -> p.cube("Sales").defaultMeasure("Target").measureGroup("Plan")))
                .as("one of a group shown with all its measures").isValid();
        assertThatModel(() -> shopWith("Bad", p -> p.cube("Sales").defaultMeasure("Margin").calculatedMember("Nope")))
                .fails().withProblem(DescriptionRules.M076, BAD,
                        "defaults to measure Margin, which the perspective does not show");
    }

    @Test
    void aPerspectiveShowsACubeOfTheCatalogUnderANameNoCubeHas() {
        assertThatModel(() -> shop()
                .perspective("Sales", p -> p.cube("Sales"))
                .perspective("Ghost", p -> p.cube("Nope"))
                .perspective("Twice", p -> p.cube("Sales"))
                .perspective("twice", p -> p.cube("Sales"))
                .build())
                .fails()
                .withProblem(DescriptionRules.M030, "catalog Shop / perspective Sales",
                        "has the name of a cube of the catalog; a client queries both by name")
                .withProblem(DescriptionRules.M069, "catalog Shop / perspective Ghost",
                        "shows cube Nope, which is not a cube of the catalog")
                .withProblem(DescriptionRules.M022, "catalog Shop", "has more than one perspective named twice")
                .withProblemCount(3);
    }

    /**
     * A cube that draws from others has the measure groups of its base cubes it takes measures from, named like them,
     * as the runtime folds it; a perspective of it names those.
     */
    @Test
    void aPerspectiveOfACubeThatDrawsFromOthersNamesTheGroupsOfItsBaseCubes() {
        CatalogBuilder both = Olap.catalog("Shop")
                .dimension("Geo", d -> d.hierarchy(h -> h.level("Country")))
                .cube("Sales", c -> c.dimension("Geo").measure("Amount"))
                .cube("Stock", c -> c.dimension("Geo").measure("OnHand"))
                .virtualCube("Both", v -> v.cube("Sales").cube("Stock").dimension("Geo").measure("Sales", "Amount")
                        .measure("Stock", "OnHand"));

        assertThatModel(both.perspective("Selling", p -> p.cube("Both").measureGroup("Sales", "Amount")).build())
                .isValid();
        assertThatModel(() -> Olap.catalog("Shop")
                .dimension("Geo", d -> d.hierarchy(h -> h.level("Country")))
                .cube("Sales", c -> c.dimension("Geo").measure("Amount"))
                .virtualCube("Both", v -> v.cube("Sales").dimension("Geo").measure("Sales", "Amount"))
                .perspective("Bad", p -> p.cube("Both").measureGroup("Stock"))
                .build())
                .fails().withProblem(DescriptionRules.M073, BAD + " / measure group Stock",
                        "is not a measure group of cube Both");
    }
}
