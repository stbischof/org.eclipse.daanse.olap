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
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;

/**
 * With the world ledger on, a world writes each query it runs as one line: the test that asked it, the art, the MDX,
 * its question or the reason it has none, and the answer -- the members of the axes and every cell -- or the failure;
 * after its first query it writes its catalog. With the guard on, a query without question or reason fails.
 */
@Isolated
class AWorldWritesWhatItAskedTest {

    private static final String BY_COUNTRY = "SELECT {[Measures].[Amount]} ON 0, [Store].[Store].[Country].Members ON 1"
            + " FROM [Sales]";

    private static List<String> lines(Path dir) throws Exception {
        try (Stream<Path> files = Files.list(dir)) {
            return files.flatMap(f -> {
                try {
                    return Files.readAllLines(f).stream();
                } catch (java.io.IOException e) {
                    throw new java.io.UncheckedIOException(e);
                }
            }).toList();
        }
    }

    @Test
    void aQueryIsWrittenWithItsQuestionAnswerAndCatalog(@TempDir Path dir) throws Exception {
        System.setProperty(WorldLedger.PROPERTY, dir.toString());
        try (World world = Shop.world()) {
            world.run(Ask.of("Amount by country", "Show the Amount of each country, the countries in the rows.",
                    "amount per country", BY_COUNTRY));
            world.run(Ask.skip("an error on purpose", "SELECT {[Measures].[Nowhere]} ON 0 FROM [Sales]"));
        } finally {
            System.clearProperty(WorldLedger.PROPERTY);
        }
        List<String> lines = lines(dir);
        assertThat(lines).hasSize(3);
        assertThat(lines.get(0))
                .startsWith("{\"record\":\"query\",\"class\":\"" + getClass().getName()
                        + "\",\"method\":\"aQueryIsWrittenWithItsQuestionAnswerAndCatalog\",\"art\":\"PROVIDER\"")
                .contains("\"question\":{\"short\":\"Amount by country\",\"long\":\"Show the Amount of each country,"
                        + " the countries in the rows.\",\"typed\":\"amount per country\",\"language\":\"en\"}")
                .contains("{\"uniqueName\":\"[Measures].[Amount]\",\"name\":\"Amount\",\"caption\":\"Amount\"}")
                .contains("{\"at\":[0,0],\"value\":30")
                .contains("{\"at\":[0,1],\"value\":40");
        assertThat(lines.get(1)).startsWith("{\"record\":\"catalog\"").contains("\"art\":\"PROVIDER\"")
                .contains("\"format\":\"daanse.olap-context/1\"").contains("\"uniqueName\":\"[Store].[Store].[City]\"")
                // what a question that names no measure, or only the dimension, is answered by
                .contains("\"defaultMeasure\":\"[Measures].[Amount]\"")
                .contains("\"defaultHierarchy\":\"[Store].[Store]\"")
                // two countries of stored members: the calculated measure is no member of a level
                .contains("\"uniqueName\":\"[Store].[Store].[Country]\",\"caption\":\"Country\",\"description\":null,"
                        + "\"number\":1,\"cardinality\":2,\"isAll\":false");
        assertThat(lines.get(2)).contains("\"skip\":\"an error on purpose\"").contains("\"failure\":[")
                .doesNotContain("\"result\"");
    }

