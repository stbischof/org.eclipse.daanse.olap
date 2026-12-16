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
package org.eclipse.daanse.olap.xmla.connector.embedded.csdl;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Locale;
import java.util.Optional;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.model.AggregatorDef;
import org.eclipse.daanse.olap.testkit.world.World;
import org.eclipse.daanse.olap.xmla.connector.discover.csdl.CsdlEmitterImpl;
import org.eclipse.daanse.olap.xmla.connector.discover.csdl.CsdlRequest;
import org.eclipse.daanse.olap.xmla.connector.discover.csdl.CsdlVersion;
import org.eclipse.daanse.olap.xmla.connector.discover.csdl.LocalePolicy;
import org.eclipse.daanse.xmla.model.csdl.v2.bi.TDisplayFolder;
import org.eclipse.daanse.xmla.model.csdl.v2.bi.TMeasure;
import org.eclipse.daanse.xmla.model.csdl.v2.edm.TEntityProperty;
import org.eclipse.daanse.xmla.model.csdl.v2.edm.TEntityType;
import org.eclipse.daanse.xmla.model.csdl.v2.edm.TSchema;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * The measures of a cube in the document: one property each, and the indicators that hang on them.
 *
 * <pre>
 * Shop / Sales
 * ├── [Measures] Amount (sum, "#,##0.00", folders a\b;c) · Tally (count) · Quiet (hidden)
 * │              Twice = [Measures].[Amount] * 2
 * ├── [Grid].[Grid] Code
 * ├── KPI K1  value [Measures].[Amount], goal 100, status 0, trend 0
 * ├── KPI K2  value [Measures].[Amount], without a goal
 * └── set Codes = [Grid].[Grid].[Code].Members
 * </pre>
 */
class CsdlMeasureTest {

    private static World shop;

    @BeforeAll
    static void start() {
        shop = World.of(Olap.catalog("Shop")
                .cube("Sales", c -> c
                        .dimension("Grid", d -> d.hierarchy(h -> h.level("Code")))
                        .measure("Amount", m -> m.aggregator(AggregatorDef.Standard.SUM).formatString("#,##0.00")
                                .displayFolder("a\\b;c"))
                        .measure("Tally", m -> m.aggregator(AggregatorDef.Standard.COUNT))
                        .measure("Quiet", m -> m.hidden())
                        .calculatedMember("Twice", "[Measures].[Amount] * 2", m -> m.formatString("0"))
                        .namedSet("Codes", "[Grid].[Grid].[Code].Members")
                        .defaultMeasure("Tally")
                        .kpi("K1", k -> k.value("[Measures].[Amount]").goal("100").status("0").trend("0"))
                        .kpi("K2", k -> k.value("[Measures].[Amount]")))
                .build(), store -> store
                        .fact("Sales").at("Grid", "a").value("Amount", 10).value("Tally", 1).value("Quiet", 2).add());
    }

    @AfterAll
    static void stop() {
        shop.close();
    }

    private static TSchema emitted() {
        return new CsdlEmitterImpl().emit(shop.reader(),
                new CsdlRequest(CsdlVersion.V2_0, Optional.of("Sales"), new LocalePolicy.FromConnection(Locale.US)));
    }

    /** The table of the cube's one group, named as the cube: it holds the stored measures. */
    private static TEntityType measures(TSchema schema) {
        return entity(schema, "Sales");
    }

    private static TEntityType entity(TSchema schema, String name) {
        return schema.getEntityType().stream().filter(type -> name.equals(type.getName())).findFirst()
                .orElseThrow();
    }

    /** The properties of every table. */
    private static List<TEntityProperty> all(TSchema schema) {
        return schema.getEntityType().stream().flatMap(type -> type.getProperty().stream()).toList();
    }

    private static TEntityProperty property(TSchema schema, String name) {
        return all(schema).stream().filter(p -> name.equals(p.getName())).findFirst().orElseThrow();
    }

    @Test
    void everyStoredMeasureIsOnePropertyOfTheTableOfItsGroup() {
        assertThat(measures(emitted()).getProperty()).extracting(TEntityProperty::getName)
                .contains("Amount", "Tally", "Quiet");
    }

    @Test
    void aPropertyNamedOtherwiseThanItsMeasureSaysWhichMeasureItIs() {
        assertThat(((TMeasure) property(emitted(), "Amount").getBiMeasure()).getReferenceName())
                .isEqualTo("Amount");
    }

