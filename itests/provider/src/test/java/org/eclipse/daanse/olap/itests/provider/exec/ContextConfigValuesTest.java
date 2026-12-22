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
package org.eclipse.daanse.olap.itests.provider.exec;

import static org.assertj.core.api.Assertions.assertThat;

import org.eclipse.daanse.olap.common.ConfigConstants;
import org.eclipse.daanse.olap.core.AbstractBasicContext;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;

/**
 * Reading and changing a context's configuration values: a missing key, a wrong type and a removed key answer
 * the default; a put reaches getConfig at once.
 */
class ContextConfigValuesTest {

    static final World SHOP = World.of(Olap.catalog("Shop")
            .cube("Sales", c -> c.dimension("Store", d -> d.hierarchy(h -> h.level("City"))).measure("Amount"))
            .build(), store -> store.fact("Sales").at("Store", "Berlin").value("Amount", 1).add());

    @AfterAll
    static void close() {
        SHOP.close();
    }

    @Test
    void aMissingKeyAWrongTypeAndARemovedKeyAnswerTheDefault() {
        AbstractBasicContext<?> context = SHOP.context();

        assertThat(context.getConfigValue("no.such.key", 42, Integer.class)).isEqualTo(42);
        context.putConfigValue("a.key", "text");
        assertThat(context.getConfigValue("a.key", 42, Integer.class)).as("wrong type").isEqualTo(42);
        assertThat(context.getConfigValue("a.key", "fallback", String.class)).isEqualTo("text");
        context.removeConfigValue("a.key");
        assertThat(context.getConfigValue("a.key", "fallback", String.class)).isEqualTo("fallback");
    }

    /** Auto-exists is on unless switched off: axes narrow as at Analysis Services. */
    @Test
    void autoExistsIsOnByDefault() {
        AbstractBasicContext<?> context = SHOP.context();
        assertThat(context.getConfig().autoExists()).isTrue();
        context.putConfigValue(ConfigConstants.AUTO_EXISTS, false);
        try {
            assertThat(context.getConfig().autoExists()).isFalse();
        } finally {
            context.removeConfigValue(ConfigConstants.AUTO_EXISTS);
        }
    }

    @Test
    void aPutReachesTheConfigurationAtOnce() {
        AbstractBasicContext<?> context = SHOP.context();
        boolean before = context.getConfig().caseSensitive();
        context.putConfigValue(ConfigConstants.CASE_SENSITIVE, !before);
        try {
            assertThat(context.getConfig().caseSensitive()).isEqualTo(!before);
        } finally {
            context.removeConfigValue(ConfigConstants.CASE_SENSITIVE);
        }
        assertThat(context.getConfig().caseSensitive()).isEqualTo(before);
    }
}
