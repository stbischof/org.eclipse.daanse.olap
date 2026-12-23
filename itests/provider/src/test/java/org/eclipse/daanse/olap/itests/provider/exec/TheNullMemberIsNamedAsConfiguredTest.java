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
package org.eclipse.daanse.olap.itests.provider.exec;

import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.on;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.provider.api.spi.MemberKeys;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;

/**
 * {@code nullMemberRepresentation} names what the data leaves open: a member whose key is open is named as the setting
 * says, on the axis and in MDX, as under ROLAP. The null member of a hierarchy -- the parent of its root -- has no
 * name in MDX whatever is configured: its name is empty, as in SSAS.
 */
class TheNullMemberIsNamedAsConfiguredTest {

    static final String PARENT_OF_THE_ROOT = "WITH MEMBER [Measures].[P] AS"
            + " [Store].[Store].DefaultMember.Parent.Name SELECT {[Measures].[P]} ON 0 FROM [Sales]";
    static final String CITIES = "SELECT {[Measures].[Amount]} ON 0, [Store].[Store].[City].Members ON 1 FROM [Sales]";
    static final String NAME_OF_THE_OPEN_CITY = "WITH MEMBER [Measures].[P] AS"
            + " [Store].[Store].[City].Members.Item(0).Name SELECT {[Measures].[P]} ON 0 FROM [Sales]";

    static World shop() {
        return World.of(Olap.catalog("Shop").cube("Sales", c -> c
                .dimension("Store", d -> d.hierarchy(h -> h.level("City"))).measure("Amount")).build(),
                store -> store.fact("Sales").at("Store", "Jena").value("Amount", 1).add()
                        .fact("Sales").at("Store", MemberKeys.MISSING).value("Amount", 2).add());
    }

    @Test
    void theConfiguredNameNamesTheOpenKey() {
        try (World world = shop().config("nullMemberRepresentation", "(none)")) {
            assertThatMdx(world.run(CITIES)).rows().hasNames("(none)", "Jena");
            assertThatMdx(world.run(NAME_OF_THE_OPEN_CITY)).cell(on("Measures", "P")).hasText("(none)");
        }
    }

    @Test
    void withoutASettingItIsTheDefault() {
        try (World world = shop()) {
            assertThatMdx(world.run(CITIES)).rows().hasNames("#null", "Jena");
        }
    }

    @Test
    void theNullMemberHasNoNameWhateverIsConfigured() {
        try (World world = shop().config("nullMemberRepresentation", "(none)")) {
            assertThatMdx(world.run(PARENT_OF_THE_ROOT)).cell(on("Measures", "P")).isEmpty();
        }
        try (World world = shop()) {
            assertThatMdx(world.run(PARENT_OF_THE_ROOT)).cell(on("Measures", "P")).isEmpty();
        }
    }
}
