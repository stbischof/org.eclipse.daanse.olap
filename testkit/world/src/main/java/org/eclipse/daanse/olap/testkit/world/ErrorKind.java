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

import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

/**
 * The kinds of mistake a wrong answer of a quiz makes ({@link Ask#wrong}), a closed list: each kind has a name in
 * words, the way the export and the model file spell it, says whether an answer of its kind fails by its nature, and
 * has its {@link Sense}: whether the mistake points one way, two ways or none, which decides how its pairs are kept in
 * balance ({@link QuizSpread}).
 */
public enum ErrorKind {

    /** Children where the question asks for the members two or more levels down. */
    CHILDREN_FOR_DESCENDANTS("children-for-descendants", false, Sense.DIRECTED),
    /**
     * The question asks for an order; the answer keeps the order of the list. In a counter question none is asked and
     * the answer sorts.
     */
    MISSING_ORDER("missing-order", false, Sense.DIRECTED),
    /** The measure is put into the slicer instead of onto an axis. */
    MEASURE_IN_WHERE("measure-in-where", false, Sense.DIRECTED),
    /** Another hierarchy than the one the question means, of the same or of another dimension. */
    WRONG_HIERARCHY("wrong-hierarchy", false, Sense.TWO_WAY, "default", "other"),
    /** A year the question does not name narrows the answer. */
    UNASKED_YEAR("unasked-year", false, Sense.DIRECTED),
    /** A level above or below the one the question names. */
    WRONG_LEVEL("wrong-level", false, Sense.TWO_WAY, "coarser", "finer"),
    /** Another count than the one the question names. */
    WRONG_COUNT("wrong-count", false, Sense.NONE),
    /**
     * Rows without data stay where the question wants only those with data. In a counter question the empty rows are
     * asked for and the answer drops them.
     */
    MISSING_NON_EMPTY("missing-non-empty", false, Sense.DIRECTED),
    /** Another aggregation than the question asks for: a sum for a mean, a count for a sum. */
    WRONG_AGGREGATION("wrong-aggregation", false, Sense.TWO_WAY, "sum", "other"),
    /** Another period than the one the question names. */
    WRONG_PERIOD("wrong-period", false, Sense.TWO_WAY, "earlier", "later"),
    /** Invents a level named like its dimension instead of the finest level there is. */
    LEVEL_NAMED_LIKE_DIMENSION("level-named-like-dimension", true, Sense.NONE),
    /** The question fixes what goes across and what goes down; the answer swaps them. */
    AXES_SWAPPED("axes-swapped", false, Sense.TWO_WAY, "wide", "tall"),
    /** The question asks for a breakdown; the answer puts the members into the slicer. */
    AXIS_IN_WHERE("axis-in-where", false, Sense.DIRECTED),
    /** A share "above 5 %" is written as above 5 instead of as a fraction of the whole. */
    PERCENT_AS_NUMBER("percent-as-number", false, Sense.DIRECTED),
    /** Calls a function that does not exist. */
    INVENTED_FUNCTION("invented-function", true, Sense.NONE),
    /** "The last (or first) period with data" taken as the last (or first) member instead of the last non-empty. */
    END_MEMBER_NOT_END_DATA("end-member-not-end-data", false, Sense.DIRECTED),
    /** A calculated member belongs on a hierarchy of the question; the answer calculates it among the measures. */
    CALC_WRONG_HIERARCHY("calc-wrong-hierarchy", false, Sense.DIRECTED),
    /** A measure with a similar name. */
    WRONG_MEASURE("wrong-measure", false, Sense.NONE),
    /**
     * The question asks for one end, the largest or the smallest; the answer sorts or picks from the other end. Its
     * counter questions ask for the smallest first.
     */
    WRONG_ORDER("wrong-order", false, Sense.DIRECTED),
    /**
     * The question keeps only the members past a threshold; the answer forgets the filter and keeps them all. In a
     * counter question every member is asked for and the answer filters.
     */
    MISSING_FILTER("missing-filter", false, Sense.DIRECTED),
    /** Another member of the level the question means: a neighbour, a namesake or one of similar name. */
    WRONG_MEMBER("wrong-member", false, Sense.NONE),
    /**
     * A member written in another form than the catalog has it: shortened (an abbreviation, a dropped word, a short
     * year span) or expanded (a word spelled out, a longer translation). The name is no child of its parent, so the
     * statement fails; the way is told by the length against the catalog's form.
     */
    MEMBER_FORM("member-form", true, Sense.TWO_WAY, "shortened", "expanded"),
    /** Invents a level from words of the question, one the hierarchy does not have. */
    INVENTED_LEVEL("invented-level", true, Sense.NONE),
    /**
     * The right statement read from another cube of the catalog: it fails where that cube lacks a measure, a dimension
     * or a member the statement names, and runs with other figures where it has them all. In a counter question the
     * right cube is not the first of the catalog and the wrong answer reads the first.
     */
    WRONG_CUBE("wrong-cube", false, Sense.DIRECTED);

