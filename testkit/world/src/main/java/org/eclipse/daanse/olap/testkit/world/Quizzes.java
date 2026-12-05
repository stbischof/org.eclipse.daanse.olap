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

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.OptionalInt;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.function.Supplier;

import org.eclipse.daanse.olap.api.result.Result;
import org.eclipse.daanse.olap.testkit.result.QueryOutcome;
import org.eclipse.daanse.olap.testkit.result.ResultView;

/**
 * Runs the quizzes of a world's questions ({@link Ask#wrong}, {@link Ask#acceptable}) and guards them. A question is
 * noted when it is asked, with what its right answer gave; its other answers run when the world closes -- run inside
 * the test, they would fill the caches and the statement counts a test checks. Each answer is put into words
 * ({@link AnswerText}, by the members' unique names where the question says so, {@link Ask#byUniqueName}), and the
 * guard holds per question:
 * <ul>
 * <li>a wrong answer gives another result than the right one, or fails;</li>
 * <li>a second right statement gives what the right one gives;</li>
 * <li>an answer that fails, fails past the parser: a reader would write it;</li>
 * <li>an answer of a kind that fails by its nature fails; an acceptable answer answers;</li>
 * <li>the right answer is explained, by {@link Ask#explained} or the Javadoc of its test method, where the sources
 * are known;</li>
 * <li>both arts answer the quiz alike.</li>
 * </ul>
 * Every problem of a world is said in one failure when it closes. With the ledger on, each question's quiz is written
 * as one line ({@code "record":"quiz"}).
 */
public final class Quizzes {

    /**
     * {@code -Ddaanse.worlds.quiz}: {@code run} (the default) runs every quiz; {@code ledger} only while the ledger is
     * on; {@code off} never.
     */
    public static final String PROPERTY = "daanse.worlds.quiz";

    private static final String PARSER = "org.eclipse.daanse.mdx.parser";
    private static final String DECLINED = "does not support extra aggregate";

    /** A question asked of a world whose quiz waits for the world to close. */
    private record Pending(String className, String method, String art, List<String> roles, String locale, Ask ask,
            String right, Map<String, Object> grid, Function<String, QueryOutcome> run) {
    }

    /** What the first art of a question answered, until the second compares. */
    private record Seen(String art, List<String> texts, List<String> mdx) {
    }

    private static final Map<Object, List<Pending>> PENDING = new IdentityHashMap<>();
    private static final Map<String, Seen> SEEN = new ConcurrentHashMap<>();

    private Quizzes() {
    }

    /**
     * A question asked of a world and what it was answered by.
     *
     * @param answers the right answer first, then the others in the order they were given
     */
    public record Answered(String className, String method, String art, List<String> roles, String locale, Ask ask,
            List<Answer> answers) {
    }

    /**
     * An answer of a quiz as it ran.
     *
     * @param correct     how right it is
     * @param error       the kind of mistake, null on a right answer
     * @param counters    the kinds of mistake the right answer's construct is elsewhere, in the order named; empty on
     *                    the other answers
     * @param mdx         the statement
     * @param result      what it gave in words ({@link AnswerText})
     * @param message     the engine's message where it failed, else null
     * @param explanation why it is right, wrong or acceptable; null where nothing says it
     * @param grid        the answer as the ledger writes one, null where it failed or the ledger is off
     * @param direction   the way a mistake of a two-way kind goes, null where none is named
     */
    public record Answer(Quiz.Correct correct, ErrorKind error, List<ErrorKind> counters, String mdx, String result,
            String message, String explanation, Map<String, Object> grid, String direction) {

        public Answer {
            counters = List.copyOf(counters);
        }
    }

    /**
     * Notes the question's right answer, read from the engine's result; its wrong and acceptable answers run on
     * {@code run} when the world closes.
     *
     * @param owner the opened world the answers run in, which hands them over at {@link #closing}
     */
    public static void asked(Object owner, String art, Ask ask, List<String> roles, String locale, Result right,
            Function<String, QueryOutcome> run) {
        if (!taken(ask)) {
            return;
        }
        note(owner, art, ask, roles, locale, AnswerText.of(right, ask.quiz().uniqueNames()),
                WorldLedger.active() ? WorldLedger.result(right) : null, run);
    }

    /** Notes the question's right answer as a provider world ran it ({@link World#run(Ask)}). */
    public static void asked(Object owner, String art, Ask ask, List<String> roles, String locale, QueryOutcome right,
            Function<String, QueryOutcome> run) {
        if (!taken(ask)) {
            return;
        }
        note(owner, art, ask, roles, locale, AnswerText.of(right, ask.quiz().uniqueNames()),
                WorldLedger.active() ? right.view().map(WorldLedger::result).orElse(null) : null, run);
    }

