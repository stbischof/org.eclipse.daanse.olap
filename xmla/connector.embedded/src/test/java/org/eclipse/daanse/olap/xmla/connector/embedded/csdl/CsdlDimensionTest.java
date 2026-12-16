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

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

import org.eclipse.daanse.olap.api.catalog.CatalogReader;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.model.Access;
import org.eclipse.daanse.olap.metadata.model.ValueKind;
import org.eclipse.daanse.olap.testkit.world.World;
import org.eclipse.daanse.olap.xmla.connector.discover.csdl.CsdlEmitterImpl;
import org.eclipse.daanse.olap.xmla.connector.discover.csdl.CsdlRequest;
import org.eclipse.daanse.olap.xmla.connector.discover.csdl.CsdlVersion;
import org.eclipse.daanse.olap.xmla.connector.discover.csdl.LocalePolicy;
import org.eclipse.daanse.xmla.model.csdl.v2.bi.TAssociationSet;
import org.eclipse.daanse.xmla.model.csdl.v2.edm.EntitySetType;
import org.eclipse.daanse.xmla.model.csdl.v2.edm.TAssociation;
import org.eclipse.daanse.xmla.model.csdl.v2.edm.TDocumentation;
import org.eclipse.daanse.xmla.model.csdl.v2.edm.TEntityProperty;
import org.eclipse.daanse.xmla.model.csdl.v2.edm.TEntityType;
import org.eclipse.daanse.xmla.model.csdl.v2.edm.TMultiplicity;
import org.eclipse.daanse.xmla.model.csdl.v2.edm.TSchema;
import org.eclipse.daanse.xmla.model.csdl.v2.edm.TText;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * The dimensions of a cube in the document: one entity each, the hierarchies and levels on it, and
 * the relationship that ties it to the measures.
 *
 * <pre>
 * Shop / Sales
 * ├── [Measures]        Amount
 * ├── [Alpha].[Alpha]   Country (property Size) &gt; City   caption "First", two lines of description
 * ├── [Beta].[Beta]     Code   hidden
 * ├── [Clock].[Clock]   Year   a dimension of time
 * └── role Narrow hides [Beta]
 * </pre>
 */
class CsdlDimensionTest {

    private static final String TWO_LINES = "the first line\nand the rest of it";

    private static World shop;

    @BeforeAll
    static void start() {
        shop = World.of(Olap.catalog("Shop")
                .cube("Sales", c -> c
                        .dimension("Alpha", d -> d.caption("First").description(TWO_LINES)
                                .hierarchy(h -> h.level("Country", l -> l.property("Size", ValueKind.STRING))
                                        .level("City")))
                        .dimension("Beta", d -> d.hidden().hierarchy(h -> h.level("Code")))
                        .dimension("Clock", d -> d.time().hierarchy(h -> h.level("Year")))
                        .measure("Amount"))
                .role("Narrow", r -> r.catalog(Access.Catalog.ALL).cube("Sales", Access.Cube.ALL,
                        g -> g.dimension("Beta", Access.Cube.NONE)))
                .build(), store -> store
                        .fact("Sales").at("Alpha", "DE", "Jena").at("Beta", "b").at("Clock", "2024")
                        .value("Amount", 10).add());
    }

    @AfterAll
    static void stop() {
        shop.close();
    }

    private static TSchema emitted(CatalogReader reader) {
        return new CsdlEmitterImpl().emit(reader,
                new CsdlRequest(CsdlVersion.V2_0, Optional.of("Sales"), new LocalePolicy.FromConnection(Locale.US)));
    }

    private static TSchema emitted() {
        return emitted(shop.reader());
    }

    private static EntitySetType entitySet(TSchema schema, String name) {
        return schema.getEntityContainer().get(0).getEntitySet().stream().filter(set -> name.equals(set.getName()))
                .findFirst().orElseThrow();
    }

    private static TEntityType entityType(TSchema schema, String name) {
        return schema.getEntityType().stream().filter(type -> name.equals(type.getName())).findFirst().orElseThrow();
    }

    @Test
    void everyDimensionIsOneEntitySetPointingAtItsQualifiedType() {
        TSchema schema = emitted();

        assertThat(schema.getEntityContainer().get(0).getEntitySet()).extracting(EntitySetType::getName)
                .contains("Alpha", "Beta", "Clock");
        assertThat(entitySet(schema, "Alpha").getEntityType()).isEqualTo("Shop.Alpha");
    }

    @Test
    void aDimensionTheRoleTakesAwayIsNotInTheDocumentAtAll() {
        assertThat(emitted(shop.reader("Narrow")).getEntityContainer().get(0).getEntitySet())
                .extracting(EntitySetType::getName).contains("Alpha").doesNotContain("Beta");
    }

