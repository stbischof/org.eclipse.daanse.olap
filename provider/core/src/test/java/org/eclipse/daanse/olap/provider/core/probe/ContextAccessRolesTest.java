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
package org.eclipse.daanse.olap.provider.core.probe;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.eclipse.daanse.olap.api.element.Cube;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.model.Access;
import org.eclipse.daanse.olap.metadata.model.CatalogDef;
import org.eclipse.daanse.olap.provider.core.testkit.ProviderProbe;
import org.junit.jupiter.api.Test;

/** A context names the roles its catalog declares, and serves a connection for each of them. */
class ContextAccessRolesTest {

    /** One cube, one measure, the roles R1 and R2, R1 the default. */
    private static final CatalogDef WITH_ROLES = Olap.catalog("Shop")
            .dimension("Geo", d -> d.hierarchy(h -> h.level("Country")))
            .cube("Sales", c -> c.dimension("Store", "Geo").measure("Amount"))
            .role("R1", r -> r.cube("Sales", Access.Cube.ALL))
            .role("R2", r -> r.cube("Sales", Access.Cube.NONE))
            .defaultRole("R1")
            .build();

    private static ProviderProbe probe() {
        return ProviderProbe.of(WITH_ROLES).filledWith(store -> store
                .fact("Sales").at("Store", "DE").value("Amount", 10).add());
    }

    @Test
    void aContextNamesTheRolesOfItsCatalog() {
        try (ProviderProbe probe = probe()) {
            assertThat(probe.context().getAccessRoles()).containsExactly("R1", "R2");
        }
    }

    @Test
    void eachDeclaredRoleSeesWhatItWasGranted() {
        try (ProviderProbe probe = probe()) {
            assertThat(probe.reader("R1").getCubes()).extracting(Cube::getName).containsExactly("Sales");
            assertThat(probe.reader("R2").getCubes()).isEmpty();
        }
    }

    @Test
    void withoutARoleTheConnectionSeesWhatTheDefaultRoleSees() {
        try (ProviderProbe probe = probe()) {
            assertThat(probe.reader().getCubes()).extracting(Cube::getName).containsExactly("Sales");
        }
    }

    @Test
    void aRoleTheCatalogDoesNotDeclareIsRefusedByName() {
        try (ProviderProbe probe = probe()) {
            assertThatThrownBy(() -> probe.connection("R3")).hasMessageContaining("R3");
        }
    }
}
