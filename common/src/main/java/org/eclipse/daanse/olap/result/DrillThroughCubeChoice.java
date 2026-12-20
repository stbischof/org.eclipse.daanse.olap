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
package org.eclipse.daanse.olap.result;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

import org.eclipse.daanse.olap.api.element.Cube;
import org.eclipse.daanse.olap.api.element.Measure;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.eclipse.daanse.olap.api.element.MeasureGroup;
import org.eclipse.daanse.olap.api.element.Member;

/**
 * Which measure group carries the rows behind a cell.
 *
 * <p>A cell's coordinates name the rows; the group of its measure says which facts they are -- SSAS drills through one
 * measure group at a time. Usually the cell's measure answers it. Two cases need a rule:
 *
 * <ul>
 * <li>Two stored measures from groups over different facts: no rows. There is no single set of rows that
 * would answer both.</li>
 * <li>A cell whose measure names no facts at all -- a constant, or an expression over no measure: the groups of the
 * cube asked of answer, if they stand for the same facts. A cube over one set of facts has that one; one whose groups
 * read several -- a virtual cube -- has none to name, and the answer depends on
 * {@link Mode}.</li>
 * </ul>
 */
public final class DrillThroughCubeChoice {

    /** Says which way a decision went, for the question "why is no drill-through offered here?". */
    private static final Logger LOGGER =
            LoggerFactory.getLogger(DrillThroughCubeChoice.class);

    /** What to answer where a cube's groups read more than one set of facts. */
    public enum Mode {

        /** No rows: an arbitrary set is worse than none. */
        NONE,

        /**
         * The set declared first, which the older line of this engine answered. The order of the measures
         * then decides which rows a client is shown, so a catalog is warned where this takes effect.
         */
        FIRST_FACT_SET;

        /** The mode of this name, {@link #NONE} for a name that is none of them. */
        public static Mode named(String name) {
            if (name == null) {
                return NONE;
            }
            return switch (name.trim().toUpperCase(Locale.ROOT)) {
            case "FIRST_FACT_SET", "FIRSTFACTSET", "FIRST" -> FIRST_FACT_SET;
            default -> NONE;
            };
        }
    }

    private DrillThroughCubeChoice() {
    }

    /**
     * The measure group whose rows lie behind these coordinates, empty when none does.
     *
     * @param coordinates the members of the cell, its measure among them
     * @param queried     the cube the statement was asked of
     * @param mode        what to answer where the cube's groups read several sets of facts
     */
    public static Optional<MeasureGroup> groupBehind(Member[] coordinates, Cube queried, Mode mode) {
        Visitor visitor = new Visitor();
        if (!visitor.accepts(coordinates)) {
            return Optional.empty();
        }
        if (visitor.group != null) {
            return Optional.of(visitor.group);
        }
        // No measure named a group: the coordinates alone say which rows are meant, so the groups of the cube asked
        // of answer -- one set of facts among them, or the mode decides
        return queried == null ? Optional.empty() : oneFactSetOf(queried, mode);
    }

    /**
     * The stored measures the members of a cell lead to, in the order they are met: a stored measure
     * itself, and the ones a formula reads where the formula does no more than combine them with
     * arithmetic, {@code CoalesceEmpty} and constants. Empty where the formula does more, which is the
     * same reading {@link #groupBehind(Member[], Cube, Mode)} applies.
     *
     * <p>Rows behind a cell are the facts of a group restricted by the cell's coordinates, so any of these
     * measures addresses the same rows. A source that needs a stored measure to ask for them can take the
     * first.
     *
     * @param coordinates the members of the cell, its measure among them
     */
    public static List<Member> storedMeasuresBehind(Member[] coordinates) {
        Visitor visitor = new Visitor();
        return visitor.accepts(coordinates) ? List.copyOf(visitor.measures) : List.of();
    }

    /**
     * The sets of facts a cube's measures are read from, as the groups of its stored measures in the order the cube
     * lists them. Groups that stand for the same facts count once.
     */
    public static List<MeasureGroup> factSetsOf(Cube cube) {
        List<MeasureGroup> distinct = new ArrayList<>();
        for (Member measure : measuresOf(cube)) {
            Optional<MeasureGroup> facts = measure.standsFor() instanceof Measure named ? named.getMeasureGroup()
                    : Optional.empty();
            if (facts.isPresent() && distinct.stream().noneMatch(seen -> seen.standsForTheSameFactsAs(facts.get()))) {
                distinct.add(facts.get());
            }
        }
        return distinct;
    }

    private static Optional<MeasureGroup> oneFactSetOf(Cube cube, Mode mode) {
        List<MeasureGroup> factSets = factSetsOf(cube);
        if (factSets.size() == 1) {
            return Optional.of(factSets.getFirst());
        }
        if (factSets.isEmpty()) {
            LOGGER.debug("no rows behind a cell of cube {}: none of its measures reads facts", cube.getName());
            return Optional.empty();
        }
        if (mode == Mode.FIRST_FACT_SET) {
            LOGGER.debug("a cell of cube {} names no fact, so its rows are read from {}, declared first of {}",
                    cube.getName(), factSets.getFirst().getName(), factSets.size());
            return Optional.of(factSets.getFirst());
        }
        LOGGER.debug("no rows behind a cell of cube {} that names no fact: its groups read {} fact sets",
                cube.getName(), factSets.size());
        return Optional.empty();
    }

    private static Iterable<Member> measuresOf(Cube cube) {
        Set<Member> measures = new LinkedHashSet<>();
        if (cube.getMeasures() != null) {
            measures.addAll(cube.getMeasures());
        }
        return measures;
    }

    /**
     * What a member means when the rows behind a cell are looked for: a stored measure names the group the
     * rows live in, a member standing for another is followed to it, and a calculated member is followed
     * into its formula by the base.
     */
    private static final class Visitor extends DrillThroughExpressionCheck {

        private MeasureGroup group;
        private final List<Member> measures = new ArrayList<>();

        @Override
        protected void handleMember(Member member) {
            if (member.getHierarchy() != null && member.getHierarchy().isScenario()) {
                // The stand a cell is read under is no coordinate of it: it says which values are in force,
                // and its member is worked out by a formula for exactly that reason. Following it would make
                // every cell of a catalog that takes writes unreachable.
                return;
            }
            Member stands = member.standsFor();
            if (stands != member) {
                handleMember(stands);
                return;
            }
            if (member instanceof Measure measure) {
                Optional<MeasureGroup> facts = measure.isCalculated() ? Optional.empty() : measure.getMeasureGroup();
                if (facts.isEmpty()) {
                    // a measure over no facts is in no group; its formula may name one
                    super.handleMember(member);
                    return;
                }
                if (group == null) {
                    group = facts.get();
                } else if (!group.standsForTheSameFactsAs(facts.get())) {
                    // two measures over different facts: no single set of rows answers both
                    throw tooComplex();
                }
                measures.add(member);
                return;
            }
            // Any other member names a coordinate, not a set of facts, and a formula of its own says
            // nothing about where the rows live -- Aggregate({a, b}) on an axis leaves the cube as clear
            // as a plain member does. Whether such a formula makes the cell itself undrillable is asked
            // once, by the cell, and a count is answered even where it is: the constraint is dropped
            // rather than the question.
        }
    }
}
