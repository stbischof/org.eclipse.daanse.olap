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

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;

/**
 * The export puts a world's source and what a run of it asked into one line: the rule of its Javadoc, its rows, its
 * catalog once, and per test its statements, each with its question or the reason it has none, and its runs.
 */
@Isolated
class TheWorldsExportJoinsSourcesAndLedgerTest {

    private static final String WORLD = """
            package a.b;

            /**
             * Every city counts.
             *
             * <pre>
             * sales   Jena 10
             * </pre>
             */
            class EveryCityCountsTest {

                static final String SALES = \"""
                        geo_id,amount
                        1,10
                        \""";

                private static SmallWorld world() {
                    return SmallWorld.of(s -> s).csv("sales", SALES);
                }

                /** The one city. */
                @ParameterizedTest
                @EnumSource(Art.class)
                void jenaSellsTen(Art art) {
                }

                private static void helper() {
                }
            }
            """;

    private static final String LEDGER = """
            {"record":"query","class":"a.b.EveryCityCountsTest","method":"jenaSellsTen","art":"ROLAP","mdx":"SELECT FROM [Sales]","question":{"short":"Total amount","long":"Show the total Amount over everything.","ambiguous":"which year: all"},"result":{"axes":[],"cells":[{"at":[],"value":10,"formatted":"10"}]}}
            {"record":"query","class":"a.b.EveryCityCountsTest","method":"jenaSellsTen","art":"PROVIDER","mdx":"SELECT FROM [Sales]","question":{"short":"Total amount","long":"Show the total Amount over everything.","ambiguous":"which year: all"},"result":{"axes":[],"cells":[{"at":[],"value":10,"formatted":"10"}]}}
            {"record":"query","class":"a.b.EveryCityCountsTest","method":"jenaSellsTen","art":"ROLAP","mdx":"SELECT FROM [Nowhere]","skip":"error text","failure":["no cube"]}
            {"record":"catalog","class":"a.b.EveryCityCountsTest","method":"jenaSellsTen","art":"ROLAP","context":{"format":"daanse.olap-context/1"}}
            {"record":"catalog","class":"a.b.EveryCityCountsTest","method":"jenaSellsTen","art":"PROVIDER","context":{"format":"daanse.olap-context/1"}}
            """;

    @Test
    void aWorldIsOneLineWithItsRuleRowsCatalogAndRuns(@TempDir Path dir) throws Exception {
        Path sources = dir.resolve("src");
        Files.createDirectories(sources.resolve("a/b"));
        Files.writeString(sources.resolve("a/b/EveryCityCountsTest.java"), WORLD);
        Path ledger = dir.resolve("ledger");
        Files.createDirectories(ledger);
        Files.writeString(ledger.resolve("worlds-1.jsonl"), LEDGER);
        Path out = dir.resolve("out/worlds.jsonl");

        int[] counts = WorldsExport.write(sources, ledger, out);

        // worlds, tests with MDX, runs, statements with a question, skipped, without either
        assertThat(counts).containsExactly(1, 1, 3, 1, 1, 0);
        List<String> lines = Files.readAllLines(out);
        assertThat(lines).hasSize(1);
        assertThat(lines.get(0))
                .startsWith("{\"record\":\"world\",\"class\":\"a.b.EveryCityCountsTest\",\"package\":\"a.b\"")
                .contains("\"rule\":\"Every city counts.\\n\\n<pre>\\nsales   Jena 10\\n</pre>\"")
                .contains("\"words\":\"every city counts\"")
                .contains("\"tables\":{\"sales\":\"geo_id,amount\\n1,10\\n\"}")
                // the two arts' catalogs are the same: written once
                .contains("\"catalogs\":[{\"format\":\"daanse.olap-context/1\"}]")
                .contains("\"method\":\"jenaSellsTen\",\"doc\":\"The one city.\",\"words\":\"jena sells ten\"")
                .contains("\"bothArts\":true,\"mdx\":[\"SELECT FROM [Sales]\",\"SELECT FROM [Nowhere]\"]")
                .contains("\"statements\":[{\"mdx\":\"SELECT FROM [Sales]\",\"nesting\":0,\"question\":{\"short\":\"Total amount\","
                        + "\"long\":\"Show the total Amount over everything.\",\"ambiguous\":\"which year: all\","
                        + "\"language\":\"en\"},\"runs\":[")
                .contains("{\"mdx\":\"SELECT FROM [Nowhere]\",\"nesting\":0,\"skip\":\"error text\",\"runs\":[")
                .contains("\"catalog\":0")
                .doesNotContain("helper");
    }