    /** The words of the catalog stand in its line as the server's terms rowset gives them, one row per element. */
    @Test
    void theCatalogLineCarriesItsTermsAsTheTermsRowsetGivesThem(@TempDir Path dir) throws Exception {
        System.setProperty(WorldLedger.PROPERTY, dir.toString());
        org.eclipse.daanse.olap.knowledge.CatalogKnowledge.Target amount = org.eclipse.daanse.olap.knowledge
                .CatalogKnowledge.Target.in("Sales", org.eclipse.daanse.olap.knowledge.CatalogKnowledge.ElementType.MEASURE,
                        "[Measures].[Amount]");
        try (World world = World.of(org.eclipse.daanse.olap.metadata.Olap.catalog("Shop")
                .cube("Sales", c -> c.measure("Amount"))
                .knowledge(k -> k
                        .term(new org.eclipse.daanse.olap.knowledge.CatalogKnowledge.Term("takings", "takings", "en",
                                "Shop words", "Money taken at the tills.", null, null, null, false, List.of(),
                                List.of(), List.of()), amount)
                        .term(new org.eclipse.daanse.olap.knowledge.CatalogKnowledge.Term("till money", "till money",
                                "en", "Shop words", null, null, null, "takings", false, List.of(), List.of(),
                                List.of())))
                .build(), store -> store.fact("Sales").value("Amount", 7).add())) {
            world.run(Ask.of("Takings", "How much money did the shop take?", "takings",
                    "SELECT {[Measures].[Amount]} ON 0 FROM [Sales]"));
        } finally {
            System.clearProperty(WorldLedger.PROPERTY);
        }
        String catalog = lines(dir).stream().filter(l -> l.startsWith("{\"record\":\"catalog\"")).findFirst()
                .orElseThrow();
        assertThat(catalog).contains("\"terms\":[{\"CATALOG_NAME\":\"Shop\",\"CUBE_NAME\":\"Sales\","
                + "\"ELEMENT_TYPE\":\"measure\",\"ELEMENT_UNIQUE_NAME\":\"[Measures].[Amount]\","
                + "\"REACHED_BY\":\"DIRECT\",\"TERM_ID\":\"takings\",\"TERM\":\"takings\",\"LANGUAGE\":\"en\","
                + "\"GLOSSARY_NAME\":\"Shop words\",\"TERM_KIND\":\"preferred\","
                + "\"DEFINITION\":\"Money taken at the tills.\"}")
                .contains("\"REACHED_BY\":\"TERM\",\"TERM_ID\":\"till money\",\"TERM\":\"till money\"")
                .contains("\"TERM_KIND\":\"alternative\",\"PREFERRED_TERM_ID\":\"takings\"");
    }

    /**
     * The texts of the catalog stand in its line as the server's descriptions rowset gives them: the handbook's chapter
     * and its section, each with the element it is found for.
     */
    @Test
    void theCatalogLineCarriesItsTextsAsTheDescriptionsRowsetGivesThem(@TempDir Path dir) throws Exception {
        System.setProperty(WorldLedger.PROPERTY, dir.toString());
        org.eclipse.daanse.olap.knowledge.CatalogKnowledge.Target shop = org.eclipse.daanse.olap.knowledge
                .CatalogKnowledge.Target.catalog("Shop");
        try (World world = World.of(org.eclipse.daanse.olap.metadata.Olap.catalog("Shop")
                .cube("Sales", c -> c.measure("Amount"))
                .knowledge(k -> k
                        .description(new org.eclipse.daanse.olap.knowledge.CatalogKnowledge.Description("handbook", null, 0,
                                "Handbook", "chapter", "en", "How to read the shop.", List.of()), shop)
                        .description(new org.eclipse.daanse.olap.knowledge.CatalogKnowledge.Description("tills", "handbook", 1,
                                "Tills", "section", "en", "The amount is what the tills took.", List.of())))
                .build(), store -> store.fact("Sales").value("Amount", 7).add())) {
            world.run(Ask.of("Takings", "How much money did the shop take?", "takings",
                    "SELECT {[Measures].[Amount]} ON 0 FROM [Sales]"));
        } finally {
            System.clearProperty(WorldLedger.PROPERTY);
        }
        String catalog = lines(dir).stream().filter(l -> l.startsWith("{\"record\":\"catalog\"")).findFirst()
                .orElseThrow();
        assertThat(catalog).contains("\"texts\":[{\"CATALOG_NAME\":\"Shop\",\"ELEMENT_TYPE\":\"catalog\","
                + "\"ELEMENT_UNIQUE_NAME\":\"Shop\",\"REACHED_BY\":\"DIRECT\",\"DESCRIPTION_ID\":\"handbook\","
                + "\"ORDINAL\":0,\"DESCRIPTION_NAME\":\"Handbook\",\"DESCRIPTION_TYPE\":\"chapter\","
                + "\"LANGUAGE\":\"en\",\"BODY\":\"How to read the shop.\"}")
                .contains("\"DESCRIPTION_ID\":\"tills\",\"PARENT_DESCRIPTION_ID\":\"handbook\",\"ORDINAL\":1");
    }