    @Test
    void aDimensionOfTimeSaysThatItHoldsTime() {
        assertThat(entityType(emitted(), "Clock").getBiEntityType().getContents()).isEqualTo("Time");
        assertThat(entityType(emitted(), "Alpha").getBiEntityType().getContents()).isNotEqualTo("Time");
    }

    @Test
    void everyAttributeIsOneColumnOfTheTableAndAHierarchyOfSeveralLevelsLiesOverThem() {
        TEntityType alpha = entityType(emitted(), "Alpha");

        assertThat(alpha.getProperty()).extracting(TEntityProperty::getName).containsExactly("Country",
                "Country_Size", "City", "City_UniqueName");
        assertThat(alpha.getBiEntityType().getHierarchy()).singleElement()
                .extracting(hierarchy -> hierarchy.getName()).isEqualTo("Alpha");
        assertThat(entityType(emitted(), "Beta").getBiEntityType().getHierarchy()).as("one level: the column")
                .isEmpty();
    }

    /** A city's name repeats under other countries: its unique name identifies it, hidden, and is the key. */
    @Test
    void anAttributeBelowTheTopIsIdentifiedByItsUniqueName() {
        TEntityType alpha = entityType(emitted(), "Alpha");
        TEntityProperty city = alpha.getProperty().stream().filter(p -> "City".equals(p.getName())).findFirst()
                .orElseThrow();

        assertThat(city.getBiProperty().getGroupBy().getPropertyRef()).extracting(ref -> ref.getName())
                .containsExactly("City_UniqueName");
        assertThat(alpha.getKey().getPropertyRef()).extracting(ref -> ref.getName())
                .containsExactly("City_UniqueName");
        assertThat(alpha.getProperty()).filteredOn(p -> "City_UniqueName".equals(p.getName())).singleElement()
                .as("EDM: the key is never null").satisfies(p -> {
                    assertThat(p.isSetNullable()).isTrue();
                    assertThat(p.isNullable()).isFalse();
                });
    }

    @Test
    void eachLevelOfTheHierarchyReadsItsValueFromItsOwnProperty() {
        var hierarchy = entityType(emitted(), "Alpha").getBiEntityType().getHierarchy().get(0);

        assertThat(hierarchy.getLevel()).extracting(level -> level.getName()).containsExactly("Country", "City");
        assertThat(hierarchy.getLevel()).extracting(level -> level.getSource().getPropertyRef().getName())
                .containsExactly("Country", "City");
    }

    /**
     * A member property is its own property, and the level names it among what is related to it -- the direction
     * SSAS writes: the attribute Customer lists Postal_Code, Gender and the others in its RelatedTo, and none of
     * them points back.
     */
    @Test
    void anAttributeNamesItsMemberPropertyAsRelatedToIt() {
        TEntityType alpha = entityType(emitted(), "Alpha");
        TEntityProperty country = alpha.getProperty().stream()
                .filter(property -> "Country".equals(property.getName())).findFirst().orElseThrow();
        TEntityProperty size = alpha.getProperty().stream()
                .filter(property -> "Country_Size".equals(property.getName())).findFirst().orElseThrow();

        assertThat(country.getBiProperty().getRelatedTo().getPropertyRef()).extracting(ref -> ref.getName())
                .containsExactly("Country_Size");
        assertThat(size.getBiProperty().getRelatedTo()).isNull();
        assertThat(size.getBiProperty().isHidden()).as("a value of the country, no attribute of its own").isTrue();
        assertThat(size.getBiProperty().getReferenceName()).isEqualTo("Country.Size");
    }

    @Test
    void everyDimensionIsTiedToTheTableOfTheGroupByOneRelationship() {
        TSchema schema = emitted();

        assertThat(schema.getAssociation()).extracting(TAssociation::getName).hasSize(3);
        assertThat(schema.getEntityContainer().get(0).getAssociationSet()).hasSize(3);
    }

    @Test
    void theGroupStandsManyToOneAgainstTheDimension() {
        TSchema schema = emitted();
        TAssociation association = schema.getAssociation().stream()
                .filter(a -> a.getName().startsWith("Sales_Alpha")).findFirst().orElseThrow();

        // a cube that names no group is one group, named as the cube
        assertThat(association.getEnd().get(0).getType()).isEqualTo("Shop.Sales");
        assertThat(association.getEnd().get(0).getMultiplicity()).isEqualTo(TMultiplicity.__);
        assertThat(association.getEnd().get(1).getType()).isEqualTo("Shop.Alpha");
        assertThat(association.getEnd().get(1).getMultiplicity()).isEqualTo(TMultiplicity._01);
        assertThat(entityType(schema, "Sales").getNavigationProperty()).hasSize(3);
    }