    /** Whether the quiz of the question is to run; a quiz without an answer beside the right one is refused. */
    private static boolean taken(Ask ask) {
        if (!ask.quiz().declared()) {
            return false;
        }
        if (!ask.quiz().asks()) {
            throw new IllegalStateException("a quiz has at least one wrong or acceptable answer:\n" + ask.mdx());
        }
        String mode = System.getProperty(PROPERTY, "run");
        return switch (mode) {
        case "off" -> false;
        case "ledger" -> WorldLedger.active();
        default -> true;
        };
    }

    private static void note(Object owner, String art, Ask ask, List<String> roles, String locale, String right,
            Map<String, Object> grid, Function<String, QueryOutcome> run) {
        WorldLedger.Asker test = WorldLedger.caller();
        Pending pending = new Pending(test == null ? null : test.className(),
                test == null ? null : test.methodName(), art, List.copyOf(roles), locale, ask, right, grid, run);
        synchronized (PENDING) {
            PENDING.computeIfAbsent(owner, o -> new ArrayList<>()).add(pending);
        }
    }

    /**
     * Runs the answers of every question asked of {@code owner}, in the order asked, guards them and, with the ledger
     * on, writes each question's quiz. A problem of any question fails, all of them in one message.
     *
     * @return the questions with their answers as they ran, empty where none had a quiz
     */
    public static List<Answered> closing(Object owner, String art) {
        List<Pending> pending;
        synchronized (PENDING) {
            pending = PENDING.remove(owner);
        }
        if (pending == null) {
            return List.of();
        }
        List<Answered> answered = new ArrayList<>();
        List<String> problems = new ArrayList<>();
        for (Pending question : pending) {
            Answered done = run(question, problems);
            answered.add(done);
            agree(done, problems);
            if (WorldLedger.active()) {
                WorldLedger.quizLine(done.className(), done.method(), art, done.roles(), done.locale(), done.ask().mdx(),
                        line(done));
            }
        }
        if (!problems.isEmpty()) {
            throw new AssertionError("the quiz of " + pending.get(0).className() + " does not hold:\n"
                    + String.join("\n\n", problems));
        }
        return answered;
    }

    private static Answered run(Pending question, List<String> problems) {
        Quiz quiz = question.ask().quiz();
        List<Answer> answers = new ArrayList<>();
        String explained = quiz.explanation().orElseGet(() -> methodDoc(question.className(), question.method()));
        answers.add(new Answer(Quiz.Correct.TRUE, null, quiz.counters(), question.ask().mdx(),
                question.right(), null, explained, question.grid(), null));
        if (explained == null && System.getProperty(WorldLedger.SOURCES) != null) {
            problems.add("the right answer needs an explanation: .explained(...) or a Javadoc on "
                    + question.method() + ":\n" + question.ask().mdx());
        }
        for (Quiz.Answer given : quiz.answers()) {
            QueryOutcome outcome = question.run().apply(given.mdx());
            String text = AnswerText.of(outcome, quiz.uniqueNames());
            String message = outcome.failure().map(AnswerText::message).orElse(null);
            Map<String, Object> grid = WorldLedger.active() ? outcome.view().map(WorldLedger::result).orElse(null)
                    : null;
            answers.add(new Answer(given.correct(), given.error(), List.of(), given.mdx(), text, message,
                    given.explanation(), grid, given.direction().orElse(null)));
            if (given.correct() == Quiz.Correct.TRUE) {
                if (!outcome.succeeded()) {
                    problems.add("a second right statement answers; this one fails: " + message + "\n" + given.mdx());
                } else if (!text.equals(question.right())) {
                    problems.add("the second right statement gives " + text + " where the right one gives "
                            + question.right() + ":\n" + given.mdx());
                }
                continue;
            }
            String kind = given.error().spoken();
            if (outcome.failure().isPresent() && inParser(outcome.failure().get())) {
                problems.add("the answer (" + kind + ") fails in the parser, so it is no statement a reader would"
                        + " write: " + message + "\n" + given.mdx());
            } else if (given.correct() == Quiz.Correct.FALSE && text.equals(question.right())) {
                problems.add("the wrong answer (" + kind + ") gives what the right one gives -- " + text + " -- so it"
                        + " shows no " + kind + " here: change the data or the question so that it does, or leave it"
                        + " out:\n" + given.mdx());
            } else if (given.error().fails() && outcome.succeeded()) {
                problems.add("an answer of kind " + kind + " fails by its kind; this one answered " + text + ":\n"
                        + given.mdx());
            } else if (given.correct() == Quiz.Correct.ACCEPTABLE && !outcome.succeeded()) {
                problems.add("an acceptable answer answers; this one fails: " + message + "\n" + given.mdx());
            }
        }
        return new Answered(question.className(), question.method(), question.art(), question.roles(),
                question.locale(), question.ask(), List.copyOf(answers));
    }