    @Test
    void aCatalogWithoutWordsWritesNoTerms(@TempDir Path dir) throws Exception {
        System.setProperty(WorldLedger.PROPERTY, dir.toString());
        try (World world = Shop.world()) {
            world.run(Ask.of("Amount by country", "Show the Amount of each country.", BY_COUNTRY));
        } finally {
            System.clearProperty(WorldLedger.PROPERTY);
        }
        assertThat(lines(dir)).filteredOn(l -> l.startsWith("{\"record\":\"catalog\"")).singleElement()
                .asString().doesNotContain("\"terms\"");
    }

    @Test
    void withoutTheLedgerNothingIsWritten(@TempDir Path dir) throws Exception {
        try (World world = Shop.world()) {
            assertThat(world.run(Ask.of("Amount by country", "Show the Amount of each country.", BY_COUNTRY))
                    .succeeded()).isTrue();
        }
        try (Stream<Path> files = Files.list(dir)) {
            assertThat(files).isEmpty();
        }
    }

    @Test
    void theGuardRefusesAQueryWithoutQuestionOrReason(@TempDir Path dir) {
        System.setProperty(WorldLedger.QUESTIONS, "required");
        try (World world = Shop.world()) {
            assertThatThrownBy(() -> world.run(BY_COUNTRY)).isInstanceOf(AssertionError.class)
                    .hasMessageContaining("says what it asks");
            assertThat(world.run(Ask.skip("a check of the engine", BY_COUNTRY)).succeeded()).isTrue();
        } finally {
            System.clearProperty(WorldLedger.QUESTIONS);
        }
    }

    @Test
    @NoQuestion("a check of the kit")
    void aTestMarkedWithoutQuestionPassesTheGuard() {
        System.setProperty(WorldLedger.QUESTIONS, "required");
        try (World world = Shop.world()) {
            assertThat(world.run(BY_COUNTRY).succeeded()).isTrue();
        } finally {
            System.clearProperty(WorldLedger.QUESTIONS);
        }
    }

    /**
     * A question with a quiz runs its other answers when the world closes and writes them in one line after the
     * question: each with what it gave in words, its kind of mistake, the engine's message where it failed, and its
     * answer where it gave one.
     */
    @Test
    void aQuizIsWrittenWithEveryAnswerWhenTheWorldCloses(@TempDir Path dir) throws Exception {
        String cities = "SELECT {[Measures].[Amount]} ON 0, [Store].[Store].[City].Members ON 1 FROM [Sales]";
        String invented = "SELECT {[Measures].[Amount]} ON 0, LastCountries([Store].[Store]) ON 1 FROM [Sales]";
        String largestFirst = "SELECT {[Measures].[Amount]} ON 0, Order([Store].[Store].[Country].Members,"
                + " [Measures].[Amount], BDESC) ON 1 FROM [Sales]";
        System.setProperty(WorldLedger.PROPERTY, dir.toString());
        try (World world = Shop.world()) {
            world.run(Ask.of("Amount by country", "Show the Amount of each country, the countries in the rows.",
                    BY_COUNTRY).explained("The countries are the top level of the stores.")
                    .counter(ErrorKind.CHILDREN_FOR_DESCENDANTS)
                    .wrong(ErrorKind.WRONG_LEVEL, cities, "The cities are one level below the countries.")
                    .wrong(ErrorKind.INVENTED_FUNCTION, invented, "There is no function LastCountries.")
                    .acceptable(ErrorKind.MISSING_ORDER, largestFirst, "An order the question does not ask for."));
        } finally {
            System.clearProperty(WorldLedger.PROPERTY);
        }
        List<String> lines = lines(dir);
        assertThat(lines).hasSize(3);
        assertThat(lines.get(2)).startsWith("{\"record\":\"quiz\",\"class\":\"" + getClass().getName()
                + "\",\"method\":\"aQuizIsWrittenWithEveryAnswerWhenTheWorldCloses\",\"art\":\"PROVIDER\","
                + "\"mdx\":\"" + BY_COUNTRY + "\",\"quiz\":{\"question\":\"Show the Amount of each country, the countries"
                + " in the rows.\",\"language\":\"en\",\"answers\":[{\"correct\":\"true\","
                + "\"counter\":\"children-for-descendants\"")
                .contains("\"result\":\"DE 30; FR 40\",\"explanation\":\"The countries are the top level of the"
                        + " stores.\",\"grid\":{\"axes\":")
                .contains("{\"correct\":\"false\",\"error\":\"wrong-level\",\"mdx\":\"" + cities
                        + "\",\"result\":\"Berlin 10; Jena 20; Paris 40\",\"explanation\":\"The cities are one level"
                        + " below the countries.\",\"grid\":{")
                .contains("{\"correct\":\"false\",\"error\":\"invented-function\",\"mdx\":\"" + invented
                        + "\",\"result\":\"fails\",\"message\":\"")
                .contains("LastCountries")
                .contains("{\"correct\":\"acceptable\",\"error\":\"missing-order\"")
                .contains("\"result\":\"FR 40; DE 30\"")
                .endsWith("}]}}");
    }

