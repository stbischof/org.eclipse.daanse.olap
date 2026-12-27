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
package org.eclipse.daanse.olap.api.element;

import java.util.List;
import java.util.Optional;

import org.eclipse.daanse.olap.api.action.OlapAction;

/**
 * An action a cube offers beside drill-through: SSAS's standard and report actions. A client asks MDSCHEMA_ACTIONS
 * with a coordinate; the action is offered where the coordinate is its target, or a member of it, and its condition
 * holds there, with caption and content computed in the coordinate's context.
 */
public interface TargetedAction extends OlapAction {

    /** What an action is offered on (SSAS ActionTargetType); attributes and cells are not offered yet. */
    enum TargetType {
        CUBE, DIMENSION, HIERARCHY, LEVEL, DIMENSION_MEMBERS, HIERARCHY_MEMBERS, LEVEL_MEMBERS, SET
    }

    /** When a client runs the action, with the MDSCHEMA_ACTIONS INVOCATION code. */
    enum Invocation {
        INTERACTIVE(1), ON_OPEN(2), BATCH(4);

        private final int code;

        Invocation(int code) {
            this.code = code;
        }

        public int code() {
            return code;
        }
    }

    /** What a standard action's content is, with the MDSCHEMA_ACTIONS ACTION_TYPE code. */
    enum ContentType {
        URL(0x01), HTML(0x02), STATEMENT(0x04), DATASET(0x08), ROWSET(0x10), COMMAND_LINE(0x20), PROPRIETARY(0x40);

        private final int code;

        ContentType(int code) {
            this.code = code;
        }

        public int code() {
            return code;
        }
    }

    /** How the content is made where the action is offered. */
    sealed interface Content {

        /** Content that an MDX expression computes (SSAS StandardAction). */
        record Expression(ContentType type, String mdx, Optional<String> application) implements Content {
        }

        /**
         * A report on a server (SSAS ReportAction): each parameter's value is MDX computed where the action is
         * offered, each format parameter's a fixed text.
         */
        record Report(String server, String path, List<Parameter> parameters, List<Parameter> formatParameters)
                implements Content {

            public Report {
                parameters = List.copyOf(parameters);
                formatParameters = List.copyOf(formatParameters);
            }
        }
    }

    /** A named value of a report. */
    record Parameter(String name, String value) {
    }

    TargetType targetType();

    /**
     * The dimensions, hierarchies or levels the action is offered on or on whose members, any of them; none for the
     * cube and a set. SSAS's AttributeMembers is offered on every level built from the attribute.
     */
    List<OlapElement> targetElements();

    /** The names of the sets the action is offered on, any of them; none for any other target. */
    List<String> targetSets();

    /** The MDX condition under which the action is offered; none = always. */
    Optional<String> condition();

    /** Whether {@link #getCaption()} is MDX to compute where the action is offered. */
    boolean captionIsMdx();

    Invocation invocation();

    Content content();
}
