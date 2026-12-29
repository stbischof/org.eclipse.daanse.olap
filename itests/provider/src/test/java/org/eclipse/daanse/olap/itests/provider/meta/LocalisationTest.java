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
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.on;

import java.util.Locale;

import java.util.Map;
import org.eclipse.daanse.olap.api.element.Dimension;
import org.eclipse.daanse.olap.api.element.OlapElement;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.model.CatalogDef;
import org.eclipse.daanse.olap.metadata.model.LocalizedText;
import org.eclipse.daanse.olap.provider.api.spi.MemberSpec;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * Captions and descriptions: the element's own, in the language of the connection, and otherwise its name.
 *
 * <pre>
 * Sales "Verkauf": Geo "Gebiet" (All Geo) > Country DE;  Bin (All Bin) > Code;
 *   Amount: caption de "Betrag", en "Amount EN", description "what came in";  Units (no caption)
 * Stock: no caption
 * </pre>
 */
class LocalisationTest {

    private static final CatalogDef SHOP = Olap.catalog("Shop")
            .cube("Sales", c -> c.caption("Verkauf")
                    .dimension("Geo", d -> d.caption("Gebiet").hierarchy(h -> h.allMember("All Geo").level("Country")))
                    .dimension("Bin", d -> d.hierarchy(h -> h.allMember("All Bin").level("Code")))
                    .measure("Amount", m -> m.caption(Locale.GERMAN, "Betrag").caption(Locale.ENGLISH, "Amount EN")
                            .description("what came in"))
                    .measure("Units"))
            .cube("Stock", c -> c.measure("Pieces"))
            .build();

    private static World shop() {
        return World.of(SHOP, store -> store
                .fact("Sales").at("Geo", "DE").at("Bin", "a").value("Amount", 10).value("Units", 1).add()
                .fact("Stock").value("Pieces", 3).add());
    }

    private static Dimension dimension(World world, String name) {
        return world.cube("Sales").getDimensions().stream().filter(d -> d.getName().equals(name)).findFirst().orElseThrow();
    }

    @Test
    void aCubeShowsItsCaptionAndWithoutOneItsName() {
        try (World world = shop()) {
            assertThat(world.cube("Sales").getCaption()).isEqualTo("Verkauf");
            assertThat(world.cube("Stock").getCaption()).isEqualTo("Stock");
        }
    }

    @Test
    void aMeasureAndADimensionShowTheirCaptionAndWithoutOneTheirName() {
        try (World world = shop()) {
            assertThat(dimension(world, "Geo").getCaption()).isEqualTo("Gebiet");
            assertThat(dimension(world, "Bin").getCaption()).isEqualTo("Bin");
            var result = world.run("WITH MEMBER [Measures].[C] AS '[Measures].[Units].Caption' SELECT {[Measures].[C]} ON 0 FROM [Sales]",
                    Locale.FRENCH);
            assertThatMdx(result).cell(on("Measures", "C")).hasValue("Units");
        }
    }

    @ParameterizedTest
    @CsvSource({ "de, Betrag", "de_DE, Betrag", "en, Amount EN", "fr, Amount" })
    void theCaptionFollowsTheLanguageOfTheConnection(String tag, String expected) {
        try (World world = shop()) {
            Locale locale = Locale.forLanguageTag(tag.replace('_', '-'));
            var result = world.run("WITH MEMBER [Measures].[C] AS '[Measures].[Amount].Caption' SELECT {[Measures].[C]} ON 0 FROM [Sales]",
                    locale);
            assertThatMdx(result).cell(on("Measures", "C")).hasValue(expected);
        }
    }

