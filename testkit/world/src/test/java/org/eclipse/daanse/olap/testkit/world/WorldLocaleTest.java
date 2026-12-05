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
import static org.assertj.core.api.Assertions.assertThatNullPointerException;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;

import java.util.Locale;

import org.eclipse.daanse.olap.metadata.Olap;
import org.junit.jupiter.api.Test;

/**
 * A world answers connections that format in a locale of the test's choosing, over one city with 1234.5.
 *
 * <pre>
 * Prices
 * └── Sales
 *     ├── [Store].[Store]
 *     │   └── Berlin  Amount=1234.5
 *     └── [Measures]
 *         └── Amount (#,##0.00)
 * </pre>
 */
class WorldLocaleTest {

    private static final String MDX = "SELECT {[Measures].[Amount]} ON 0,"
            + " [Store].[Store].[City].Members ON 1 FROM [Sales]";

    private static World prices() {
        return World.of(Olap.catalog("Prices").cube("Sales", c -> c
                .dimension("Store", d -> d.hierarchy(h -> h.level("City")))
                .measure("Amount", m -> m.formatString("#,##0.00"))).build(),
                store -> store.fact("Sales").at("Store", "Berlin").value("Amount", 1234.5).add());
    }

    @Test
    void aConnectionForALocaleAnswersThatLocale() {
        try (World world = prices()) {
            assertThat(world.connection(Locale.GERMANY).getLocale()).isEqualTo(Locale.GERMANY);
            assertThat(world.connection().getLocale()).isEqualTo(Locale.getDefault());
        }
    }

    @Test
    void aRunForALocaleFormatsWithTheSeparatorsOfThatLocale() {
        try (World world = prices()) {
            assertThatMdx(world.run(MDX, Locale.GERMANY)).cell("Berlin", "Amount").hasValue(1234.5)
                    .isFormattedAs("1.234,50");
            assertThatMdx(world.run(MDX, Locale.US)).cell("Berlin", "Amount").isFormattedAs("1,234.50");
        }
    }

    @Test
    void aRunWithoutALocaleFormatsLikeARunInTheLocaleOfTheMachine() {
        try (World world = prices()) {
            assertThatMdx(world.run(MDX)).cell("Berlin", "Amount")
                    .isFormattedAs(world.run(MDX, Locale.getDefault()).view().orElseThrow().cells().get(0)
                            .formattedValue());
        }
    }

    @Test
    void aConnectionWithoutALocaleIsRefused() {
        try (World world = prices()) {
            assertThatNullPointerException().isThrownBy(() -> world.connection((Locale) null)).withMessage("locale");
        }
    }
}
