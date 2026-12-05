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

import org.eclipse.daanse.olap.api.connection.Connection;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.testkit.result.QueryOutcome;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * The result of a statement in words, one line, the same whether read from the engine's result or from a view of it:
 * one cell, a list, the columns across, a grid, names only, nothing, a long list cut, an empty cell, a failure.
 */
class AnswerTextTest {

    private static World shop;

    @BeforeAll
    static void open() {
        shop = Shop.world();
    }

    @AfterAll
    static void close() {
        shop.close();
    }

    /** The text of the statement on the shop, read both ways; the two must agree. */
    private static String words(String mdx) {
        return words(shop, mdx);
    }

    private static String words(World world, String mdx) {
        QueryOutcome outcome = world.run(Ask.skip("the words of a result", mdx));
        String fromView = AnswerText.of(outcome);
        Connection connection = world.connection();
        String fromResult = AnswerText.of(connection.execute(connection.parseQuery(mdx)));
        assertThat(fromResult).as("the engine's result and its view read alike: " + mdx).isEqualTo(fromView);
        return fromView;
    }

    @Test
    void oneCellWithoutRowsIsItsValue() {
        assertThat(words("SELECT FROM [Sales]")).isEqualTo("70");
        assertThat(words("SELECT {[Measures].[Amount]} ON COLUMNS FROM [Sales]")).isEqualTo("70");
        assertThat(words("SELECT {[Store].[Store].[DE]} ON COLUMNS FROM [Sales]")).isEqualTo("30");
    }

    /** One row keeps its name: which one was found is half the answer. */
    @Test
    void oneRowIsItsNameAndItsCell() {
        assertThat(words("SELECT {[Measures].[Amount]} ON COLUMNS, {[Store].[Store].[DE]} ON ROWS FROM [Sales]"))
                .isEqualTo("DE 30");
        assertThat(words("SELECT {[Measures].[Amount]} ON COLUMNS, TopCount([Store].[Store].[City].Members, 1,"
                + " [Measures].[Amount]) ON ROWS FROM [Sales]")).isEqualTo("Paris 40");
    }

    @Test
    void aListIsEachCaptionWithItsCell() {
        assertThat(words("SELECT {[Measures].[Amount]} ON COLUMNS, [Store].[Store].[Country].Members ON ROWS"
                + " FROM [Sales]")).isEqualTo("DE 30; FR 40");
        assertThat(words("SELECT [Store].[Store].[Country].Members ON COLUMNS FROM [Sales]"))
                .as("the columns alone are no orientation").isEqualTo("DE 30; FR 40");
        assertThat(words("SELECT {} ON COLUMNS, {[Measures].[Amount]} * [Store].[Store].[Country].Members ON ROWS"
                + " FROM [Sales]")).as("a member the same in every row is left out").isEqualTo("DE; FR");
    }

    /** A list across the columns, where the result has rows as well, is told from the same list down the rows. */
    @Test
    void aListAcrossTheColumnsIsMarked() {
        assertThat(words("SELECT [Store].[Store].[Country].Members ON COLUMNS, {[Measures].[Amount]} ON ROWS"
                + " FROM [Sales]")).isEqualTo("(across) DE 30; FR 40");
    }

    @Test
    void aGridIsARowPerPositionDown() {
        assertThat(words("SELECT {[Measures].[Amount], [Measures].[Double]} ON COLUMNS,"
                + " [Store].[Store].[Country].Members ON ROWS FROM [Sales]"))
                .isEqualTo("DE: Amount 30, Double 60; FR: Amount 40, Double 80");
    }

    @Test
    void namesOnlyAreTheCaptions() {
        assertThat(words("SELECT {} ON COLUMNS, [Store].[Store].[City].Members ON ROWS FROM [Sales]"))
                .isEqualTo("Berlin; Jena; Paris");
    }

    @Test
    void anEmptyAnswerIsNone() {
        assertThat(words("SELECT Filter([Store].[Store].[City].Members, [Measures].[Amount] > 100) ON COLUMNS"
                + " FROM [Sales]")).isEqualTo("(none)");
    }

    @Test
    void anEmptyCellSaysSo() {
        assertThat(words("WITH MEMBER [Measures].[Nothing] AS NULL SELECT {[Measures].[Nothing]} ON COLUMNS"
                + " FROM [Sales]")).isEqualTo("(empty)");
    }

    /** More than five entries: the first five, then how many more. */
    @Test
    void aLongListIsCutAfterFive() {
        try (World seven = World.of(Olap.catalog("Towns")
                .cube("Sales", c -> c.dimension("Town", d -> d.hierarchy(h -> h.level("Town"))).measure("Amount"))
                .build(), store -> {
                    String[] towns = { "A", "B", "C", "D", "E", "F", "G" };
                    for (int i = 0; i < towns.length; i++) {
                        store.fact("Sales").at("Town", towns[i]).value("Amount", i + 1).add();
                    }
                })) {
            assertThat(words(seven, "SELECT {[Measures].[Amount]} ON COLUMNS, [Town].[Town].[Town].Members ON ROWS"
                    + " FROM [Sales]")).isEqualTo("A 1; B 2; C 3; D 4; E 5; … (2 more)");
        }
    }

    /**
     * Told by unique name, a position is the path of its members: two members of one caption under two parents, which
     * the captions show alike, are told apart.
     */
    @Test
    void byUniqueNameAPositionIsThePathOfItsMembers() {
        try (World parts = World.of(Olap.catalog("Parts")
                .cube("Stock", c -> c.dimension("Part", d -> d.hierarchy(h -> h.level("Group").level("Item")))
                        .measure("Count"))
                .build(), store -> store
                        .fact("Stock").at("Part", "P", "x").value("Count", 1).add()
                        .fact("Stock").at("Part", "Q", "x").value("Count", 4).add())) {
            String items = "SELECT {[Measures].[Count]} ON COLUMNS, [Part].[Part].[Item].Members ON ROWS FROM [Stock]";
            QueryOutcome outcome = parts.run(Ask.skip("the words of a result", items));
            Connection connection = parts.connection();

            assertThat(AnswerText.of(outcome)).isEqualTo("x 1; x 4");
            assertThat(AnswerText.of(outcome, true)).isEqualTo("[Part].[Part].[P].[x] 1; [Part].[Part].[Q].[x] 4");
            assertThat(AnswerText.of(connection.execute(connection.parseQuery(items)), true))
                    .as("the engine's result and its view read alike").isEqualTo(AnswerText.of(outcome, true));
            assertThat(AnswerText.of(parts.run(Ask.skip("the words of a result", "SELECT {[Measures].[Count]} ON"
                    + " COLUMNS FROM [Stock]")), true)).as("a cell without rows has no name").isEqualTo("5");
        }
    }

    @Test
    void aFailureIsFailsAndItsMessageTheInnermost() {
        QueryOutcome failed = shop.run(Ask.skip("an error on purpose", "SELECT {[Measures].[Nowhere]} ON COLUMNS"
                + " FROM [Sales]"));

        assertThat(AnswerText.of(failed)).isEqualTo(AnswerText.FAILS);
        assertThat(AnswerText.message(failed.failure().orElseThrow())).contains("Nowhere");
        assertThat(AnswerText.message(new IllegalStateException("outer",
                new IllegalArgumentException("MDX object '[Geo]' not found; context stack is {a, b}"))))
                .isEqualTo("MDX object '[Geo]' not found");
        assertThat(AnswerText.message(new IllegalStateException("outer", new IllegalArgumentException())))
                .as("a cause without a message gives none").isEqualTo("outer");
    }
}