    /**
     * Member_Caption and MEMBER_CAPTION follow the language of the session as the caption does, the name never, as
     * Analysis Services answers them.
     */
    @Test
    void memberCaptionAndItsPropertyFollowTheLanguageTheNameDoesNot() {
        try (World world = shop()) {
            var result = world.run("WITH MEMBER [Measures].[C] AS '[Measures].[Amount].Member_Caption' "
                    + "MEMBER [Measures].[P] AS '[Measures].[Amount].Properties(\"MEMBER_CAPTION\")' "
                    + "MEMBER [Measures].[N] AS '[Measures].[Amount].Name' "
                    + "SELECT {[Measures].[C], [Measures].[P], [Measures].[N]} ON 0 FROM [Sales]", Locale.GERMANY);
            assertThatMdx(result).cell(on("Measures", "C")).hasValue("Betrag");
            assertThatMdx(result).cell(on("Measures", "P")).hasValue("Betrag");
            assertThatMdx(result).cell(on("Measures", "N")).hasValue("Amount");
        }
    }

    /**
     * The All member shows its caption in the language of the session where the catalog gives one (SSAS
     * AllMemberTranslations), its name in the others.
     */
    @Test
    void theAllMemberShowsItsCaptionInTheLanguageOfTheSession() {
        CatalogDef catalog = Olap.catalog("Shop")
                .cube("Sales", c -> c.dimension("Product", d -> d.hierarchy(h -> h.allMember("All Products")
                        .allMemberCaption(Locale.FRANCE, "Tous les produits").level("Category"))).measure("Amount"))
                .build();
        try (World world = World.of(catalog, store -> store.fact("Sales").at("Product", "Boats").value("Amount", 10)
                .add())) {
            String mdx = "WITH MEMBER [Measures].[C] AS [Product].[Product].[All Products].Member_Caption"
                    + " SELECT {[Measures].[C]} ON 0 FROM [Sales]";
            assertThatMdx(world.run(mdx, Locale.CANADA_FRENCH)).cell(on("Measures", "C")).hasValue("Tous les produits");
            assertThatMdx(world.run(mdx, Locale.GERMANY)).cell(on("Measures", "C")).hasValue("All Products");
        }
    }

    /**
     * A member with a caption in a language, as a source reads it from a caption column of that language
     * (caption.fr_FR beside the name): Member_Caption in that language, or another region of it, is that caption, the
     * name and every other language keep their own (Bateau under 1036 and 3084).
     */
    @Test
    void aMemberShowsTheCaptionItsSourceReadsInTheLanguage() {
        CatalogDef catalog = Olap.catalog("Shop")
                .cube("Sales", c -> c.dimension("Product", d -> d.hierarchy(h -> h.allMember("All Products").level("Category")))
                        .measure("Amount"))
                .build();
        try (World world = World.of(catalog, store -> {
            store.members("Product", "Product").addPath(new MemberSpec("Boats",
                    "Boats", null, null, null, null, Map.of("caption.fr_FR", "Bateau")));
            store.fact("Sales").at("Product", "Boats").value("Amount", 10).add();
        })) {
            String mdx = "WITH MEMBER [Measures].[C] AS [Product].[Product].[Boats].Member_Caption"
                    + " MEMBER [Measures].[N] AS [Product].[Product].[Boats].Name SELECT {[Measures].[C], [Measures].[N]} ON 0 FROM [Sales]";
            var french = world.run(mdx, Locale.CANADA_FRENCH);
            assertThatMdx(french).cell(on("Measures", "C")).hasValue("Bateau");
            assertThatMdx(french).cell(on("Measures", "N")).hasValue("Boats");
            assertThatMdx(world.run(mdx, Locale.GERMANY)).cell(on("Measures", "C")).hasValue("Boats");
        }
    }

