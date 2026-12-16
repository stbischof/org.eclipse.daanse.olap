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
package org.eclipse.daanse.olap.provider.core.testkit;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.model.CatalogDef;
import org.eclipse.daanse.olap.provider.memory.MemoryStore;

/**
 * The catalog the tests of this testkit share: two cubes over one shared geography, as in
 * {@code ProviderProbe.of(Shop.CATALOG).filledWith(Shop::facts)}.
 *
 * <pre>
 * Shop
 * ├── Sales    [Store].[Geo]  Amount  DE: Berlin 10, Jena 20 · FR: Paris 40 · Refunds has no facts at all
 * └── Returns  [Store].[Geo]  Credit  DE: Berlin 1 · FR: Paris 2
 * </pre>
 */
public final class Shop {

    /** Two cubes that use the same geography, so that flushing one may be told from flushing both. */
    public static final CatalogDef CATALOG = Olap.catalog("Shop")
            .dimension("Geo", d -> d.hierarchy(h -> h.level("Country").level("City")))
            .cube("Sales", c -> c.dimension("Store", "Geo").measure("Amount").measure("Refunds"))
            .cube("Returns", c -> c.dimension("Store", "Geo").measure("Credit"))
            .build();

    private Shop() {
    }

    /** The facts of both cubes. */
    public static void facts(MemoryStore store) {
        store.fact("Sales").at("Store", "DE", "Berlin").value("Amount", 10).add()
                .fact("Sales").at("Store", "DE", "Jena").value("Amount", 20).add()
                .fact("Sales").at("Store", "FR", "Paris").value("Amount", 40).add()
                .fact("Returns").at("Store", "DE", "Berlin").value("Credit", 1).add()
                .fact("Returns").at("Store", "FR", "Paris").value("Credit", 2).add();
    }

    /** A probe over this catalog with its facts, not yet started. */
    public static ProviderProbe probe() {
        return ProviderProbe.of(CATALOG).filledWith(Shop::facts);
    }
}
