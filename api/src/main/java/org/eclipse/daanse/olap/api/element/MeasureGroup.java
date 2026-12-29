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
package org.eclipse.daanse.olap.api.element;

import java.util.List;
import java.util.Locale;

/**
 * The measures of a cube that are read from one set of facts.
 *
 * <p>A group, not the cube, reads facts: its measures share the facts' granularity, and the facts carry a
 * coordinate for the dimensions the group reaches and none for the others. A cube shows one group or several,
 * as Analysis Services shows every cube; a virtual cube is a cube whose groups read the facts of other cubes.
 */
public interface MeasureGroup {

    /** The name a client sees, MEASUREGROUP_NAME on the wire. */
    String getName();

    /** The text a client shows for the group, MEASUREGROUP_CAPTION; its name unless the catalog says otherwise. */
    default String getCaption() {
        return getName();
    }

    /** What the catalog says about the group; {@code null} for nothing. */
    default String getDescription() {
        return null;
    }

    /** The caption, description or display folder in a language; without a translation the own text. */
    default String getLocalized(OlapElement.LocalizedProperty property, Locale locale) {
        return switch (property) {
        case CAPTION -> getCaption();
        case DESCRIPTION -> getDescription();
        case DISPLAY_FOLDER -> null;
        };
    }

    /** The cube that shows this group. */
    Cube getCube();

    /** The stored measures of the group, in the order the cube shows them. */
    List<Member> getMeasures();

    /**
     * Whether the facts of this group carry a coordinate for that dimension. A dimension the group does not reach
     * says nothing about its measures: a cell there is empty, or, where the group says so, the whole of the
     * dimension ({@link #ignoreUnrelatedDimensions()}).
     */
    boolean reaches(Dimension dimension);

    /**
     * Whether a member of a dimension the group does not reach is read as the whole of that dimension instead
     * of leaving the cell empty (in Analysis Services the IgnoreUnrelatedDimensions of a measure group).
     */
    boolean ignoreUnrelatedDimensions();

    /**
     * Whether the rows behind this group are the rows behind that one: two groups over the same facts, perhaps in
     * different cubes. A group that cannot tell stands only for itself.
     */
    default boolean standsForTheSameFactsAs(MeasureGroup other) {
        return this == other;
    }
}