    /** With the worlds' tables of topics beside their sources, a world gets its topic and use, and tags.jsonl. */
    @Test
    void aWorldGetsItsTopicAndUseAndTheTagsAreCounted(@TempDir Path dir) throws Exception {
        Path sources = dir.resolve("java");
        Files.createDirectories(sources.resolve("a/b"));
        Files.writeString(sources.resolve("a/b/EveryCityCountsTest.java"), WORLD);
        Path tags = dir.resolve("resources/world-tags");
        Files.createDirectories(tags);
        Files.writeString(tags.resolve("topics.tsv"), "# topic\tsentence\nfunction\tFunctions.\n"
                + "function/aggregate\tAdding up over a set.\n");
        Files.writeString(tags.resolve("areas.tsv"), "b\tfunction/aggregate\n");
        Path ledger = dir.resolve("ledger");
        Files.createDirectories(ledger);
        Files.writeString(ledger.resolve("worlds-1.jsonl"), LEDGER.replace(
                "\"mdx\":\"SELECT FROM [Sales]\",\"question\"",
                "\"mdx\":\"SELECT FROM [Sales]\",\"functions\":[\"Sum\",\"Members\"],\"groups\":[\"aggregate\",\"set\"],\"question\""));
        Path out = dir.resolve("out/worlds.jsonl");

        WorldsExport.write(sources, ledger, out);

        assertThat(Files.readAllLines(out).get(0)).contains("\"topic\":\"function/aggregate\",\"use\":\"question\"")
                .contains("\"functions\":[\"Sum\",\"Members\"],\"groups\":[\"aggregate\",\"set\"]");
        assertThat(Files.readAllLines(out.resolveSibling("tags.jsonl"))).contains(
                "{\"facet\":\"topic\",\"value\":\"function/aggregate\",\"parent\":\"function\","
                        + "\"sentence\":\"Adding up over a set.\",\"worlds\":1}",
                "{\"facet\":\"use\",\"value\":\"question\",\"worlds\":1}",
                "{\"facet\":\"function\",\"value\":\"Sum\",\"statements\":1}",
                "{\"facet\":\"group\",\"value\":\"set\",\"statements\":1}");
    }

    /**
     * A class among the worlds' sources that opened no catalog, asked no statement and stands in no area of the tables
     * is a check over the worlds, not a world: it gets no line. A world of an area whose catalog was refused keeps its
     * line, though it opened no catalog and asked nothing either.
     */
    @Test
    void aCheckOverTheWorldsIsNoWorld(@TempDir Path dir) throws Exception {
        Path sources = dir.resolve("java");
        Files.createDirectories(sources.resolve("a/b"));
        Files.writeString(sources.resolve("a/b/EveryCityCountsTest.java"), WORLD);
        Files.writeString(sources.resolve("a/b/ACatalogWithoutACubeIsRefusedTest.java"), """
                package a.b;

                /** A catalog without a cube is refused. */
                class ACatalogWithoutACubeIsRefusedTest {

                    /** The start refuses it. */
                    @Test
                    void isRefused() {
                    }
                }
                """);
        Files.writeString(sources.resolve("a/EveryAreaHasATopicTest.java"), """
                package a;

                /** Every area of the worlds has a topic. */
                class EveryAreaHasATopicTest {

                    /** Each area. */
                    @Test
                    void eachArea() {
                    }
                }
                """);
        Path tags = dir.resolve("resources/world-tags");
        Files.createDirectories(tags);
        Files.writeString(tags.resolve("topics.tsv"), "function\tFunctions.\n");
        Files.writeString(tags.resolve("areas.tsv"), "b\tfunction\n");
        Path ledger = dir.resolve("ledger");
        Files.createDirectories(ledger);
        Files.writeString(ledger.resolve("worlds-1.jsonl"), LEDGER);
        Path out = dir.resolve("out/worlds.jsonl");

        int[] counts = WorldsExport.write(sources, ledger, out);

        assertThat(counts[0]).as("worlds written").isEqualTo(2);
        assertThat(Files.readAllLines(out)).as("the classes of the lines")
                .extracting(line -> line.substring(0, line.indexOf(",\"package\"")))
                .containsExactly("{\"record\":\"world\",\"class\":\"a.b.ACatalogWithoutACubeIsRefusedTest\"",
                        "{\"record\":\"world\",\"class\":\"a.b.EveryCityCountsTest\"");
    }

