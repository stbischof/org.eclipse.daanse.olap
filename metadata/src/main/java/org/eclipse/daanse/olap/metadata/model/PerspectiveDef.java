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
package org.eclipse.daanse.olap.metadata.model;

import java.util.List;

/**
 * A perspective: a name under which a client sees part of one cube (Analysis Services' Perspective), a mask over the
 * cube. It belongs to the catalog and names its cube by name, as a role does.
 * <p>
 * Every list shows what it names. Calculated members, named sets, KPIs and actions are shown only where named, as
 * Analysis Services shows them; an empty list of dimensions or measure groups shows all of its kind, which the
 * description keeps for perspectives written by hand.
 *
 * @param name              the name a client queries the perspective by, unique beside the cubes of the catalog
 * @param cube              the name of the cube it shows
 * @param info              caption, description and annotations
 * @param defaultMeasure    the measure a query on it defaults to; {@code null} for the cube's
 * @param dimensions        the dimension usages it shows, each with the hierarchies it shows; empty for all
 * @param measureGroups     the measure groups it shows, each with the measures it shows; empty for all
 * @param calculatedMembers the calculated members it shows, by name; empty for none
 * @param namedSets         the named sets it shows, by name; empty for none
 * @param kpis              the KPIs it shows, by name; empty for none
 * @param actions           the actions it shows, by name; empty for none
 */
public record PerspectiveDef(String name, String cube, ElementInfo info, String defaultMeasure,
        List<PerspectiveDimensionDef> dimensions, List<PerspectiveMeasureGroupDef> measureGroups,
        List<String> calculatedMembers, List<String> namedSets, List<String> kpis, List<String> actions) {

    public PerspectiveDef {
        dimensions = List.copyOf(dimensions);
        measureGroups = List.copyOf(measureGroups);
        calculatedMembers = List.copyOf(calculatedMembers);
        namedSets = List.copyOf(namedSets);
        kpis = List.copyOf(kpis);
        actions = List.copyOf(actions);
    }
}
