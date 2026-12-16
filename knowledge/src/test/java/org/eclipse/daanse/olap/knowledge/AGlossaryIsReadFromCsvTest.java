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
package org.eclipse.daanse.olap.knowledge;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import java.io.IOException;
import java.io.StringReader;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.eclipse.daanse.olap.knowledge.CatalogKnowledge.About;
import org.eclipse.daanse.olap.knowledge.CatalogKnowledge.Binding;
import org.eclipse.daanse.olap.knowledge.CatalogKnowledge.Container;
import org.eclipse.daanse.olap.knowledge.CatalogKnowledge.ContainerKind;
import org.eclipse.daanse.olap.knowledge.CatalogKnowledge.ElementType;
import org.eclipse.daanse.olap.knowledge.CatalogKnowledge.Target;
import org.eclipse.daanse.olap.knowledge.CatalogKnowledge.Term;
import org.junit.jupiter.api.Test;

/**
 * A glossary kept as a spreadsheet becomes the terms of a catalog or of a knowledge package: one row per term, the
 * columns named in the first row. The words of a weather station's network, in German with semicolons as a German
 * spreadsheet saves them, and in two languages with commas.
 */
class AGlossaryIsReadFromCsvTest {

    private static final GlossaryImport.Glossary WEATHER = new GlossaryImport.Glossary("weather", "Wetterwörter", "de",
            "CC-BY-4.0");

    private static CatalogKnowledge read(String csv, GlossaryImport.Glossary glossary) throws IOException {
        return GlossaryImport.csv(new StringReader(csv), glossary, new CatalogKnowledge.Builder()).build();
    }

    @Test
    void oneLanguageIsOneGlossaryWithItsLicenceAndTheRelationsOfItsTerms() throws IOException {
        CatalogKnowledge known = read("""
                term;definition;preferred;abbreviation;broader;cube;element
                Niederschlag;"Wasser, das fällt; als Regen oder Schnee.";;;;Stations;[Measures].[Precipitation]
                NS;;Niederschlag;ja;;;
                Regen;Flüssiger Niederschlag.;;;Niederschlag;;
                """, WEATHER);

        assertThat(known.containers()).as("one glossary, under the id it was read as")
                .containsExactly(new Container("weather", ContainerKind.GLOSSARY, "Wetterwörter", "de", null,
                        List.of("weather:de:Niederschlag", "weather:de:NS", "weather:de:Regen"), "CC-BY-4.0", null,
                        null));
        Map<String, Term> terms = new HashMap<>();
        known.terms().forEach(term -> terms.put(term.text(), term));
        assertThat(terms.get("Niederschlag").definition()).as("a quoted value keeps its separators")
                .isEqualTo("Wasser, das fällt; als Regen oder Schnee.");
        assertThat(terms.get("Niederschlag").narrower()).as("the narrower term").containsExactly("weather:de:Regen");
        assertThat(terms.get("NS")).as("the abbreviation, pointing to the term to say instead")
                .extracting(Term::preferred, Term::abbreviation).containsExactly("weather:de:Niederschlag", true);
        assertThat(known.abouts()).as("what a term is about").extracting(About::id, About::target)
                .containsExactly(tuple("weather:de:Niederschlag",
                        Target.in("Stations", ElementType.MEASURE, "[Measures].[Precipitation]")));
    }

    @Test
    void severalLanguagesLieInADomainAndAreImportedByItsId() throws IOException {
        CatalogKnowledge words = read("""
                id,term,language,definition,preferred
                rain-de,Regen,de,Flüssiger Niederschlag.,
                rain-en,rain,en,Liquid precipitation.,
                shower,shower,en,"Rain that comes and goes, briefly.",
                drizzle,drizzle,en,,rain
                """, new GlossaryImport.Glossary("weather", "Weather words", null, "dl-de/by-2-0"));

        assertThat(words.containers()).as("a domain and a glossary per language")
                .extracting(Container::id, Container::kind, Container::language, Container::parent,
                        Container::licence)
                .containsExactly(tuple("weather", ContainerKind.DOMAIN, null, null, "dl-de/by-2-0"),
                        tuple("weather:de", ContainerKind.GLOSSARY, "de", "weather", "dl-de/by-2-0"),
                        tuple("weather:en", ContainerKind.GLOSSARY, "en", "weather", "dl-de/by-2-0"));
        assertThat(words.terms()).as("a preferred term named by its text in the same language")
                .filteredOn(term -> term.id().equals("drizzle")).extracting(Term::preferred).containsExactly("rain-en");

        CatalogKnowledge station = new CatalogKnowledge.Builder()
                .imports("words", "weather", Target.catalog("Station")).build()
                .importing(Map.of("words", words)::get);
        assertThat(station.terms()).as("every word of both languages").hasSize(4);
        assertThat(station.bindings()).as("bound where imported").extracting(Binding::container, Binding::target)
                .containsExactly(tuple("weather", Target.catalog("Station")));
        assertThat(station.containers()).as("the copies name the file they came from")
                .extracting(Container::importedFrom).containsOnly("words");
    }

    @Test
    void aRowThatCannotBeReadIsNamed() {
        assertThatThrownBy(() -> read("term;meaning\nRegen;Wasser\n", WEATHER)).as("a column of another name")
                .hasMessageContaining("meaning");
        assertThatThrownBy(() -> read("term;preferred\nRegen;\nNiesel;Sprühregen\n", WEATHER))
                .as("a preferred term not in the file").hasMessageContaining("row 3")
                .hasMessageContaining("Sprühregen");
        assertThatThrownBy(() -> read("term;cube;element\nTemperatur;Stations;[Sensor].[Sensor]\n", WEATHER))
                .as("an element that is no measure and names no type").hasMessageContaining("needs its type");
    }
}
