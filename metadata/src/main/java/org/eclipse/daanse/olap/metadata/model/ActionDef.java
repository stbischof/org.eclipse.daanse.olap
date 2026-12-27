/*
 * Copyright (c) 2026 Contributors to the Eclipse Foundation.
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 * SPDX-License-Identifier: EPL-2.0
 *
 * Contributors:
 *   Stefan Bischof (bipolis.org) - initial
 */
package org.eclipse.daanse.olap.metadata.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Something a client offers on a cell or a member. */
public sealed interface ActionDef {

    String name();

    /**
     * Shows the rows behind a cell.
     *
     * <p>SSAS offers a drill-through on the cells of one measure group (Target {@code MeasureGroupMeasures("Agent
     * Sales")}); a cube may have one per group, each the default of its group. A cell is offered the actions on
     * its measure's group and those on every cell.
     *
     * @param isDefault    whether a plain DRILLTHROUGH without a RETURN clause uses it, on the cells it is offered on
     * @param returns      MDX text naming the levels, properties and measures to return
     * @param measureGroup the measure group on whose cells it is offered; none = every cell
     * @param maximumRows  how many rows its statement returns at most (SSAS MaximumRows); none = the engine's bound
     * @param condition    the MDX condition under which a cell is offered the action, computed at the cell; none = always
     * @param captionIsMdx whether the caption is MDX computed at the cell
     * @param invocation   when a client runs it (SSAS Invocation); none = interactively
     */
    record DrillThrough(String name, boolean isDefault, List<String> returns, String measureGroup,
            Integer maximumRows, String condition, boolean captionIsMdx, Invocation invocation, ElementInfo info)
            implements ActionDef {
        public DrillThrough {
            // kept as given, a null list or entry included, so the model check names it with its path
            // instead of a NullPointerException here
            returns = returns == null ? null : Collections.unmodifiableList(new ArrayList<>(returns));
            invocation = invocation == null ? Invocation.INTERACTIVE : invocation;
        }

        /** Offered wherever its group is, always, with its caption as written, run interactively. */
        public DrillThrough(String name, boolean isDefault, List<String> returns, String measureGroup,
                Integer maximumRows, ElementInfo info) {
            this(name, isDefault, returns, measureGroup, maximumRows, null, false, Invocation.INTERACTIVE, info);
        }

        /** Offered on every cell, with the engine's bound on its rows. */
        public DrillThrough(String name, boolean isDefault, List<String> returns, ElementInfo info) {
            this(name, isDefault, returns, null, null, info);
        }
    }

    /**
     * What an action is offered on (SSAS ActionTargetType): the cube, a dimension, hierarchy or level itself, a member
     * of one of them, or a named set; {@code targets} are the unique names of the elements or the sets' names, the
     * action is offered on any of them, and the cube needs none. SSAS's AttributeMembers names one attribute and is
     * offered on the members of every hierarchy built from it (a City Map on [Geography].[City] is
     * offered on [Geography].[Geography].[City] too); without attributes in the description that is LEVEL_MEMBERS over
     * each such level. Cells are offered drill-through actions only, for now.
     */
    record Target(TargetType type, List<String> targets) {

        public Target {
            // kept as given, a null entry included, so the model check names it with its path
            targets = targets == null ? List.of() : Collections.unmodifiableList(new ArrayList<>(targets));
        }

        /** Offered on one element or set; a null target names none. */
        public Target(TargetType type, String target) {
            this(type, target == null ? List.of() : Collections.singletonList(target));
        }

        /** The cube itself. */
        public static Target cube() {
            return new Target(TargetType.CUBE, List.of());
        }
    }

    /** The kinds of {@link Target}. */
    enum TargetType {
        CUBE, DIMENSION, HIERARCHY, LEVEL, DIMENSION_MEMBERS, HIERARCHY_MEMBERS, LEVEL_MEMBERS, CELLS, SET
    }

    /** What a standard action's content is, as MDSCHEMA_ACTIONS reports it (SSAS ActionType). */
    enum ContentType {
        URL, HTML, STATEMENT, DATASET, ROWSET, COMMAND_LINE, PROPRIETARY
    }

    /** When a client runs an action (SSAS Invocation). */
    enum Invocation {
        INTERACTIVE, ON_OPEN, BATCH
    }

    /**
     * An action whose content an MDX expression computes where it is offered (SSAS StandardAction). The caption is the
     * one of {@code info}, MDX when {@code captionIsMdx}; a {@code condition} (MDX, none = always) decides whether it
     * is offered at all; {@code application} names what runs a proprietary action.
     */
    record Standard(String name, Target target, String condition, ContentType type, String expression,
            boolean captionIsMdx, String application, Invocation invocation, ElementInfo info) implements ActionDef {
    }

    /**
     * An action that opens a report (SSAS ReportAction): {@code server} and {@code path} name it, each of
     * {@code parameters} has an MDX value computed where it is offered, each of {@code formatParameters} a fixed
     * text.
     */
    record Report(String name, Target target, String condition, String server, String path,
            List<Parameter> parameters, List<Parameter> formatParameters, boolean captionIsMdx, Invocation invocation,
            ElementInfo info) implements ActionDef {

        public Report {
            parameters = List.copyOf(parameters);
            formatParameters = List.copyOf(formatParameters);
        }
    }

    /** A named value of a report: MDX for a report parameter, text for a format parameter. */
    record Parameter(String name, String value) {
    }
}