    /**
     * A question may counter several kinds and have a second right statement: the right answer names its first
     * counter as before and all of them in a list, the second right statement is written as a right answer of no kind,
     * and the answers of the new kinds fail as their kinds do.
     */
    @Test
    void aSecondRightStatementAndSeveralCountersAreWritten(@TempDir Path dir) throws Exception {
        String ancestor = "SELECT {[Measures].[Amount]} ON 0, {Ancestor([Store].[Store].[DE].[Jena],"
                + " [Store].[Store].[Country])} ON 1 FROM [Sales]";
        String parent = "SELECT {[Measures].[Amount]} ON 0, {[Store].[Store].[DE].[Jena].Parent} ON 1 FROM [Sales]";
        String expanded = ancestor.replace("[Jena]", "[Jena City]");
        String invented = ancestor.replace("[Country]", "[Land]");
        System.setProperty(WorldLedger.PROPERTY, dir.toString());
        try (World world = Shop.world()) {
            world.run(Ask.of("The country of Jena", "Which country does Jena lie in? Show its Amount.", ancestor)
                    .explained("A city lies in the country above it.")
                    .counter(ErrorKind.WRONG_LEVEL).counter(ErrorKind.MEMBER_FORM)
                    .alsoRight(parent, "The parent of a city is its country.")
                    .wrong(ErrorKind.MEMBER_FORM, expanded, "The catalog writes Jena.").toward("expanded")
                    .wrong(ErrorKind.INVENTED_LEVEL, invented, "There is no level Land."));
        } finally {
            System.clearProperty(WorldLedger.PROPERTY);
        }
        List<String> lines = lines(dir);
        assertThat(lines).hasSize(3);
        assertThat(lines.get(2)).contains("\"answers\":[{\"correct\":\"true\",\"counter\":\"wrong-level\","
                + "\"counters\":[\"wrong-level\",\"member-form\"],\"mdx\":\"" + ancestor + "\",\"result\":\"DE 30\"")
                .contains("{\"correct\":\"true\",\"mdx\":\"" + parent + "\",\"result\":\"DE 30\",\"explanation\":"
                        + "\"The parent of a city is its country.\"")
                .contains("{\"correct\":\"false\",\"error\":\"member-form\",\"direction\":\"expanded\",\"mdx\":\""
                        + expanded + "\",\"result\":\"fails\"")
                .contains("{\"correct\":\"false\",\"error\":\"invented-level\",\"mdx\":\"" + invented
                        + "\",\"result\":\"fails\"");
    }

