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

import org.junit.jupiter.api.Test;

class AskTest {

    @Test
    void aQueryWithoutCallsHasNoDepth() {
        assertThat(Ask.nesting("SELECT {[Measures].[Sales]} ON COLUMNS, {([Time].[2024], [Geo].[Jena])} ON ROWS"
                + " FROM [Shop]")).as("tuples and sets are no calls").isZero();
    }

    @Test
    void callsInsideCallsCount() {
        assertThat(Ask.nesting("SELECT Generate([Geo].[State].Members, TopCount(Descendants([Geo].CurrentMember,"
                + " [Geo].[City]), 2, [Measures].[Sales])) ON ROWS FROM [Shop]")).isEqualTo(3);
    }

    @Test
    void aCallOnAResultSitsBesideItNotInsideIt() {
        assertThat(Ask.nesting("Count(Descendants([Geo].[All]).Item(0))")).isEqualTo(2);
    }

    @Test
    void theWordsOfTheLanguageAreNoCalls() {
        assertThat(Ask.nesting("WITH MEMBER [Measures].[X] AS ([Measures].[Sales] > 0 AND (NOT IsEmpty(1)))"
                + " SELECT NON EMPTY ([Time].[2024]) ON COLUMNS FROM [Shop]")).isEqualTo(1);
    }

    @Test
    void namesAndTextMayHoldParentheses() {
        assertThat(Ask.nesting("Format(Sum([Geo].[City (old)].Members, [Measures].[Sales ((x))]), \"0 (%)\")"))
                .isEqualTo(2);
    }

