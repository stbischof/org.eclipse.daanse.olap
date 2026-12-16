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

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * The quiz of a question ({@link Ask}): its statement is the right answer, beside which a second right statement may
 * stand; beside them stand wrong answers, each with the kind of mistake it makes, and acceptable ones, which are not
 * wrong but not what was asked. Every answer is a statement that runs; what it gives is written in words when the
 * world closes ({@link Quizzes}).
 *
 * @param explanation why the right answer is right, absent where the test method's Javadoc says it
 * @param hint        a sentence a reader is shown before the answers, absent where none is written
 * @param counters    the kinds of mistake the right answer's construct is elsewhere, in the order named; empty where
 *                    it is none
 * @param answers     the further right, the wrong and the acceptable answers, in the order they were given
 * @param uniqueNames whether the answers are told apart by the unique names of the members they give, not by their
 *                    captions: a question of structure, where a caption may stand under two parents
 */
public record Quiz(Optional<String> explanation, Optional<String> hint, List<ErrorKind> counters,
        List<Answer> answers, boolean uniqueNames) {

    /** The quiz of a question without one. */
    public static final Quiz NONE = new Quiz(Optional.empty(), Optional.empty(), List.of(), List.of(), false);

    public Quiz {
        counters = List.copyOf(counters);
        answers = List.copyOf(answers);
    }

    /** How right an answer is. */
    public enum Correct {
        /** The answer to the question. */
        TRUE,
        /** Not wrong, but not what was asked: it adds or leaves out what the question does not name. */
        ACCEPTABLE,
        /** A mistake of its kind. */
        FALSE;

        /** The value in words: {@code true}, {@code acceptable}, {@code false}. */
        public String spoken() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    /**
     * An answer beside the right one.
     *
     * @param correct     {@link Correct#FALSE} or {@link Correct#ACCEPTABLE}; {@link Correct#TRUE} for a second right
     *                    statement
     * @param error       the kind of mistake it makes, null on a second right statement
     * @param mdx         the statement as written
     * @param explanation why it is wrong, or why it is acceptable only
     * @param direction   the way a mistake of a two-way kind goes ({@link ErrorKind#directions()}), absent where it
     *                    names none
     */
    public record Answer(Correct correct, ErrorKind error, String mdx, String explanation, Optional<String> direction) {

        Answer toward(String way) {
            return new Answer(correct, error, mdx, explanation, Optional.of(way));
        }
    }

    /** Whether the quiz has an answer beside the right one. */
    public boolean asks() {
        return !answers.isEmpty();
    }

    /**
     * Whether anything of a quiz was written: an answer, an explanation, a hint, a counter or the telling by unique
     * name.
     */
    public boolean declared() {
        return asks() || explanation.isPresent() || hint.isPresent() || !counters.isEmpty() || uniqueNames;
    }

    Quiz withAnswer(Answer answer) {
        List<Answer> more = new ArrayList<>(answers);
        more.add(answer);
        return new Quiz(explanation, hint, counters, more, uniqueNames);
    }

    Quiz withDirection(String way) {
        List<Answer> more = new ArrayList<>(answers);
        more.set(more.size() - 1, more.get(more.size() - 1).toward(way));
        return new Quiz(explanation, hint, counters, more, uniqueNames);
    }

    Quiz withExplanation(String text) {
        return new Quiz(Optional.of(text), hint, counters, answers, uniqueNames);
    }

    Quiz withHint(String text) {
        return new Quiz(explanation, Optional.of(text), counters, answers, uniqueNames);
    }

    Quiz withCounter(ErrorKind kind) {
        List<ErrorKind> more = new ArrayList<>(counters);
        more.add(kind);
        return new Quiz(explanation, hint, more, answers, uniqueNames);
    }

    Quiz byUniqueNames() {
        return new Quiz(explanation, hint, counters, answers, true);
    }
}