    /** A question says the language it is written in, and its quiz is written with it; English where it says none. */
    @Test
    void aQuizIsWrittenWithTheLanguageOfItsQuestion(@TempDir Path dir) throws Exception {
        String cities = "SELECT {[Measures].[Amount]} ON 0, [Store].[Store].[City].Members ON 1 FROM [Sales]";
        System.setProperty(WorldLedger.PROPERTY, dir.toString());
        try (World world = Shop.world()) {
            world.run(Ask.of("Betrag je Land", "Zeige den Betrag jedes Landes, die Länder untereinander.", BY_COUNTRY)
                    .writtenIn("de").explained("Die Länder sind die oberste Ebene der Filialen.")
                    .wrong(ErrorKind.WRONG_LEVEL, cities, "Die Städte liegen eine Ebene unter den Ländern."));
            world.run(Ask.of("Amount by city", "Show the Amount of each city, the cities in the rows.", cities)
                    .explained("The cities are the level below the countries.")
                    .wrong(ErrorKind.WRONG_LEVEL, BY_COUNTRY, "The countries are one level above the cities."));
        } finally {
            System.clearProperty(WorldLedger.PROPERTY);
        }
        List<String> quizzes = lines(dir).stream().filter(line -> line.startsWith("{\"record\":\"quiz\"")).toList();
        assertThat(quizzes).hasSize(2);
        assertThat(quizzes.get(0)).as("the German question").contains("\"mdx\":\"" + BY_COUNTRY + "\",\"quiz\":{")
                .contains("\"question\":\"Zeige den Betrag jedes Landes, die Länder untereinander.\","
                        + "\"language\":\"de\",");
        assertThat(quizzes.get(1)).as("the English question").contains("\"mdx\":\"" + cities + "\",\"quiz\":{")
                .contains("\"question\":\"Show the Amount of each city, the cities in the rows.\","
                        + "\"language\":\"en\",");
    }

    /** The line of a query says the language its question is written in; English where the question says none. */
    @Test
    void aQueryIsWrittenWithTheLanguageOfItsQuestion(@TempDir Path dir) throws Exception {
        String cities = "SELECT {[Measures].[Amount]} ON 0, [Store].[Store].[City].Members ON 1 FROM [Sales]";
        System.setProperty(WorldLedger.PROPERTY, dir.toString());
        try (World world = Shop.world()) {
            world.run(Ask.of("Betrag je Land", "Zeige den Betrag jedes Landes, die Länder untereinander.", BY_COUNTRY)
                    .writtenIn("de"));
            world.run(Ask.of("Amount by city", "Show the Amount of each city, the cities in the rows.", cities));
        } finally {
            System.clearProperty(WorldLedger.PROPERTY);
        }
        List<String> queries = lines(dir).stream().filter(line -> line.startsWith("{\"record\":\"query\"")).toList();
        assertThat(queries).hasSize(2);
        assertThat(queries.get(0)).as("the German question")
                .contains("\"question\":{\"short\":\"Betrag je Land\",\"long\":\"Zeige den Betrag jedes Landes, die"
                        + " Länder untereinander.\",\"language\":\"de\"}");
        assertThat(queries.get(1)).as("the English question")
                .contains("\"question\":{\"short\":\"Amount by city\",\"long\":\"Show the Amount of each city, the"
                        + " cities in the rows.\",\"language\":\"en\"}");
    }

    /** A second right statement gives what the right one gives, and answers; else the world fails when it closes. */
    @Test
    void aSecondRightStatementThatGivesAnotherResultFailsTheWorld() {
        String cities = "SELECT {[Measures].[Amount]} ON 0, [Store].[Store].[City].Members ON 1 FROM [Sales]";
        String nowhere = "SELECT {[Measures].[Amount]} ON 0, {[Store].[Store].[Nowhere]} ON 1 FROM [Sales]";
        World world = Shop.world();
        world.run(Ask.of("Amount by country", "Show the Amount of each country.", BY_COUNTRY)
                .explained("The countries are the top level.")
                .alsoRight(cities, "Not the same at all.")
                .alsoRight(nowhere, "Fails."));

        assertThatThrownBy(world::close).isInstanceOf(AssertionError.class)
                .hasMessageContaining("the second right statement gives Berlin 10; Jena 20; Paris 40 where the right"
                        + " one gives DE 30; FR 40")
                .hasMessageContaining("a second right statement answers; this one fails");
    }