    /**
     * Whether a kind of mistake has a direction. A model trained on the pairs learns the feature that tells the right
     * answer from the wrong one; where every wrong answer of a kind lacks a construct, it learns to use that construct
     * always.
     */
    public enum Sense {
        /**
         * The mistake is a construct that is right elsewhere (an order, a filter, NON EMPTY, a year in the slicer ...),
         * or a fixed choice of one side: the kind needs counter questions, where the construct is right and a wrong
         * answer does the opposite ({@link Ask#counter}).
         */
        DIRECTED,
        /**
         * The mistake goes one of two ways (too coarse or too fine, a sum for a mean or the reverse): the kind needs no
         * counter questions, but its wrong answers say their way ({@link Ask#toward}) and neither way dominates.
         */
        TWO_WAY,
        /** The mistake has no direction (another member, measure or count), or the answer fails: neither is needed. */
        NONE
    }

    private final String spoken;
    private final boolean fails;
    private final Sense sense;
    private final List<String> directions;

    ErrorKind(String spoken, boolean fails, Sense sense, String... directions) {
        this.spoken = spoken;
        this.fails = fails;
        this.sense = sense;
        this.directions = List.of(directions);
    }

    /** The name in words, as the export and the model file write it: {@code children-for-descendants}. */
    public String spoken() {
        return spoken;
    }

    /** Whether an answer of this kind fails by its nature: it names what is not there. */
    public boolean fails() {
        return fails;
    }

    /** Whether the mistake points one way, two ways or none. */
    public Sense sense() {
        return sense;
    }

    /**
     * The two ways a mistake of a {@link Sense#TWO_WAY} kind goes, as a wrong answer names its way ({@link Ask#toward}):
     * {@code coarser} or {@code finer} for a level; {@code default} where the answer falls back to the default hierarchy
     * of a dimension instead of the one meant, {@code other} where it reads another hierarchy; {@code earlier} or {@code later} for the period the answer reads; {@code sum} or
     * {@code other} for the aggregation the answer takes instead of the one asked; {@code wide} or
     * {@code tall} for the table a swapped answer gives (at least as many columns as rows, or fewer);
     * {@code shortened} or {@code expanded} for a member written with fewer or more letters than the catalog's form.
     * Empty for the other kinds.
     */
    public List<String> directions() {
        return directions;
    }

    /** The kind of this name in words; a name not in the list is refused with the list. */
    public static ErrorKind of(String spoken) {
        for (ErrorKind kind : values()) {
            if (kind.spoken.equals(spoken)) {
                return kind;
            }
        }
        throw new IllegalArgumentException("no error kind '" + spoken + "'; the kinds are "
                + Arrays.stream(values()).map(ErrorKind::spoken).collect(Collectors.joining(", ")));
    }
}
