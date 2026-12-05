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

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.eclipse.daanse.olap.api.element.DimensionType;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.model.ValueKind;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.opentest4j.AssertionFailedError;

class MetadataAssertTest {

    private static final World WORLD = Shop.world();

    @AfterAll
    static void close() {
        WORLD.close();
    }

    @Test
    void aCubeShowsItsDimensionsMeasuresAndActions() {
        MetadataAssert.thatCube(WORLD, "Sales")
                .hasName("Sales").hasCaption("Sales").isVisible()
                .hasDimensions("Measures", "Store")
                .hasMeasures("Amount")
                .hasNamedSets()
                .hasDrillThroughActions("Facts", "Cities")
                .hasDefaultDrillThroughReturning("[Store].[Store].[City]", "[Measures].[Amount]");
    }

    @Test
    void theWalkGoesFromTheCubeDownToTheMembersOfALevel() {
        MetadataAssert.thatCube(WORLD, "Sales").dimension("Store").hasType(DimensionType.STANDARD_DIMENSION)
                .hasHierarchies("Store")
                .hierarchy("Store").hasUniqueName("[Store].[Store]").hasLevels("(All)", "Country", "City")
                .hasAllMember("All Store").hasDefaultMember("[Store].[Store].[All Store]")
                .hasRootMembers("All Store")
                .level("City").hasDepth(2).hasMembers("Berlin", "Jena", "Paris").hasCardinality(3);
        MetadataAssert.thatCube(WORLD, "Sales").hierarchy("[Store].[Store]").level("Country")
                .hasUniqueName("[Store].[Store].[Country]").hasMembers("DE", "FR");
    }

    @Test
    void theReaderOfARoleSeesOnlyWhatTheRoleSees() {
        MetadataAssert.thatCube(WORLD.reader("Germany"), "Sales").hierarchy("[Store].[Store]")
                .level("Country").hasMembers("DE");
    }

    @Test
    void aWrongExpectationNamesTheElementAndBothSides() {
        assertThatThrownBy(() -> MetadataAssert.thatCube(WORLD, "Sales").hasDimensions("Store"))
                .isInstanceOf(AssertionFailedError.class)
                .hasMessageContainingAll("dimensions of [Sales]", "expected:\n  Store\n",
                        "actual:\n  Measures\n  Store\n");
        assertThatThrownBy(() -> MetadataAssert.thatCube(WORLD, "Sales").dimension("Store").hierarchy("Store")
                .level("City").hasDepth(3)).hasMessageContainingAll("depth of [Store].[Store].[City]",
                        "expected: 3", "actual:   2");
        assertThatThrownBy(() -> MetadataAssert.thatCube(WORLD, "Sales").dimension("Time"))
                .hasMessageContaining("No dimension Time among [Measures, Store]");
    }

    @Test
    void aMemberShowsItsPlaceItsChildrenAndItsProperties() {
        MemberAssert.thatMember(WORLD, "[Store].[DE]")
                .hasName("DE").hasUniqueName("[Store].[Store].[DE]").hasCaption("DE").isVisible()
                .hasDepth(1).hasLevel("[Store].[Store].[Country]").hasParent("[Store].[Store].[All Store]")
                .hasChildren("Berlin", "Jena").isNotCalculated()
                .hasProperty("MEMBER_CAPTION", "DE");
        MemberAssert.thatMember(WORLD, "[Store].[All Store]").isAll().hasDepth(0).hasParent(null);
        MemberAssert.thatMeasure(WORLD, "Double").isCalculated().hasDepth(0);
        MetadataAssert.thatCube(WORLD, "Sales").measure("Amount").hasUniqueName("[Measures].[Amount]");
        MetadataAssert.thatCube(WORLD, "Sales").member("[Store].[FR].[Paris]").hasChildren();
    }

    @Test
    void aPropertyMayBeOneOfSeveralValuesBecauseAnUnsetOneMeansTheDefault() {
        MemberAssert.thatMember(WORLD, "[Store].[DE]").hasPropertyIn("MEMBER_CAPTION", "DE", null);
        MemberAssert.thatMember(WORLD, "[Store].[DE]").hasPropertyIn("Nowhere", "DE", null);

        assertThatThrownBy(() -> MemberAssert.thatMember(WORLD, "[Store].[DE]")
                .hasPropertyIn("MEMBER_CAPTION", "FR", null))
                .isInstanceOf(AssertionFailedError.class)
                .hasMessageContainingAll("property MEMBER_CAPTION of [Store].[Store].[DE]",
                        "expected one of: [FR, null]", "actual:          DE");
    }

    @Test
    void aParameterOfTheCatalogSaysWhetherAClientMaySetItAndWhatItHolds() {
        try (World withParameters = World.of(Olap.catalog("Shop")
                .parameter("Threshold", ValueKind.NUMERIC, "50", true)
                .parameter("Fixed", ValueKind.NUMERIC, "1", false)
                .cube("Sales", c -> c.dimension("Store", d -> d.hierarchy(h -> h.level("City")))
                        .measure("Amount"))
                .build())) {
            MetadataAssert.thatParameter(withParameters, "Threshold").isModifiable().hasValue(null)
                    .hasDescription(null);
            MetadataAssert.thatParameter(withParameters, "Fixed").isNotModifiable();

            withParameters.parameter("Threshold", 30);

            MetadataAssert.thatParameter(withParameters, "Threshold").hasValue(30);
            assertThatThrownBy(() -> MetadataAssert.thatParameter(withParameters, "Threshold").isNotModifiable())
                    .isInstanceOf(AssertionFailedError.class)
                    .hasMessageContainingAll("modifiable of parameter Threshold", "expected: false",
                            "actual:   true");
            assertThatThrownBy(() -> MetadataAssert.thatParameter(withParameters, "Threshold").hasValue(50))
                    .hasMessageContainingAll("value of parameter Threshold", "expected: 50", "actual:   30");
        }
    }

    @Test
    void aWrongMemberExpectationShowsBothSides() {
        assertThatThrownBy(() -> MemberAssert.thatMember(WORLD, "[Store].[DE]").hasChildren("Berlin"))
                .hasMessageContainingAll("children of [Store].[Store].[DE]", "actual:\n  Berlin\n  Jena\n");
        assertThatThrownBy(() -> MemberAssert.thatMember(WORLD, "[Store].[DE]").isNotVisible())
                .hasMessageContainingAll("visible of [Store].[Store].[DE]", "expected: false", "actual:   true");
        assertThatThrownBy(() -> MemberAssert.thatMember(WORLD, "[Store].[Nowhere]"))
                .hasMessageContaining("Nowhere");
    }
}
