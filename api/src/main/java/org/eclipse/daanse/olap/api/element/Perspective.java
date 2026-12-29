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

import java.util.Locale;
import java.util.Optional;

/**
 * A name under which a client sees part of one cube (Analysis Services' Perspective).
 *
 * <p>A perspective is a mask, not a cube: a query on it reads its cube, with the cube's facts, roles,
 * drill-through and writeback. What it changes is what a client is shown -- the metadata rowsets list only
 * what it shows -- and two things in a query: the measures dimension defaults to its default measure, and a
 * stored measure it does not show falls off the axes. Everything else stays usable: calculated measures it
 * hides, members of dimensions it hides, its hidden sets and KPIs, and, in formulas, every name of the cube,
 * as Analysis Services answers it.
 */
public interface Perspective {

    /** The name a client queries the perspective by, as if it were a cube. */
    String getName();

    String getCaption();

    String getDescription();

    /** The caption, description or display folder in a language; without a translation the own text. */
    default String getLocalized(OlapElement.LocalizedProperty property, Locale locale) {
        return switch (property) {
        case CAPTION -> getCaption();
        case DESCRIPTION -> getDescription();
        case DISPLAY_FOLDER -> null;
        };
    }

    boolean isVisible();

    /** The cube it shows. */
    Cube getCube();

    /** The measure a query on the perspective defaults to; {@code null} for the cube's. */
    Member getDefaultMeasure();

    /**
     * The default member of a hierarchy within the perspective, as a unique name; empty for the hierarchy's own.
     */
    Optional<String> getDefaultMemberName(Hierarchy hierarchy);

    /** Whether the perspective shows a dimension of its cube; the measures always. */
    boolean shows(Dimension dimension);

    /** Whether the perspective shows a hierarchy of its cube; it masks hierarchies, never single levels. */
    boolean shows(Hierarchy hierarchy);

    /**
     * Whether the perspective shows a member: a stored measure by its measure groups, a calculated member by name, any
     * other member always.
     */
    boolean shows(Member member);

    boolean shows(MeasureGroup group);

    boolean shows(NamedSet set);

    boolean shows(KPI kpi);

    /** Whether the perspective shows the action of this name. */
    boolean showsAction(String actionName);
}