    /**
     * A world that names a catalog class of its package with a link says that class's Javadoc after its own; a linked
     * class that asks something itself, or one of another package, adds nothing.
     */
    @Test
    void aWorldsRuleCarriesTheJavadocOfTheCatalogItLinks(@TempDir Path dir) throws Exception {
        Path pack = Files.createDirectories(dir.resolve("a/b"));
        Files.writeString(pack.resolve("Shop.java"), """
                package a.b;

                /**
                 * The shop: Jena and Erfurt, one amount per sale.
                 */
                final class Shop {
                }
                """);
        Files.writeString(pack.resolve("OtherWorldTest.java"), """
                package a.b;

                /** Another world. */
                class OtherWorldTest {
                    @Test
                    void asks() {
                    }
                }
                """);
        Path world = pack.resolve("EveryCityCountsTest.java");
        Files.writeString(world, """
                package a.b;

                /**
                 * Every city of {@link Shop} counts, as {@link OtherWorldTest} and {@link Missing} do;
                 * {@link Shop} once.
                 */
                class EveryCityCountsTest {
                    @Test
                    void counts() {
                    }
                }
                """);

        assertThat(WorldsExport.rule(world)).isEqualTo("Every city of {@link Shop} counts, as {@link OtherWorldTest}"
                + " and {@link Missing} do;\n{@link Shop} once.\n\nThe shop: Jena and Erfurt, one amount per sale.");
    }

    /** The quiz of the question, as the ledger writes it per art, a wrong answer of the given result. */
    private static String quizLine(String art, String wrongResult) {
        return "{\"record\":\"quiz\",\"class\":\"a.b.EveryCityCountsTest\",\"method\":\"jenaSellsTen\",\"art\":\"" + art
                + "\",\"mdx\":\"SELECT FROM [Sales]\",\"quiz\":{\"question\":\"Show the total Amount over everything.\","
                + "\"language\":\"en\",\"answers\":[{\"correct\":\"true\",\"counter\":\"measure-in-where\","
                + "\"mdx\":\"SELECT FROM [Sales]\",\"result\":\"10\",\"explanation\":\"The one city.\"},"
                + "{\"correct\":\"false\",\"error\":\"wrong-level\",\"mdx\":\"SELECT [Geo].[Country].Members ON 0 FROM"
                + " [Sales]\",\"result\":\"" + wrongResult + "\",\"explanation\":\"A country is no city.\"}]}}\n";
    }

    private static Path worldWithLedger(Path dir, String ledger) throws Exception {
        Path sources = dir.resolve("src");
        Files.createDirectories(sources.resolve("a/b"));
        Files.writeString(sources.resolve("a/b/EveryCityCountsTest.java"), WORLD);
        Path ledgerDir = dir.resolve("ledger");
        Files.createDirectories(ledgerDir);
        Files.writeString(ledgerDir.resolve("worlds-1.jsonl"), ledger);
        return sources;
    }

    /**
     * A test whose question has a quiz carries it, named as the model file names the query and with the world's use;
     * the quiz line joins no run, and the tags count the error kind.
     */
    @Test
    void aQuestionsQuizIsExportedWithItsQueryAndUse(@TempDir Path dir) throws Exception {
        Path sources = worldWithLedger(dir, LEDGER + quizLine("ROLAP", "Thuringia 10") + quizLine("PROVIDER",
                "Thuringia 10"));
        Path tags = dir.resolve("resources/world-tags");
        Files.createDirectories(tags);
        Files.writeString(tags.resolve("topics.tsv"), "function\tFunctions.\n");
        Files.writeString(tags.resolve("areas.tsv"), "b\tfunction\n");
        Path out = dir.resolve("out/worlds.jsonl");

        int[] counts = WorldsExport.write(sources, dir.resolve("ledger"), out);

        assertThat(counts).as("the quiz lines are no runs").containsExactly(1, 1, 3, 1, 1, 0);
        assertThat(Files.readAllLines(out).get(0)).contains("\"quiz\":[{\"query\":\"a.b.EveryCityCountsTest#jenaSellsTen\","
                + "\"use\":\"question\",\"question\":\"Show the total Amount over everything.\",\"language\":\"en\","
                + "\"answers\":[{\"correct\":\"true\",\"counter\":\"measure-in-where\"")
                .contains("{\"correct\":\"false\",\"error\":\"wrong-level\"");
        assertThat(Files.readAllLines(out.resolveSibling("tags.jsonl"))).contains(
                "{\"facet\":\"error\",\"value\":\"measure-in-where\",\"pairs\":0,\"counters\":1"
                        + ",\"catalogs\":0,\"fails\":0}",
                "{\"facet\":\"error\",\"value\":\"wrong-level\",\"pairs\":1,\"counters\":0"
                        + ",\"catalogs\":1,\"fails\":0}");
    }

