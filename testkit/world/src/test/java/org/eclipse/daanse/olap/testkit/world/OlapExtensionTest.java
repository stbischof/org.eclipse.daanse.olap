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

import static org.junit.jupiter.api.Assertions.assertThrows;

import org.eclipse.daanse.olap.api.connection.Connection;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.model.CatalogDef;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

class OlapExtensionTest {

    private static final CatalogDef CATALOG = Olap.catalog("Shop")
            .cube("Sales", c -> c.dimension("Store", d -> d.hierarchy(h -> h.level("City"))).measure("Amount"))
            .build();

    @RegisterExtension
    static OlapExtension olap = OlapExtension.of(CATALOG, store -> store
            .fact("Sales").at("Store", "Berlin").value("Amount", 10).add()
            .fact("Sales").at("Store", "Jena").value("Amount", 20).add());

    @Test
    void aTestGetsAConnectionAndChecksAQuery(Connection connection) {
        MdxAssert.that(connection, "SELECT {[Measures].[Amount]} ON 0, [Store].[Store].[City].Members ON 1 FROM [Sales]")
                .hasRows("Berlin", "Jena").hasCells(10.0, 20.0);
        MdxAssert.that(connection, "SELECT {[Measures].[Amount]} ON 0 FROM [Sales]").hasCells(30.0);
    }

    @Test
    void aWrongExpectationSaysWhatTheTableHolds(Connection connection) {
        AssertionError error = assertThrows(AssertionError.class,
                () -> MdxAssert.that(connection, "SELECT {[Measures].[Amount]} ON 0 FROM [Sales]").hasCells(1.0));
        if (!error.getMessage().contains("30.0")) {
            throw error;
        }
    }
}