    /**
     * The relationship, its set in the container and the navigation of the group name the same roles and entity
     * sets; the set of a hidden dimension is hidden too.
     */
    @Test
    void theRelationshipItsSetAndTheNavigationAgree() {
        TSchema schema = emitted();
        for (TAssociation association : schema.getAssociation()) {
            String factRole = association.getEnd().get(0).getRole();
            String dimRole = association.getEnd().get(1).getRole();
            assertThat(factRole).as(association.getName()).isNotBlank();
            assertThat(dimRole).as(association.getName()).isNotBlank().isNotEqualTo(factRole);

            var set = schema.getEntityContainer().get(0).getAssociationSet().stream()
                    .filter(s -> s.getName().equals(association.getName())).findFirst().orElseThrow();
            assertThat(set.getAssociation()).isEqualTo("Shop." + association.getName());
            assertThat(set.getEnd()).extracting(e -> e.getRole()).containsExactly(factRole, dimRole);
            assertThat(set.getEnd()).extracting(e -> e.getEntitySet()).containsExactly("Sales",
                    association.getEnd().get(1).getType().substring("Shop.".length()));

            var nav = entityType(schema, "Sales").getNavigationProperty().stream()
                    .filter(n -> n.getRelationship().equals("Shop." + association.getName())).findFirst().orElseThrow();
            assertThat(nav.getName()).isEqualTo(dimRole);
            assertThat(nav.getFromRole()).isEqualTo(factRole);
            assertThat(nav.getToRole()).isEqualTo(dimRole);

            var bi = set.getAny().stream().map(f -> f.getValue())
                    .filter(v -> v instanceof TAssociationSet)
                    .map(v -> (TAssociationSet) v).findFirst().orElseThrow();
            assertThat(bi.isHidden()).as(association.getName())
                    .isEqualTo(association.getEnd().get(1).getType().equals("Shop.Beta"));
        }
    }

    /** A group's table has no column a query reads: a hidden row number keys it, beside its measures. */
    @Test
    void theTableOfAGroupIsKeyedByAHiddenRowNumber() {
        TEntityType sales = entityType(emitted(), "Sales");

        assertThat(sales.getKey().getPropertyRef()).extracting(ref -> ref.getName()).containsExactly("RowNumber");
        assertThat(sales.getProperty()).extracting(TEntityProperty::getName).containsExactly("RowNumber", "Amount");
        assertThat(sales.getProperty().get(0).getBiProperty().isHidden()).isTrue();
        assertThat(String.valueOf(sales.getProperty().get(0).getType())).isEqualTo("Int64");
    }

    @Test
    void anEntitySetIsCaptionedTheWayTheDimensionIs() {
        assertThat(entitySet(emitted(), "Alpha").getBiEntitySet().getCaption()).isEqualTo("First");
    }

    @Test
    void aDescriptionOfSeveralLinesIsSummarisedAndKeptInFull() {
        TDocumentation documentation = entitySet(emitted(), "Alpha").getDocumentation();

        assertThat(textOf(documentation.getSummary())).isEqualTo("the first line");
        assertThat(textOf(documentation.getLongDescription())).isEqualTo(TWO_LINES);
    }

    private static String textOf(TText text) {
        return text.getMixed().stream().map(entry -> String.valueOf(entry.getValue())).reduce("", String::concat);
    }

    @Test
    void aHiddenDimensionIsMarkedHidden() {
        assertThat(entitySet(emitted(), "Beta").getBiEntitySet().isHidden()).isTrue();
    }

    /**
     * A level read from no column says what kind of value its keys hold: whole numbers for an integer key, text where
     * the level says nothing (a relational level would report its column's type).
     */
    @Test
    void aLevelWithoutAColumnIsTypedByTheKindOfItsKeys() {
        try (World world = World.of(Olap.catalog("Shop")
                .cube("Sales", c -> c
                        .dimension("Clock", d -> d.hierarchy(h -> h.level("Year", l -> l.keyKind(ValueKind.INTEGER))))
                        .dimension("Grid", d -> d.hierarchy(h -> h.level("Code")))
                        .measure("Amount"))
                .build(), store -> store.fact("Sales").at("Clock", 2024).at("Grid", "a").value("Amount", 1).add())) {
            TSchema schema = emitted(world.reader());
            Map<String, String> types = new HashMap<>();
            schema.getEntityType().forEach(t -> t.getProperty()
                    .forEach(p -> types.put(p.getName(), String.valueOf(p.getType()))));
            assertThat(types).containsEntry("Year", "Int64").containsEntry("Code", "String");
        }
    }
}