    /** A right answer that counters several kinds counts each of them, the first named as before. */
    @Test
    void everyKindARightAnswerCountersIsCounted(@TempDir Path dir) throws Exception {
        String quiz = quizLine("PROVIDER", "Thuringia 10").replace("\"counter\":\"measure-in-where\",",
                "\"counter\":\"measure-in-where\",\"counters\":[\"measure-in-where\",\"member-form\"],");
        Path sources = worldWithLedger(dir, LEDGER + quiz);
        Path tags = dir.resolve("resources/world-tags");
        Files.createDirectories(tags);
        Files.writeString(tags.resolve("topics.tsv"), "function\tFunctions.\n");
        Files.writeString(tags.resolve("areas.tsv"), "b\tfunction\n");
        Path out = dir.resolve("out/worlds.jsonl");

        WorldsExport.write(sources, dir.resolve("ledger"), out);

        assertThat(Files.readAllLines(out.resolveSibling("tags.jsonl"))).contains(
                "{\"facet\":\"error\",\"value\":\"measure-in-where\",\"pairs\":0,\"counters\":1"
                        + ",\"catalogs\":0,\"fails\":0}",
                "{\"facet\":\"error\",\"value\":\"member-form\",\"pairs\":0,\"counters\":1"
                        + ",\"catalogs\":0,\"fails\":0}");
    }

    /** A wrong answer that fails is counted with its kind's pairs, and among its failing answers. */
    @Test
    void theFailingAnswersOfAKindAreCounted(@TempDir Path dir) throws Exception {
        Path sources = worldWithLedger(dir, LEDGER + quizLine("ROLAP", "fails") + quizLine("PROVIDER", "fails"));
        Path tags = dir.resolve("resources/world-tags");
        Files.createDirectories(tags);
        Files.writeString(tags.resolve("topics.tsv"), "function\tFunctions.\n");
        Files.writeString(tags.resolve("areas.tsv"), "b\tfunction\n");
        Path out = dir.resolve("out/worlds.jsonl");

        WorldsExport.write(sources, dir.resolve("ledger"), out);

        assertThat(Files.readAllLines(out.resolveSibling("tags.jsonl"))).as("the failing answer and the right one")
                .contains("{\"facet\":\"error\",\"value\":\"measure-in-where\",\"pairs\":0,\"counters\":1,"
                        + "\"catalogs\":0,\"fails\":0}", "{\"facet\":\"error\",\"value\":\"wrong-level\","
                        + "\"pairs\":1,\"counters\":0,\"catalogs\":1,\"fails\":1}");
    }

    /** Where the arts answer the quiz differently, the export keeps the provider's and counts the question. */
    @Test
    void theArtsDisagreeingAreCountedAndTheProvidersQuizKept(@TempDir Path dir) throws Exception {
        Path sources = worldWithLedger(dir, LEDGER + quizLine("ROLAP", "Thuringia 11") + quizLine("PROVIDER",
                "Thuringia 10"));
        Path out = dir.resolve("out/worlds.jsonl");
        PrintStream before = System.out;
        ByteArrayOutputStream printed = new ByteArrayOutputStream();
        System.setOut(new PrintStream(printed, true, StandardCharsets.UTF_8));
        try {
            WorldsExport.write(sources, dir.resolve("ledger"), out);
        } finally {
            System.setOut(before);
        }

        assertThat(printed.toString(StandardCharsets.UTF_8))
                .contains("quiz: 1 questions, 1 pairs, 1 kinds; arts disagree: 1");
        assertThat(Files.readAllLines(out).get(0)).contains("\"result\":\"Thuringia 10\"")
                .doesNotContain("Thuringia 11");
    }

