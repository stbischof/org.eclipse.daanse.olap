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
package org.eclipse.daanse.olap.itests.provider.actions;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.eclipse.daanse.olap.action.TargetedActions;
import org.eclipse.daanse.olap.action.TargetedActions.Coordinate;
import org.eclipse.daanse.olap.action.TargetedActions.Offer;
import org.eclipse.daanse.olap.api.connection.Connection;
import org.eclipse.daanse.olap.api.element.Cube;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.model.ActionDef;
import org.eclipse.daanse.olap.metadata.model.CatalogDef;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;

/**
 * An action offered on the members of several levels, any of them: what the AttributeMembers target of Analysis
 * Services is without attributes in the description; an action on a city attribute is offered on a city of the
 * attribute hierarchy and of the user hierarchy alike.
 *
 * <pre>
 * Geo: hierarchy Geo  Country > City     DE > Jena, Berlin
 *      hierarchy City City               Jena, Berlin
 * City Map on the members of [Geo].[Geo].[City] and [Geo].[City].[City]
 * </pre>
 *
 * Analysis Services computes the city's CurrentMember on a member of the user hierarchy too, because the
 * hierarchies of one dimension exist together (auto-exists); Daanse leaves the attribute hierarchy at its All member
 * there, as it does not follow the rows the hierarchies share. The content is therefore checked where both agree, on
 * the member of the hierarchy it reads.
 */
class AnActionOnSeveralLevelsTest {

    private static final CatalogDef SHOP = Olap.catalog("Shop")
            .cube("Sales", c -> c
                    .dimension("Geo", d -> d
                            .hierarchy(h -> h.allMember("All Geo").level("Country").level("City"))
                            .hierarchy("City", h -> h.allMember("All City").level("City")))
                    .measure("Amount")
                    .standardAction("City Map", a -> a
                            .on(ActionDef.TargetType.LEVEL_MEMBERS, "[Geo].[Geo].[City]", "[Geo].[City].[City]")
                            .url("\"http://maps/?q=\" + [Geo].[City].CurrentMember.Name")))
            .build();

    private static World shop() {
        return World.of(SHOP, store -> store
                .fact("Sales").at("Geo", "DE", "Jena").atHierarchy("Geo", "City", "Jena").value("Amount", 20).add()
                .fact("Sales").at("Geo", "DE", "Berlin").atHierarchy("Geo", "City", "Berlin").value("Amount", 10)
                .add());
    }

    private static List<Offer> offered(Connection connection, Coordinate type, String coordinate) {
        Cube cube = connection.getCatalog().lookupCube("Sales").orElseThrow();
        return TargetedActions.offeredOn(connection, cube, type, coordinate);
    }

    @Test
    void aCityOfEitherHierarchyIsOfferedTheMap() {
        try (World world = shop()) {
            List<Offer> attribute = offered(world.connection(), Coordinate.MEMBER, "[Geo].[City].[Jena]");
            List<Offer> user = offered(world.connection(), Coordinate.MEMBER, "[Geo].[Geo].[DE].[Jena]");

            assertThat(attribute).extracting(o -> o.action().getName()).containsExactly("City Map");
            assertThat(attribute.get(0).content()).isEqualTo("http://maps/?q=Jena");
            assertThat(user).extracting(o -> o.action().getName()).containsExactly("City Map");
        }
    }

    @Test
    void aMemberOfAnotherLevelIsOfferedNothing() {
        try (World world = shop()) {
            assertThat(offered(world.connection(), Coordinate.MEMBER, "[Geo].[Geo].[DE]")).isEmpty();
            assertThat(offered(world.connection(), Coordinate.MEMBER, "[Geo].[City].[All City]")).isEmpty();
        }
    }

    @Test
    void theCubeNamesEachTarget() {
        try (World world = shop()) {
            Cube cube = world.connection().getCatalog().lookupCube("Sales").orElseThrow();
            assertThat(cube.getTargetedActions().get(0).targetElements())
                    .extracting(e -> e.getUniqueName())
                    .containsExactly("[Geo].[Geo].[City]", "[Geo].[City].[City]");
        }
    }
}
