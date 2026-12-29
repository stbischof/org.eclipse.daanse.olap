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
package org.eclipse.daanse.olap.itests.provider.meta;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Locale;

import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.element.OlapElement.LocalizedProperty;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.model.CatalogDef;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;

/**
 * A folder has a translation per language as a caption has (SSAS Translation DisplayFolder): a measure
 * answers the folder of the language asked, falling back to the language without its country and then to the folder
 * itself. The description of a calculated member, a named set and a KPI carries its translations too; the runtime
 * shows them its folder only, as it shows them their captions.
 */
class AFolderInEachLanguageTest {

    private static final CatalogDef SHOP = Olap.catalog("Shop")
            .cube("Sales", c -> c
                    .dimension("Geo", d -> d.hierarchy(h -> h.level("Country")))
                    .measure("Amount", m -> m.displayFolder("Sales").displayFolder(Locale.GERMAN, "Umsatz")
                            .displayFolder(Locale.FRENCH, "Ventes"))
                    .calculatedMember("Twice", "[Measures].[Amount] * 2", m -> m.hierarchy("[Measures]")
                            .displayFolder("Derived").displayFolder(Locale.GERMAN, "Abgeleitet"))
                    .namedSet("Countries", "[Geo].[Geo].Members", s -> s.displayFolder(Locale.GERMAN, "Länder")
                            .displayFolder("Places")))
            .build();

    @Test
    void aMeasureAnswersTheFolderOfTheLanguageAsked() {
        try (World world = World.of(SHOP, store -> store.fact("Sales").at("Geo", "DE").value("Amount", 1).add())) {
            Member amount = world.cube("Sales").getMeasures().stream().filter(m -> m.getName().equals("Amount"))
                    .findFirst().orElseThrow();
            assertThat(amount.getLocalized(LocalizedProperty.DISPLAY_FOLDER, Locale.GERMAN)).isEqualTo("Umsatz");
            assertThat(amount.getLocalized(LocalizedProperty.DISPLAY_FOLDER, Locale.GERMANY)).isEqualTo("Umsatz");
            assertThat(amount.getLocalized(LocalizedProperty.DISPLAY_FOLDER, Locale.FRENCH)).isEqualTo("Ventes");
            assertThat(amount.getLocalized(LocalizedProperty.DISPLAY_FOLDER, Locale.ITALIAN)).isEqualTo("Sales");
        }
    }

    @Test
    void theDescriptionKeepsTheTranslationsBesideTheFolder() {
        var sales = SHOP.cubes().get(0);
        var twice = sales.calculatedMembers().get(0).displayFolder();
        assertThat(twice.text()).isEqualTo("Derived");
        assertThat(twice.resolve(Locale.GERMAN)).isEqualTo("Abgeleitet");
        // a folder given after its translation keeps it, as a caption does
        var countries = sales.namedSets().get(0).displayFolder();
        assertThat(countries.text()).isEqualTo("Places");
        assertThat(countries.resolve(Locale.GERMAN)).isEqualTo("Länder");
    }
}
