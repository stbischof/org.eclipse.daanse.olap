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
package org.eclipse.daanse.olap.xmla.connector.embedded.refusals;

import static org.assertj.core.api.Assertions.assertThat;

import org.eclipse.daanse.olap.xmla.connector.embedded.slicer.ShopWorld;
import org.eclipse.daanse.xmla.api.XmlaRefusedException;
import org.eclipse.daanse.xmla.api.XmlaRequest;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * A statement for a catalog the server does not have is refused with the number and the sentence Analysis Services
 * refuses it with, rather than answered with nothing.
 */
class AnUnknownCatalogIsRefusedAsAnalysisServicesRefusesItTest {

    private static ShopWorld shop;

    @BeforeAll
    static void open() {
        shop = ShopWorld.open();
    }

    @AfterAll
    static void close() {
        shop.close();
    }

    private static XmlaRefusedException refusalOf(Runnable statement) {
        try {
            statement.run();
        } catch (XmlaRefusedException refused) {
            return refused;
        }
        return null;
    }

    @Test
    void aStatementForAnUnknownCatalogIsRefused() {
        XmlaRefusedException refused = refusalOf(() -> shop.answer("SELECT FROM [Shop]",
                properties -> properties.setCatalog("Nowhere"), XmlaRequest.anonymous()));

        assertThat(refused).as("the statement is refused").isNotNull();
        assertThat(refused.errors()).as("one error").containsExactly(new XmlaRefusedException.Error(0xC1180001L,
                "Either the user, '', does not have access to the 'Nowhere' database, or the database does not exist."));
    }
}