    private static final String TWO_TESTS = """
            package a.b;

            /** Two cities. */
            class TwoCitiesTest {

                /** Jena first. */
                @ParameterizedTest
                @EnumSource(Art.class)
                void jenaSellsTen(Art art) {
                }

                /** Erfurt second. */
                @ParameterizedTest
                @EnumSource(Art.class)
                void erfurtSellsTwenty(Art art) {
                }
            }
            """;

    /** A line of the ledger of the world with two tests: a query, or with {@code mdx} null the catalog it closed on. */
    private static String line(String method, String art, String mdx, String asked) {
        String head = "{\"record\":\"" + (mdx == null ? "catalog" : "query") + "\",\"class\":\"a.b.TwoCitiesTest\","
                + "\"method\":\"" + method + "\",\"art\":\"" + art + "\",";
        return mdx == null ? head + "\"context\":{\"format\":\"daanse.olap-context/1\",\"of\":\"" + asked + "\"}}\n"
                : head + "\"mdx\":\"" + mdx + "\"," + asked + ",\"result\":{\"axes\":[],\"cells\":[]}}\n";
    }

    /**
     * The export is one of what was asked, not of the run: two runs that asked the same, each art in its own order but
     * the arts and tests side by side in another, give the same line -- the statements and runs art by art, the
     * catalogs in the order of the tests that opened them.
     */
    @Test
    void theExportIsTheSameWhicheverArtOrTestRanFirst(@TempDir Path dir) throws Exception {
        String question = "\"question\":{\"short\":\"Amount\",\"long\":\"Show the Amount.\"}";
        String skip = "\"skip\":\"checks a refusal\"";
        String rolapJena = line("jenaSellsTen", "ROLAP", "SELECT FROM [Sales]", question);
        String rolapJenaOwn = line("jenaSellsTen", "ROLAP", "SELECT FROM [Shop]", skip);
        String rolapErfurt = line("erfurtSellsTwenty", "ROLAP", "SELECT FROM [Sales] WHERE [Erfurt]", question);
        String rolapErfurtClosed = line("erfurtSellsTwenty", "ROLAP", null, "erfurt");
        String rolapJenaClosed = line("jenaSellsTen", "ROLAP", null, "jena");
        String providerJena = line("jenaSellsTen", "PROVIDER", "SELECT FROM [Sales]", question);
        String providerJenaOwn = line("jenaSellsTen", "PROVIDER", "SELECT FROM [Store]", skip);
        String providerErfurt = line("erfurtSellsTwenty", "PROVIDER", "SELECT FROM [Sales] WHERE [Erfurt]", question);
        String providerJenaClosed = line("jenaSellsTen", "PROVIDER", null, "jena");
        String providerErfurtClosed = line("erfurtSellsTwenty", "PROVIDER", null, "erfurt");
        Path one = dir.resolve("one");
        Path two = dir.resolve("two");
        for (Path run : List.of(one, two)) {
            Files.createDirectories(run.resolve("src/a/b"));
            Files.writeString(run.resolve("src/a/b/TwoCitiesTest.java"), TWO_TESTS);
            Files.createDirectories(run.resolve("ledger"));
        }
        Files.writeString(one.resolve("ledger/worlds-1.jsonl"), rolapJena + providerJena + providerJenaOwn + rolapJenaOwn
                + rolapErfurt + providerErfurt + rolapErfurtClosed + providerJenaClosed + rolapJenaClosed
                + providerErfurtClosed);
        Files.writeString(two.resolve("ledger/worlds-2.jsonl"), providerJena + providerJenaOwn + rolapJena
                + providerErfurt + rolapJenaOwn + rolapErfurt + providerJenaClosed + providerErfurtClosed
                + rolapErfurtClosed + rolapJenaClosed);

        WorldsExport.write(one.resolve("src"), one.resolve("ledger"), one.resolve("out/worlds.jsonl"));
        WorldsExport.write(two.resolve("src"), two.resolve("ledger"), two.resolve("out/worlds.jsonl"));

        String exported = Files.readString(one.resolve("out/worlds.jsonl"));
        assertThat(exported).as("the same line from both runs")
                .isEqualTo(Files.readString(two.resolve("out/worlds.jsonl")));
        assertThat(exported).as("the catalogs in the order of the tests that opened them")
                .contains("\"catalogs\":[{\"format\":\"daanse.olap-context/1\",\"of\":\"jena\"},"
                        + "{\"format\":\"daanse.olap-context/1\",\"of\":\"erfurt\"}]")
                .contains("\"method\":\"jenaSellsTen\"").contains("\"method\":\"erfurtSellsTwenty\"")
                .as("the statements art by art, each art in the order it asked")
                .contains("\"mdx\":[\"SELECT FROM [Sales]\",\"SELECT FROM [Store]\",\"SELECT FROM [Shop]\"]");
        assertThat(exported.indexOf("\"art\":\"PROVIDER\",\"mdx\":\"SELECT FROM [Sales]\""))
                .as("the runs of a statement art by art").isLessThan(
                        exported.indexOf("\"art\":\"ROLAP\",\"mdx\":\"SELECT FROM [Sales]\""));
        assertThat(exported.substring(exported.indexOf("\"method\":\"jenaSellsTen\""),
                exported.indexOf("\"method\":\"erfurtSellsTwenty\""))).contains("\"catalog\":0");
        assertThat(exported.substring(exported.indexOf("\"method\":\"erfurtSellsTwenty\""))).contains("\"catalog\":1");
    }