    /**
     * Both arts answer a quiz alike: the first art to close notes its texts, the second compares and forgets them. A
     * question whose answer a database other than the gate's declines is not compared.
     */
    private static void agree(Answered done, List<String> problems) {
        if (done.answers().stream().anyMatch(a -> a.message() != null && a.message().contains(DECLINED))
                && !"duckdb".equals(database())) {
            return;
        }
        String key = done.className() + "#" + done.method() + " " + done.roles() + " " + done.locale() + " "
                + done.ask().mdx();
        List<String> texts = done.answers().stream().map(Answer::result).toList();
        List<String> mdx = done.answers().stream().map(Answer::mdx).toList();
        SEEN.compute(key, (k, seen) -> {
            if (seen == null || seen.art().equals(done.art())) {
                return new Seen(done.art(), texts, mdx);
            }
            for (int i = 0; i < Math.min(texts.size(), seen.texts().size()); i++) {
                if (!texts.get(i).equals(seen.texts().get(i))) {
                    problems.add("the arts answer the quiz differently, " + seen.art() + ": " + seen.texts().get(i)
                            + " | " + done.art() + ": " + texts.get(i) + "\n" + mdx.get(i));
                }
            }
            return null;
        });
    }

    private static String database() {
        String chosen = System.getProperty("daanse.test.db", System.getenv("DAANSE_TEST_DB"));
        return chosen == null || chosen.isBlank() ? "duckdb" : chosen.toLowerCase(java.util.Locale.ROOT);
    }

    private static boolean inParser(Throwable failure) {
        java.util.Set<Throwable> seen = java.util.Collections.newSetFromMap(new IdentityHashMap<>());
        for (Throwable t = failure; t != null && seen.add(t); t = t.getCause()) {
            if (t.getClass().getName().startsWith(PARSER)) {
                return true;
            }
        }
        return false;
    }

    /** The Javadoc of the test method in the sources the run knows, without held-out catalogs; null where none. */
    private static String methodDoc(String className, String method) {
        String sources = System.getProperty(WorldLedger.SOURCES);
        if (sources == null || className == null || method == null) {
            return null;
        }
        try {
            return WorldsExport.methodDoc(Path.of(sources), className, method);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** The quiz of a question as its ledger line holds it. */
    private static Map<String, Object> line(Answered done) {
        Map<String, Object> quiz = new LinkedHashMap<>();
        quiz.put("question", done.ask().longQuestion().orElse(null));
        quiz.put("language", done.ask().language());
        done.ask().quiz().hint().ifPresent(hint -> quiz.put("hint", hint));
        List<Object> answers = new ArrayList<>();
        for (Answer answer : done.answers()) {
            Map<String, Object> a = new LinkedHashMap<>();
            a.put("correct", answer.correct().spoken());
            if (answer.error() != null) {
                a.put("error", answer.error().spoken());
            }
            // the first counter as a quiz of one names it; all of them where there are several
            if (!answer.counters().isEmpty()) {
                a.put("counter", answer.counters().get(0).spoken());
            }
            if (answer.counters().size() > 1) {
                a.put("counters", answer.counters().stream().map(ErrorKind::spoken).toList());
            }
            if (answer.direction() != null) {
                a.put("direction", answer.direction());
            }
            a.put("mdx", answer.mdx());
            a.put("result", answer.result());
            if (answer.message() != null) {
                a.put("message", answer.message());
            }
            if (answer.explanation() != null) {
                a.put("explanation", answer.explanation());
            }
            if (answer.grid() != null) {
                a.put("grid", answer.grid());
            }
            answers.add(a);
        }
        quiz.put("answers", answers);
        return quiz;
    }

    /**
     * The outcome of a statement run the way a small world runs it ({@code connection.execute(parseQuery)}): the result
     * read into a view, or the failure.
     */
    public static QueryOutcome outcome(String mdx, Supplier<Result> run) {
        long start = System.nanoTime();
        try {
            Result result = Objects.requireNonNull(run.get(), "result");
            return QueryOutcome.succeeded(mdx, ResultView.of(result), Duration.ofNanos(System.nanoTime() - start),
                    OptionalInt.empty(), OptionalInt.empty());
        } catch (RuntimeException failure) {
            return QueryOutcome.failed(mdx, failure, Duration.ofNanos(System.nanoTime() - start));
        }
    }
}
