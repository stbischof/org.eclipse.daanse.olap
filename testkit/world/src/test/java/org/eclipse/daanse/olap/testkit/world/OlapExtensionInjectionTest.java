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
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.on;

import org.assertj.core.api.Assertions;
import org.eclipse.daanse.olap.api.connection.Connection;
import org.eclipse.daanse.olap.testkit.result.MdxRun;
import org.eclipse.daanse.olap.testkit.result.QueryOutcome;
import org.eclipse.daanse.olap.provider.core.ProviderContext;
import org.eclipse.daanse.olap.provider.memory.MemoryStore;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

class OlapExtensionInjectionTest {

    private static final String TOTAL = "SELECT {[Measures].[Amount]} ON 0 FROM [Sales]";

    @RegisterExtension
    static OlapExtension olap = OlapExtension.of(Shop.world());

    private static World before;

    @BeforeAll
    static void takeTheWorld(World world) {
        before = world;
    }

    @Test
    void aTestGetsTheWorldOfItsClass(World world, ProviderContext context, MemoryStore store) {
        assertThat(world).isSameAs(before).isSameAs(olap.world());
        assertThat(context).isSameAs(world.context());
        assertThat(store).isSameAs(world.store());
    }

    @Test
    void aConnectionWithoutRolesSeesEverything(Connection connection) {
        assertThatMdx(run(connection, TOTAL)).cell(on("Measures", "Amount")).hasValue(70);
    }

    @Test
    void aConnectionWithRolesSeesWhatTheRolesSee(@Roles("Germany") Connection germany, Connection everything) {
        assertThatMdx(run(germany, TOTAL)).cell(on("Measures", "Amount")).hasValue(30);
        assertThatMdx(run(everything, TOTAL)).cell(on("Measures", "Amount")).hasValue(70);
    }

    /** A role the catalog does not declare is refused, naming the role and the roles there are. */
    @Test
    void anUnknownRoleIsRefusedNamingTheRolesThereAre(World world) {
        Assertions.assertThatThrownBy(() -> world.connection("Nobody")).hasMessageContaining("Nobody")
                .hasMessageContaining("Germany");
    }

    private static QueryOutcome run(Connection connection, String mdx) {
        return MdxRun.on(connection).mdx(mdx).execute();
    }
}
