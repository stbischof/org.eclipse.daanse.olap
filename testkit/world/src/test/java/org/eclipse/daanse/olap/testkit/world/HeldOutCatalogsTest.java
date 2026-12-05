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
package org.eclipse.daanse.olap.testkit.world;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/**
 * A world says what it checks and, in one sentence, where the behaviour was seen first: that sentence goes, the rest
 * and the drawing of its rows stay.
 */
class HeldOutCatalogsTest {

    @Test
    void aSentenceNamingAHeldOutCatalogGoesWithItsMembers() {
        String text = """
                A boss ranks by the sales of the team. The checker saw it fail first
                (FoodMart HR, a range of Sheri Nowmer's reports).

                <p>Each team is read once.""";

        assertThat(HeldOutCatalogs.without(text)).isEqualTo("""
                A boss ranks by the sales of the team.

                <p>Each team is read once.""");
    }

    @Test
    void theDrawingOfTheRowsStaysWhole() {
        String text = """
                Weeks under a quarter. Seen in Steel Wheels.

                <pre>
                week   W13 in March. W14 in April.
                </pre>""";

        assertThat(HeldOutCatalogs.without(text)).isEqualTo("""
                Weeks under a quarter.

                <pre>
                week   W13 in March. W14 in April.
                </pre>""");
    }

    @Test
    void everySpellingIsFoundAndATextWithoutThemStaysAsItIs() {
        assertThat(HeldOutCatalogs.named("as SteelWheels answers")).isTrue();
        assertThat(HeldOutCatalogs.named("the Foodmart cube")).isTrue();
        assertThat(HeldOutCatalogs.named("Steel Wheels orders")).isTrue();
        assertThat(HeldOutCatalogs.named("a food market")).isFalse();
        assertThat(HeldOutCatalogs.without("Cities sum their shops.  Twice.")).isEqualTo(
                "Cities sum their shops.  Twice.");
        assertThat(HeldOutCatalogs.without(null)).isNull();
    }

    @Test
    void aTextOfOnlySuchSentencesIsEmpty() {
        assertThat(HeldOutCatalogs.without("Seen in FoodMart. Also in SteelWheels.")).isEmpty();
    }
}