    @Test
    void aLocalizedTextPrefersTheExactLocaleThenTheLanguageThenAnotherRegion() {
        LocalizedText text = LocalizedText.of("Amount").in(Locale.GERMAN, "Betrag").in(Locale.of("de", "AT"), "Betrag AT");
        assertThat(text.resolve(Locale.of("de", "AT"))).isEqualTo("Betrag AT");
        assertThat(text.resolve(Locale.GERMANY)).isEqualTo("Betrag");
        assertThat(text.resolve(Locale.FRENCH)).isEqualTo("Amount");
        assertThat(text.resolve(null)).isEqualTo("Amount");
        // Analysis Services takes the translation of another region of the language: fr-CA finds fr-FR, es-MX
        // finds es-ES
        LocalizedText onlyCountry = LocalizedText.of("Amount").in(Locale.GERMANY, "Betrag DE");
        assertThat(onlyCountry.resolve(Locale.GERMAN)).as("the language in another region").isEqualTo("Betrag DE");
        assertThat(LocalizedText.of("Amount").in(Locale.FRANCE, "Montant").resolve(Locale.CANADA_FRENCH))
                .isEqualTo("Montant");
        LocalizedText twoRegions = LocalizedText.of("Amount").in(Locale.of("de", "CH"), "Betrag CH")
                .in(Locale.of("de", "AT"), "Betrag AT");
        assertThat(twoRegions.resolve(Locale.GERMANY)).as("of two regions the first by tag").isEqualTo("Betrag AT");
        LocalizedText replaced = text.in(Locale.GERMAN, "Summe");
        assertThat(replaced.resolve(Locale.GERMAN)).isEqualTo("Summe");
        assertThat(text.resolve(Locale.GERMAN)).as("the old one is unchanged").isEqualTo("Betrag");
    }

    /** A measure taken into a virtual cube shows the caption it has in its own cube. */
    @Test
    void aMeasureInAVirtualCubeShowsTheCaptionOfItsCube() {
        CatalogDef catalog = Olap.catalog("Shop")
                .cube("Sales", c -> c.measure("Amount", m -> m.caption("Betrag")).measure("Units"))
                .virtualCube("Both", v -> v.cube("Sales").measure("Sales", "Amount").measure("Sales", "Units"))
                .build();
        try (World world = World.of(catalog, store -> store.fact("Sales").value("Amount", 10).value("Units", 1).add())) {
            var result = world.run("WITH MEMBER [Measures].[A] AS '[Measures].[Amount].Caption' "
                    + "MEMBER [Measures].[U] AS '[Measures].[Units].Caption' SELECT {[Measures].[A], [Measures].[U]} ON 0 FROM [Both]");
            assertThatMdx(result).cell(on("Measures", "A")).hasValue("Betrag");
            assertThatMdx(result).cell(on("Measures", "U")).hasValue("Units");
        }
    }

    /**
     * A localized caption looked up through the metadata: the exact locale before the language, the language before
     * another region of it (Analysis Services: fr-CA finds fr-FR), and without a match the caption itself answers. An
     * annotation written as caption.de_DE is such an entry.
     */
    @Test
    void aCaptionLookedUpThroughTheMetadataPrefersTheExactLocale() {
        CatalogDef catalog = Olap.catalog("Shop")
                .cube("Sales", c -> c.caption("Sales").caption(Locale.GERMAN, "Verkauf").meta("caption.de_AT", "Absatz")
                        .measure("Amount"))
                .cube("Stock", c -> c.caption("Stock").caption(Locale.GERMANY, "Lager DE").measure("Pieces"))
                .build();
        try (World world = World.of(catalog, store -> store.fact("Sales").value("Amount", 1).add()
                .fact("Stock").value("Pieces", 1).add())) {
            var caption = OlapElement.LocalizedProperty.CAPTION;
            var sales = world.cube("Sales");
            assertThat(sales.getLocalized(caption, Locale.of("de", "AT"))).as("the annotation, exact").isEqualTo("Absatz");
            assertThat(sales.getLocalized(caption, Locale.GERMANY)).as("the language").isEqualTo("Verkauf");
            assertThat(sales.getLocalized(caption, Locale.GERMAN)).isEqualTo("Verkauf");
            assertThat(sales.getLocalized(caption, Locale.FRENCH)).as("no match: the caption").isEqualTo("Sales");
            assertThat(sales.getLocalized(caption, Locale.of("de", "CH"))).as("the language before another region")
                    .isEqualTo("Verkauf");
            assertThat(world.cube("Stock").getLocalized(caption, Locale.GERMAN))
                    .as("the language in another region").isEqualTo("Lager DE");
            assertThat(world.cube("Stock").getLocalized(caption, Locale.of("de", "AT")))
                    .as("another region of the language").isEqualTo("Lager DE");
        }
    }
}
