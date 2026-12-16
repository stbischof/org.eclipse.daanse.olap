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

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;

/**
 * A world of the topic {@code held-out} (or a topic below it) is a test a model is measured on: the export of the
 * worlds leaves it out of {@code worlds.jsonl} and out of every count of {@code tags.jsonl}. With
 * {@code -Ddaanse.worldledger.heldout=only} the export holds those worlds alone, and their tags go to
 * {@code heldout-tags.jsonl}, never to {@code tags.jsonl}.
 */
@Isolated
class AHeldOutWorldIsExportedOnlyAloneTest {

    private static final String SWITCH = "daanse.worldledger.heldout";

    private static String world(String pack, String name) {
        return """
                package %s;

                /** A world. */
                class %s {
                    @Test
                    void asks() {
                    }
                }
                """.formatted(pack, name);
    }

    private static String lines(String className, String error) {
        return "{\"record\":\"query\",\"class\":\"" + className + "\",\"method\":\"asks\",\"art\":\"ROLAP\","
                + "\"mdx\":\"SELECT FROM [Sales]\",\"functions\":[\"Sum\"],\"groups\":[\"aggregate\"],"
                + "\"question\":{\"short\":\"Total amount\",\"long\":\"Show the total Amount.\"},"
                + "\"result\":{\"axes\":[],\"cells\":[{\"at\":[],\"value\":10,\"formatted\":\"10\"}]}}\n"
                + "{\"record\":\"quiz\",\"class\":\"" + className + "\",\"method\":\"asks\",\"art\":\"ROLAP\","
                + "\"mdx\":\"SELECT FROM [Sales]\",\"quiz\":{\"question\":\"Show the total Amount.\",\"language\":\"en\","
                + "\"answers\":[{\"correct\":\"true\",\"mdx\":\"SELECT FROM [Sales]\",\"result\":\"10\"},"
                + "{\"correct\":\"false\",\"error\":\"" + error + "\",\"mdx\":\"SELECT FROM [Shop]\",\"result\":\"fails\"}]}}\n";
    }

    /** Three worlds: one of an ordinary topic, one of {@code held-out}, one of a topic below it. */
    private static Path sources(Path dir) throws Exception {
        Path sources = dir.resolve("java");
        Files.createDirectories(sources.resolve("a/shop"));
        Files.createDirectories(sources.resolve("a/heldout/more"));
        Files.writeString(sources.resolve("a/shop/EveryCityCountsTest.java"), world("a.shop", "EveryCityCountsTest"));
        Files.writeString(sources.resolve("a/heldout/TheFirstHiddenWorldTest.java"),
                world("a.heldout", "TheFirstHiddenWorldTest"));
        Files.writeString(sources.resolve("a/heldout/more/TheSecondHiddenWorldTest.java"),
                world("a.heldout.more", "TheSecondHiddenWorldTest"));
        Path tags = Files.createDirectories(dir.resolve("resources/world-tags"));
        Files.writeString(tags.resolve("topics.tsv"), "function\tFunctions.\nheld-out\tMeasured on.\n"
                + "held-out/more\tMeasured on as well.\n");
        Files.writeString(tags.resolve("areas.tsv"), "shop\tfunction\nheldout\theld-out\nheldout.more\theld-out/more\n");
        Path ledger = Files.createDirectories(dir.resolve("ledger"));
        Files.writeString(ledger.resolve("worlds-1.jsonl"), lines("a.shop.EveryCityCountsTest", "wrong-level")
                + lines("a.heldout.TheFirstHiddenWorldTest", "wrong-measure")
                + lines("a.heldout.more.TheSecondHiddenWorldTest", "wrong-member"));
        return sources;
    }

    @Test
    void aHeldOutWorldIsLeftOutOfTheWorldsAndTheirTags(@TempDir Path dir) throws Exception {
        Path out = dir.resolve("out/worlds.jsonl");

        int[] counts = WorldsExport.write(sources(dir), dir.resolve("ledger"), out);

        assertThat(counts[0]).as("worlds written").isEqualTo(1);
        List<String> worlds = Files.readAllLines(out);
        assertThat(worlds).hasSize(1);
        assertThat(worlds.get(0)).contains("\"class\":\"a.shop.EveryCityCountsTest\"");
        String tags = Files.readString(out.resolveSibling("tags.jsonl"));
        assertThat(tags).as("no topic line and no count of a held-out world").doesNotContain("held-out")
                .doesNotContain("Measured on").doesNotContain("wrong-measure").doesNotContain("wrong-member")
                .contains("{\"facet\":\"use\",\"value\":\"question\",\"worlds\":1}")
                .contains("{\"facet\":\"function\",\"value\":\"Sum\",\"statements\":1}")
                .contains("{\"facet\":\"error\",\"value\":\"wrong-level\",\"pairs\":1,\"counters\":0"
                        + ",\"catalogs\":1,\"fails\":1}");
        assertThat(out.resolveSibling("heldout-tags.jsonl")).doesNotExist();
    }

    @Test
    void underTheSwitchTheHeldOutWorldsStandAlone(@TempDir Path dir) throws Exception {
        Path out = dir.resolve("out/heldout-quiz.jsonl");
        System.setProperty(SWITCH, "only");
        try {
            WorldsExport.write(sources(dir), dir.resolve("ledger"), out);
        } finally {
            System.clearProperty(SWITCH);
        }

        List<String> worlds = Files.readAllLines(out);
        assertThat(worlds).hasSize(2);
        assertThat(worlds.get(0)).contains("\"class\":\"a.heldout.TheFirstHiddenWorldTest\"")
                .contains("\"topic\":\"held-out\"");
        assertThat(worlds.get(1)).contains("\"class\":\"a.heldout.more.TheSecondHiddenWorldTest\"")
                .contains("\"topic\":\"held-out/more\"");
        assertThat(out.resolveSibling("tags.jsonl")).as("the tags to train with stay untouched").doesNotExist();
        String tags = Files.readString(out.resolveSibling("heldout-tags.jsonl"));
        assertThat(tags).doesNotContain("\"value\":\"function\"").doesNotContain("wrong-level")
                .contains("\"value\":\"held-out\"").contains("\"value\":\"held-out/more\"")
                .contains("{\"facet\":\"use\",\"value\":\"question\",\"worlds\":2}");
    }

    @Test
    void aSwitchOtherThanOnlyIsRefused(@TempDir Path dir) throws Exception {
        Path sources = sources(dir);
        System.setProperty(SWITCH, "all");
        try {
            Assertions
                    .assertThatThrownBy(() -> WorldsExport.write(sources, dir.resolve("ledger"), dir.resolve("o.jsonl")))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining(SWITCH);
        } finally {
            System.clearProperty(SWITCH);
        }
    }
}