    /** A question of structure is answered by the unique names of its members, and the ledger writes them. */
    @Test
    void aQuestionOfStructureIsAnsweredByUniqueNames(@TempDir Path dir) throws Exception {
        String children = "SELECT {[Measures].[Amount]} ON 0, [Store].[Store].[DE].Children ON 1 FROM [Sales]";
        String twoDown = "SELECT {[Measures].[Amount]} ON 0, Descendants([Store].[Store].[DE],"
                + " [Store].[Store].[City]) ON 1 FROM [Sales]";
        System.setProperty(WorldLedger.PROPERTY, dir.toString());
        try (World world = Shop.world()) {
            world.run(Ask.of("The cities of Germany", "Which cities lie directly in Germany? Show their Amount.",
                    children).byUniqueName().explained("The cities are the level below the countries.")
                    .wrong(ErrorKind.WRONG_LEVEL, BY_COUNTRY, "The countries are the level above.").toward("coarser")
                    .acceptable(ErrorKind.CHILDREN_FOR_DESCENDANTS, twoDown, "One level down is the same here."));
        } finally {
            System.clearProperty(WorldLedger.PROPERTY);
        }
        assertThat(lines(dir).get(2)).contains("\"result\":\"[Store].[Store].[DE].[Berlin] 10;"
                + " [Store].[Store].[DE].[Jena] 20\"").contains("\"result\":\"[Store].[Store].[DE] 30;"
                        + " [Store].[Store].[FR] 40\"");
    }

    /**
     * A wrong answer that gives what the right one gives shows no mistake: the world fails when it closes, the ledger
     * off or on, and says which answer.
     */
    @Test
    void aWrongAnswerThatGivesTheRightResultFailsTheWorld() {
        String sameOrder = "SELECT {[Measures].[Amount]} ON 0, Order([Store].[Store].[Country].Members,"
                + " [Measures].[Amount], BASC) ON 1 FROM [Sales]";
        World world = Shop.world();
        world.run(Ask.of("Amount by country", "Show the Amount of each country.", BY_COUNTRY)
                .explained("The countries are the top level.")
                .wrong(ErrorKind.MISSING_ORDER, sameOrder, "Ordered by the amount."));

        assertThatThrownBy(world::close).isInstanceOf(AssertionError.class)
                .hasMessageContaining("the wrong answer (missing-order) gives what the right one gives -- DE 30; FR 40")
                .hasMessageContaining(sameOrder);
    }

    /**
     * An answer that the parser refuses is no statement a reader would write, and an answer of a kind that fails by its
     * nature must fail: both are said in the one failure of the world.
     */
    @Test
    void anAnswerTheParserRefusesOrThatAnswersAgainstItsKindFailsTheWorld() {
        String broken = "SELECT {[Measures].[Amount]} ON ON 0 FROM [Sales]";
        String answers = "SELECT {[Measures].[Amount]} ON 0, [Store].[Store].[City].Members ON 1 FROM [Sales]";
        World world = Shop.world();
        world.run(Ask.of("Amount by country", "Show the Amount of each country.", BY_COUNTRY)
                .explained("The countries are the top level.")
                .wrong(ErrorKind.WRONG_LEVEL, broken, "Written twice.")
                .wrong(ErrorKind.INVENTED_FUNCTION, answers, "No function is invented here."));

        assertThatThrownBy(world::close).isInstanceOf(AssertionError.class)
                .hasMessageContaining("the answer (wrong-level) fails in the parser")
                .hasMessageContaining("an answer of kind invented-function fails by its kind; this one answered"
                        + " Berlin 10; Jena 20; Paris 40");
    }

    /** A question with a quiz is a question that answers. */
    @Test
    void aQuestionWithAQuizThatFailsFailsAtOnce() {
        try (World world = Shop.world()) {
            assertThatThrownBy(() -> world.run(Ask.of("Nowhere", "Show the nowhere.",
                    "SELECT {[Measures].[Nowhere]} ON 0 FROM [Sales]")
                    .wrong(ErrorKind.WRONG_MEASURE, BY_COUNTRY, "Another measure."))).isInstanceOf(AssertionError.class)
                    .hasMessageContaining("a question with a quiz answers; this one fails");
        }
    }