    /** A short question may leave a point open that its statement fixes; only a question can, and it says which. */
    @Test
    void anOpenPointIsNamedByAQuestionOnly() {
        Ask open = Ask.of("The busiest cities", "The three cities with the most sales, the busiest first.",
                "SELECT TopCount([Geo].[City].Members, 3, [Measures].[Sales]) ON ROWS FROM [Shop]")
                .ambiguous("how many:\n  three");

        assertThat(open.ambiguous()).contains("how many: three");
        assertThat(Ask.of("Sales", "The sales over everything.", "SELECT FROM [Shop]").ambiguous()).isEmpty();
        assertThatThrownBy(() -> Ask.skip("an error on purpose", "SELECT FROM [Nowhere]").ambiguous("which"))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> Ask.of("Sales", "The sales.", "SELECT FROM [Shop]").ambiguous(" "))
                .isInstanceOf(IllegalArgumentException.class);
    }

    /** The cube knows no count of a top list: the long question names it, in digits or as a word. */
    @Test
    void theLongQuestionNamesTheCountOfATopList() {
        String top = "SELECT TopCount([Geo].[City].Members, 3, [Measures].[Sales]) ON ROWS FROM [Shop]";

        assertThat(Ask.of("The busiest cities", "The three cities with the most sales.", top).mdx()).isEqualTo(top);
        assertThat(Ask.of("Die stärksten Städte", "Die drei Städte mit dem meisten Umsatz.", top).mdx()).isEqualTo(top);
        assertThat(Ask.of("The busiest cities", "The 3 cities with the most sales.", top).mdx()).isEqualTo(top);
        assertThat(Ask.of("The busiest city", "The city with the most sales.",
                "SELECT TopCount([Geo].[City].Members, 1, [Measures].[Sales]) ON ROWS FROM [Shop]").mdx())
                .as("one alone is named by the singular").contains(", 1,");
        assertThatThrownBy(() -> Ask.of("The busiest cities", "The cities with the most sales, the busiest first.",
                top)).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("count 3 of TopCount");
        assertThatThrownBy(() -> Ask.of("The last months", "The last months of the year with sales.",
                "SELECT Tail(Filter([Time].[Month].Members, [Measures].[Sales] > 0), 2) ON ROWS FROM [Shop]"))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("count 2 of Tail");
    }

    @Test
    void aQuestionSpeaksAsAUser() {
        assertThatThrownBy(() -> Ask.of("The members of the city", "Which cities?", "SELECT FROM [Shop]"))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("'members'");
        assertThatThrownBy(() -> Ask.of("Sales of [Jena]", "Which sales?", "SELECT FROM [Shop]"))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("captions");
    }

    private static final String BY_CITY = """
            SELECT {[Measures].[Sales]} ON COLUMNS,
                   [Geo].[City].Members ON ROWS
            FROM [Shop]
            """;

    private static Ask byCity() {
        return Ask.of("Sales by city", "The sales of each city.", BY_CITY);
    }

    /** Only a question has a quiz: a skipped or plain query takes no answer, counter, explanation or hint. */
    @Test
    void aQuizBelongsToAQuestion() {
        Ask skipped = Ask.skip("a check of the engine", BY_CITY);

        assertThatThrownBy(() -> skipped.wrong(ErrorKind.WRONG_LEVEL, "SELECT FROM [Shop]", "No city at all."))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("only a question has a quiz");
        assertThatThrownBy(() -> Ask.plain(BY_CITY).acceptable(ErrorKind.UNASKED_YEAR, "SELECT FROM [Shop]", "x"))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("only a question has a quiz");
        assertThatThrownBy(() -> skipped.counter(ErrorKind.MISSING_ORDER)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> skipped.explained("Why.")).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> skipped.hint("Look at the levels.")).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> skipped.alsoRight("SELECT FROM [Shop]", "The total."))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(skipped::byUniqueName).isInstanceOf(IllegalStateException.class);
        assertThat(skipped.quiz()).isEqualTo(Quiz.NONE);
    }

    /** An answer is a statement other than the right one, with the kind of its mistake and a sentence why. */
    @Test
    void anAnswerIsAnotherStatementWithItsKindAndWhy() {
        String states = """
                SELECT {[Measures].[Sales]} ON COLUMNS,
                       [Geo].[State].Members ON ROWS
                FROM [Shop]
                """;
        Ask quizzed = byCity().explained("The cities are the finest level.")
                .wrong(ErrorKind.WRONG_LEVEL, states, "The states are\n  one level above the cities.")
                .acceptable(ErrorKind.UNASKED_YEAR, BY_CITY.replace("[Shop]", "[Shop] WHERE [Time].[2024]"),
                        "The year was not asked.")
                .hint("Which level holds the cities?").counter(ErrorKind.CHILDREN_FOR_DESCENDANTS);

        assertThat(quizzed.quiz().answers()).extracting(Quiz.Answer::correct, Quiz.Answer::error,
                Quiz.Answer::explanation).containsExactly(
                        org.assertj.core.groups.Tuple.tuple(Quiz.Correct.FALSE, ErrorKind.WRONG_LEVEL,
                                "The states are one level above the cities."),
                        org.assertj.core.groups.Tuple.tuple(Quiz.Correct.ACCEPTABLE, ErrorKind.UNASKED_YEAR,
                                "The year was not asked."));
        assertThat(quizzed.quiz().explanation()).contains("The cities are the finest level.");
        assertThat(quizzed.quiz().hint()).contains("Which level holds the cities?");
        assertThat(quizzed.quiz().counters()).containsExactly(ErrorKind.CHILDREN_FOR_DESCENDANTS);
        assertThat(quizzed.quiz().declared()).isTrue();
        assertThat(quizzed.quiz().asks()).isTrue();
        assertThat(byCity().explained("Why.").quiz().asks()).as("an explanation alone asks nothing").isFalse();
        assertThat(quizzed.mdx()).isEqualTo(BY_CITY);
    }

    /** An empty statement, an empty sentence or a missing kind is refused. */
    @Test
    void anAnswerNeedsItsStatementKindAndSentence() {
        assertThatThrownBy(() -> byCity().wrong(ErrorKind.WRONG_LEVEL, "SELECT FROM [Shop]", " "))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("is a sentence");
        assertThatThrownBy(() -> byCity().wrong(ErrorKind.WRONG_LEVEL, " ", "Why."))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("this one is empty");
        assertThatThrownBy(() -> byCity().wrong(null, "SELECT FROM [Shop]", "Why."))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("kind");
        assertThatThrownBy(() -> byCity().explained("")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> byCity().hint(null)).isInstanceOf(IllegalArgumentException.class);
    }

    /** The right statement, or an answer given before, laid out otherwise, is no other answer. */
    @Test
    void theRightStatementIsNoWrongAnswer() {
        String sameOtherwiseLaidOut = "SELECT {[Measures].[Sales]} ON COLUMNS, [Geo].[City].Members ON ROWS\n FROM [Shop]";
        String states = "SELECT {[Measures].[Sales]} ON COLUMNS, [Geo].[State].Members ON ROWS FROM [Shop]";

        assertThatThrownBy(() -> byCity().wrong(ErrorKind.MISSING_ORDER, sameOtherwiseLaidOut, "Why."))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("the wrong answer is the right statement");
        assertThatThrownBy(() -> byCity().wrong(ErrorKind.WRONG_LEVEL, states, "One level up.")
                .wrong(ErrorKind.WRONG_HIERARCHY, states + " ", "Another hierarchy."))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("given twice");
    }

    /**
     * A question may counter several kinds, each named once; the texts for people may use the query's words, never a
     * held-out catalog.
     */
    @Test
    void eachCounterIsNamedOnceAndNoTextNamesAHeldOutCatalog() {
        Ask countered = byCity().counter(ErrorKind.WRONG_LEVEL).counter(ErrorKind.MEMBER_FORM);

        assertThat(countered.quiz().counters()).as("in the order named").containsExactly(ErrorKind.WRONG_LEVEL,
                ErrorKind.MEMBER_FORM);
        assertThatThrownBy(() -> countered.counter(ErrorKind.WRONG_LEVEL)).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("each counter once");
        assertThatThrownBy(() -> byCity().counter(null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> byCity().explained("As FoodMart does it.")).isInstanceOf(
                IllegalArgumentException.class).hasMessageContaining("held-out catalog");
        assertThatThrownBy(() -> byCity().wrong(ErrorKind.WRONG_LEVEL, "SELECT FROM [Shop]",
                "Steel Wheels answers so.")).isInstanceOf(IllegalArgumentException.class);
        assertThat(byCity().explained("The members of the City level, one per row on the rows axis.").quiz()
                .explanation()).as("the words of the query language are fine for people").isPresent();
    }

    /** A wrong answer of a two-way kind names its way once, one of the kind's two; another kind names none. */
    @Test
    void anAnswerNamesTheWayItsMistakeGoes() {
        String states = BY_CITY.replace("[City]", "[State]");
        Ask asked = byCity().wrong(ErrorKind.WRONG_LEVEL, states, "One level up.").toward("coarser");

        assertThat(asked.quiz().answers()).extracting(Quiz.Answer::direction)
                .containsExactly(java.util.Optional.of("coarser"));
        assertThatThrownBy(() -> asked.toward("finer")).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("once");
        assertThatThrownBy(() -> byCity().wrong(ErrorKind.WRONG_LEVEL, states, "Up.").toward("sideways"))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("coarser or finer");
        assertThatThrownBy(() -> byCity().wrong(ErrorKind.WRONG_MEASURE, states, "Other.").toward("coarser"))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("no named way");
        assertThatThrownBy(() -> byCity().toward("coarser")).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> byCity().alsoRight(BY_CITY.replace("[Shop]", "[Shop] WHERE [Time].[2024]"),
                "The only year.").toward("coarser")).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("a right answer goes no way");
    }

    /**
     * A second right statement stands beside the right one: right, of no kind of mistake, with a sentence why. It is
     * another statement than the right one and than every answer given before.
     */
    @Test
    void aSecondRightStatementIsAnAnswerOfNoKind() {
        String ancestor = """
                SELECT {[Measures].[Sales]} ON COLUMNS,
                       {Ancestor([Geo].[Germany].[Jena], [Geo].[Country])} ON ROWS
                FROM [Shop]
                """;
        String parent = """
                SELECT {[Measures].[Sales]} ON COLUMNS,
                       {[Geo].[Germany].[Jena].Parent} ON ROWS
                FROM [Shop]
                """;
        Ask asked = Ask.of("The country of Jena", "Which country does Jena lie in? Show its sales.", ancestor)
                .alsoRight(parent, "The parent of a city is\n  the country above it.");

        assertThat(asked.quiz().answers()).extracting(Quiz.Answer::correct, Quiz.Answer::error, Quiz.Answer::mdx,
                Quiz.Answer::explanation).containsExactly(org.assertj.core.groups.Tuple.tuple(Quiz.Correct.TRUE, null,
                        parent, "The parent of a city is the country above it."));
        assertThat(asked.quiz().asks()).as("a second right statement is an answer to run").isTrue();
        assertThatThrownBy(() -> asked.alsoRight(ancestor + " ", "The same.")).isInstanceOf(
                IllegalArgumentException.class).hasMessageContaining("is the right statement");
        assertThatThrownBy(() -> asked.alsoRight(parent, "Twice.")).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("given twice");
        assertThatThrownBy(() -> asked.alsoRight(parent.replace("Jena", "Erfurt"), " "))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("is a sentence");
    }

    /**
     * A question of structure asks which members: its answers are told apart by the unique names of what they give,
     * since a caption may stand under two parents; another question by the captions.
     */
    @Test
    void aQuestionOfStructureTellsItsAnswersByUniqueName() {
        assertThat(byCity().quiz().uniqueNames()).isFalse();
        assertThat(byCity().byUniqueName().quiz().uniqueNames()).isTrue();
        assertThat(byCity().byUniqueName().quiz().declared()).as("told so, the quiz is declared").isTrue();
        assertThat(byCity().byUniqueName().explained("Why.").wrong(ErrorKind.WRONG_LEVEL, BY_CITY.replace("[City]",
                "[State]"), "Up.").toward("coarser").quiz().uniqueNames()).as("kept through the chain").isTrue();
    }

    /** A question is in English unless it names its language by its code; only a question has a language. */
    @Test
    void aQuestionNamesTheLanguageItIsWrittenIn() {
        Ask english = Ask.of("Sales by city", "The sales of every city.", "SELECT [Geo].[City].Members ON ROWS FROM"
                + " [Shop]").explained("The cities are the lowest level.");
        Ask german = english.writtenIn("de");

        assertThat(english.language()).isEqualTo("en");
        assertThat(german.language()).isEqualTo("de");
        assertThat(german.explained("Die Städte sind die unterste Ebene.").ambiguous("welche Städte").language())
                .as("the language stays with the question").isEqualTo("de");
        assertThat(Ask.skip("an error on purpose", "SELECT FROM [Nowhere]").language()).isEqualTo("en");
        assertThatThrownBy(() -> english.writtenIn("German")).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("code in small letters");
        assertThatThrownBy(() -> english.writtenIn("DE")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Ask.plain("SELECT FROM [Shop]").writtenIn("de"))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("only a question");
    }

    /** Every error kind is found by its name in words, and a name not in the list is refused with the list. */
    @Test
    void everyErrorKindIsFoundByItsName() {
        for (ErrorKind kind : ErrorKind.values()) {
            assertThat(ErrorKind.of(kind.spoken())).isEqualTo(kind);
        }
        assertThat(ErrorKind.values()).hasSize(24);
        assertThat(ErrorKind.of("end-member-not-end-data").fails()).isFalse();
        assertThat(new ErrorKind[] { ErrorKind.of("wrong-order"), ErrorKind.of("missing-filter"),
                ErrorKind.of("wrong-member") })
                .containsExactly(ErrorKind.WRONG_ORDER, ErrorKind.MISSING_FILTER, ErrorKind.WRONG_MEMBER)
                .noneMatch(ErrorKind::fails);
        assertThat(ErrorKind.values()).filteredOn(kind -> kind.sense() == ErrorKind.Sense.TWO_WAY).extracting(
                ErrorKind::spoken).containsExactlyInAnyOrder("wrong-level", "wrong-hierarchy", "wrong-period",
                        "axes-swapped", "wrong-aggregation", "member-form");
        assertThat(ErrorKind.values()).filteredOn(kind -> kind.sense() == ErrorKind.Sense.NONE).extracting(
                ErrorKind::spoken).containsExactlyInAnyOrder("wrong-member", "wrong-measure", "wrong-count",
                        "invented-function", "level-named-like-dimension", "invented-level");
        assertThat(ErrorKind.values()).allMatch(kind -> kind.directions().size() == (kind.sense()
                == ErrorKind.Sense.TWO_WAY ? 2 : 0));
        assertThat(ErrorKind.INVENTED_FUNCTION.fails()).isTrue();
        assertThat(new ErrorKind[] { ErrorKind.of("member-form"), ErrorKind.of("invented-level") })
                .as("a name that is not there fails").allMatch(ErrorKind::fails);
        assertThat(ErrorKind.MEMBER_FORM.directions()).containsExactly("shortened", "expanded");
        assertThatThrownBy(() -> ErrorKind.of("typo")).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("wrong-level");
        assertThat(Quiz.Correct.ACCEPTABLE.spoken()).isEqualTo("acceptable");
        ErrorKind cube = ErrorKind.of("wrong-cube");
        assertThat(cube.sense()).as("a fixed choice of one side: the first cube").isEqualTo(ErrorKind.Sense.DIRECTED);
        assertThat(cube.fails()).as("another cube may answer with its own figures").isFalse();
        assertThat(cube.directions()).as("running or failing is an outcome, not a way").isEmpty();
    }

    /**
     * A wrong-cube answer is the right statement read from another cube: only the cube in each FROM differs; an answer
     * that changes anything else, or reads the same cube, is refused.
     */
    @Test
    void aWrongCubeAnswerChangesOnlyTheCube() {
        String sales = """
                SELECT {[Measures].[Amount]} ON COLUMNS,
                       [Geo].[City].Members ON ROWS
                FROM [Sales]
                WHERE [Time].[2024]
                """;
        Ask asked = Ask.of("Amount by city", "The amount of each city in 2024.", sales);
        ErrorKind cube = ErrorKind.of("wrong-cube");

        Ask quizzed = asked.wrong(cube, sales.replace("[Sales]", "[Returns]"), "Returns has an Amount too.");
        assertThat(quizzed.quiz().answers()).as("the statement read from another cube").extracting(Quiz.Answer::error)
                .containsExactly(cube);
        String subselect = "SELECT {[Measures].[Amount]} ON 0 FROM (SELECT {[Geo].[Jena]} ON 0 FROM [Sales])";
        assertThat(Ask.of("Amount of Jena", "The amount of Jena.", subselect).wrong(cube,
                subselect.replace("[Sales]", "[Returns]"), "Returns has an Amount too.").quiz().answers())
                .as("every FROM, a subselect's too").hasSize(1);
        assertThatThrownBy(() -> asked.wrong(cube, sales.replace("[Sales]", "[Returns]").replace("[Amount]",
                "[Count]"), "Another cube and another measure.")).as("a measure changed beside the cube")
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("changes only the cube");
        assertThatThrownBy(() -> asked.wrong(cube, sales.replace("[Sales]", "[Returns]").replace("[2024]",
                "[2025]"), "Another cube and another year.")).as("a member changed beside the cube")
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("changes only the cube");
        assertThatThrownBy(() -> asked.wrong(cube, sales.replace("WHERE [Time].[2024]", ""), "No year."))
                .as("the same cube").isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("changes only the cube");
        assertThat(asked.wrong(ErrorKind.WRONG_PERIOD, sales.replace("[2024]", "[2025]"), "Another year.")
                .quiz().answers()).as("another kind changes what it changes").hasSize(1);
    }
}