    /**
     * The invocations of one parameterized test, each on a catalog of its own, run side by side: the test's catalogs
     * are numbered in the order of their text, so two runs whose invocations closed the other way round give the same
     * line.
     */
    @Test
    void theCatalogsOfOneTestKeepTheirOrderWhicheverInvocationClosedFirst(@TempDir Path dir) throws Exception {
        String rolapWith = line("jenaSellsTen", "ROLAP", null, "with All");
        String rolapWithout = line("jenaSellsTen", "ROLAP", null, "without All");
        String providerWith = line("jenaSellsTen", "PROVIDER", null, "with All");
        String providerWithout = line("jenaSellsTen", "PROVIDER", null, "without All");
        Path one = dir.resolve("one");
        Path two = dir.resolve("two");
        for (Path run : List.of(one, two)) {
            Files.createDirectories(run.resolve("src/a/b"));
            Files.writeString(run.resolve("src/a/b/TwoCitiesTest.java"), TWO_TESTS);
            Files.createDirectories(run.resolve("ledger"));
        }
        Files.writeString(one.resolve("ledger/worlds-1.jsonl"), providerWith + rolapWithout + providerWithout
                + rolapWith);
        Files.writeString(two.resolve("ledger/worlds-2.jsonl"), providerWithout + rolapWith + providerWith
                + rolapWithout);

        WorldsExport.write(one.resolve("src"), one.resolve("ledger"), one.resolve("out/worlds.jsonl"));
        WorldsExport.write(two.resolve("src"), two.resolve("ledger"), two.resolve("out/worlds.jsonl"));

        String exported = Files.readString(one.resolve("out/worlds.jsonl"));
        assertThat(exported).as("the same line from both runs")
                .isEqualTo(Files.readString(two.resolve("out/worlds.jsonl")));
        assertThat(exported).as("the test's catalogs in the order of their text")
                .contains("\"catalogs\":[{\"format\":\"daanse.olap-context/1\",\"of\":\"with All\"},"
                        + "{\"format\":\"daanse.olap-context/1\",\"of\":\"without All\"}]");
    }

    /** A statement's question says the language it is written in; a question that names none is English. */
    @Test
    void aQuestionSaysTheLanguageItIsWrittenIn(@TempDir Path dir) throws Exception {
        Path sources = worldWithLedger(dir, line("jenaSellsTen", "ROLAP", "SELECT FROM [Sales]",
                "\"question\":{\"short\":\"Umsatz\",\"long\":\"Zeige den Umsatz.\",\"language\":\"de\"}")
                + line("jenaSellsTen", "ROLAP", "SELECT FROM [Shop]",
                        "\"question\":{\"short\":\"Amount\",\"long\":\"Show the Amount.\"}"));
        Files.writeString(sources.resolve("a/b/TwoCitiesTest.java"), TWO_TESTS);
        Path out = dir.resolve("out/worlds.jsonl");

        WorldsExport.write(sources, dir.resolve("ledger"), out);

        String exported = Files.readAllLines(out).stream().filter(l -> l.contains("TwoCitiesTest")).findFirst()
                .orElseThrow();
        assertThat(exported).as("the statements, not only the runs they carry")
                .contains("\"nesting\":0,\"question\":{\"short\":\"Umsatz\",\"long\":\"Zeige den Umsatz.\","
                        + "\"language\":\"de\"}")
                .contains("\"nesting\":0,\"question\":{\"short\":\"Amount\",\"long\":\"Show the Amount.\","
                        + "\"language\":\"en\"}");
    }
}