    /** As Analysis Services gives it: by a hidden companion the measure is formatted by, not as a fixed text. */
    @Test
    void theFormatOfAMeasureTravelsByItsCompanion() {
        TMeasure amount = (TMeasure) property(emitted(), "Amount").getBiMeasure();
        assertThat(amount.getFormatString()).as("no fixed format").isNull();
        assertThat(amount.getFormatBy().getPropertyRef()).extracting(ref -> ref.getName())
                .containsExactly("Amount_FormatString");
        TMeasure twice = (TMeasure) property(emitted(), "Twice").getBiMeasure();
        assertThat(twice.getFormatString()).as("no fixed format of a calculated measure").isNull();
        assertThat(twice.getFormatBy()).as("a calculated measure's companion").isNotNull();
    }

    @Test
    void aMeasureTheModelHidesIsMarkedHidden() {
        assertThat(((TMeasure) property(emitted(), "Quiet").getBiMeasure()).isHidden()).isTrue();
        assertThat(((TMeasure) property(emitted(), "Amount").getBiMeasure()).isHidden()).isFalse();
    }

    @Test
    void aFolderPathIsNestedAndTwoPathsBothPointAtTheirMeasure() {
        var folders = measures(emitted()).getBiEntityType().getDisplayFolders().getDisplayFolder();

        assertThat(folders).extracting(TDisplayFolder::getName).containsExactly("a", "c");
        assertThat(folders.get(0).getDisplayFolder()).extracting(TDisplayFolder::getName).containsExactly("b");
        assertThat(folders.get(0).getDisplayFolder().get(0).getPropertyRef()).extracting(ref -> ref.getName())
                .containsExactly("Amount");
        assertThat(folders.get(1).getPropertyRef()).extracting(ref -> ref.getName())
                .containsExactly("Amount");
    }

    @Test
    void aNamedSetIsNotAMeasureAndIsLeftOut() {
        assertThat(all(emitted())).extracting(TEntityProperty::getName).doesNotContain("Codes");
    }

    @Test
    void aCalculatedMeasureWithoutADeclaredTypeIsAnExactNumberOfUnknownKind() {
        // a calculated measure of no group is held by the table of the measures
        assertThat(entity(emitted(), "Measures").getProperty()).filteredOn(p -> "Twice".equals(p.getName()))
                .anySatisfy(twice -> {
                    assertThat(String.valueOf(twice.getType())).isEqualTo("Decimal");
                    assertThat(((TMeasure) twice.getBiMeasure()).getActualType()).isEqualTo("Variant");
                    assertThat(((TMeasure) twice.getBiMeasure()).isIsSimpleMeasure()).isFalse();
                });
    }

    @Test
    void exactlyOneIndicatorHangsInTheDocumentAndItHasAGoalAStatusAndATrend() {
        // the RowNumber key column carries a bi:Property, no bi:Measure: SSAS keys a group's table on it
        var carriers = all(emitted()).stream()
                .map(p -> (TMeasure) p.getBiMeasure()).filter(m -> m != null && m.getKpi() != null).toList();

        assertThat(carriers).hasSize(1);
        assertThat(carriers.get(0).getKpi().getKpiGoal()).isNotNull();
        assertThat(carriers.get(0).getKpi().getKpiStatus()).isNotNull();
        assertThat(carriers.get(0).getKpi().getKpiTrend()).isNotNull();
    }

    @Test
    void anIndicatorWithoutAChosenGraphicGetsTheOneEveryClientKnows() {
        var carrier = all(emitted()).stream().map(p -> (TMeasure) p.getBiMeasure())
                .filter(m -> m != null && m.getKpi() != null).findFirst().orElseThrow();

        assertThat(carrier.getKpi().getStatusGraphic()).isEqualTo("Three Circles Colored");
    }

    @Test
    void anIndicatorHangsOnThePropertyOfItsOwnMeasure() {
        TSchema schema = emitted();

        assertThat(((TMeasure) property(schema, "Amount").getBiMeasure()).getKpi().getStatusGraphic())
                .isEqualTo("Three Circles Colored");
        assertThat(all(schema)).extracting(TEntityProperty::getName).doesNotContain("v_K1_Value");
    }

    @Test
    void theMeasureTheCubeReadsByDefaultIsMarkedAsSuch() {
        assertThat(measures(emitted()).getBiEntityType().getDefaultMeasure().getMemberRef().getName())
                .isEqualTo("Tally");
    }

    @Test
    void aCountedMeasureIsAWholeNumber() {
        assertThat(String.valueOf(property(emitted(), "Tally").getType())).isEqualTo("Int64");
    }

    @Test
    void aCalculatedMeasureIsWrittenOnce() {
        assertThat(all(emitted())).extracting(TEntityProperty::getName).filteredOn("Twice"::equals).hasSize(1);
    }
}