    /** The level of a catalog line as its text stands there: from its unique name to the end of its members. */
    private static String level(String catalog, String uniqueName) {
        int at = catalog.indexOf("\"uniqueName\":\"" + uniqueName + "\"");
        assertThat(at).as("the level " + uniqueName + " in the catalog line").isNotNegative();
        return catalog.substring(at, catalog.indexOf("\"membersTruncated\"", at));
    }

    /** The unique names a list of a level holds: its samples, or the first of its members. */
    private static List<String> names(String level, String list, int limit) {
        String from = level.substring(level.indexOf("\"" + list + "\":[") + list.length() + 4);
        java.util.regex.Matcher name = java.util.regex.Pattern
                .compile(list.equals("members") ? "\\{\"uniqueName\":\"([^\"]*)\"" : "\"([^\"]*)\"").matcher(from);
        List<String> names = new java.util.ArrayList<>();
        while (names.size() < limit && name.find() && (list.equals("members") || name.start() < from.indexOf("\"]"))) {
            names.add(name.group(1));
        }
        return names;
    }

    /**
     * Each level of the catalog line says how many members it has, a time level of what kind it is, and the first two
     * members in level order: those a first-child descent reaches, then the one after it.
     */
    @Test
    void theCatalogLineNamesTheKindCountAndFirstMembersOfEachLevel(@TempDir Path dir) throws Exception {
        org.eclipse.daanse.olap.metadata.model.CatalogDef calendar = org.eclipse.daanse.olap.metadata.Olap
                .catalog("Calendar").cube("Sales", c -> c
                        .dimension("Time", d -> d.time().hierarchy(h -> h
                                .level("Year", l -> l.kind(org.eclipse.daanse.olap.metadata.model.LevelKind.TIME_YEARS))
                                .level("Month", l -> l.kind(
                                        org.eclipse.daanse.olap.metadata.model.LevelKind.TIME_MONTHS))))
                        .dimension("Store", d -> d.hierarchy(h -> h.level("City")))
                        .measure("Amount"))
                .build();
        System.setProperty(WorldLedger.PROPERTY, dir.toString());
        try (World world = World.of(calendar, store -> store
                .fact("Sales").at("Time", "2023", "M1").at("Store", "Jena").value("Amount", 1).add()
                .fact("Sales").at("Time", "2023", "M2").at("Store", "Jena").value("Amount", 2).add()
                .fact("Sales").at("Time", "2024", "M1").at("Store", "Jena").value("Amount", 3).add())) {
            world.run(Ask.skip("reads the catalog line", "SELECT FROM [Sales]"));
        } finally {
            System.clearProperty(WorldLedger.PROPERTY);
        }
        String catalog = lines(dir).stream().filter(l -> l.startsWith("{\"record\":\"catalog\"")).findFirst()
                .orElseThrow();

        String years = level(catalog, "[Time].[Time].[Year]");
        assertThat(years).contains("\"type\":\"year\",\"cardinality\":2,")
                .contains("\"sampleMembers\":[\"[Time].[Time].[2023]\",\"[Time].[Time].[2024]\"]");
        String months = level(catalog, "[Time].[Time].[Month]");
        assertThat(months).contains("\"type\":\"month\",\"cardinality\":3,");
        assertThat(names(months, "sampleMembers", 2)).as("the first two months in level order")
                .hasSize(2).isEqualTo(names(months, "members", 2));
        String cities = level(catalog, "[Store].[Store].[City]");
        assertThat(cities).as("a level of no time kind names no kind").doesNotContain("\"type\"")
                .contains("\"cardinality\":1,");
        assertThat(names(cities, "sampleMembers", 2)).as("a level of one member has one sample")
                .isEqualTo(names(cities, "members", 2)).hasSize(1);
        assertThat(catalog).as("an all level has its one member").contains("\"cardinality\":1,\"isAll\":true");
    }
}
