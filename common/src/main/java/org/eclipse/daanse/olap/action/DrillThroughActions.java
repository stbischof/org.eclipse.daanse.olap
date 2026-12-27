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
package org.eclipse.daanse.olap.action;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.eclipse.daanse.olap.api.catalog.CatalogReader;
import org.eclipse.daanse.olap.api.connection.Connection;
import org.eclipse.daanse.olap.api.element.Cube;
import org.eclipse.daanse.olap.api.element.DrillThroughAction;
import org.eclipse.daanse.olap.api.element.Measure;
import org.eclipse.daanse.olap.api.element.Member;

/**
 * Which drill-through actions of a cube a cell is offered, and which of them a DRILLTHROUGH without a RETURN
 * clause uses there. Analysis Services offers a drill-through on the cells of one measure group (Target
 * {@code MeasureGroupMeasures("Sales")}), each the default of its group. A cell is offered the actions on its
 * measure's group and those on every cell; the group is the one the measure names, a calculated measure's
 * associated group included.
 */
public final class DrillThroughActions {

    private DrillThroughActions() {
    }

    /** The actions offered on a cell of the measure, in the cube's order; a measure of no group, or none, gets those on every cell. */
    public static List<DrillThroughAction> offeredOn(Cube cube, Member measure) {
        List<DrillThroughAction> actions = cube.getDrillThroughActions();
        if (actions == null) {
            return List.of();
        }
        Optional<String> group = measure instanceof Measure stored ? stored.measureGroup() : Optional.empty();
        return actions.stream().filter(a -> a.measureGroup().isEmpty() || a.measureGroup().equals(group)).toList();
    }

    /** A drill-through as it is offered on a cell: the action, and its caption there. */
    public record Offer(DrillThroughAction action, String caption) {
    }

    /**
     * The actions offered on the cell of these members, in the cube's order: those on the group of the cell's measure
     * and those on every cell ({@link #offeredOn}), where the condition holds. Condition and an MDX caption are
     * computed at the cell, its measure included -- the default measure when the members name none
     * ({@link ActionEvaluation}); an action that cannot be computed there is not offered.
     */
    public static List<Offer> offeredAt(Connection connection, Cube cube, List<Member> cell) {
        Member measure = cell.stream().filter(Member::isMeasure).findFirst()
                .orElseGet(() -> defaultMeasure(connection, cube));
        List<Offer> offers = new ArrayList<>();
        for (DrillThroughAction action : offeredOn(cube, measure)) {
            Optional<String> condition = action.condition().filter(TargetedActions::hasExpression);
            List<String> formulas = new ArrayList<>();
            condition.ifPresent(formulas::add);
            if (action.captionIsMdx()) {
                formulas.add(action.getCaption());
            }
            Optional<List<Object>> values = ActionEvaluation.at(connection, cube, cell, formulas);
            if (values.isEmpty() || condition.isPresent() && !ActionEvaluation.holds(values.get().get(0))) {
                continue;
            }
            offers.add(new Offer(action, action.captionIsMdx()
                    ? ActionEvaluation.text(values.get().get(formulas.size() - 1)) : action.getCaption()));
        }
        return offers;
    }

    private static Member defaultMeasure(Connection connection, Cube cube) {
        CatalogReader reader = cube.getCatalogReader(connection.getRole());
        return cube.getHierarchies().stream().filter(h -> h.getDimension().isMeasures()).findFirst()
                .map(reader::getHierarchyDefaultMember).orElse(null);
    }

    /**
     * The default action on a cell of the measure: the default on its group before the default on every cell, so a
     * group's own columns win over a catalog-wide fallback.
     */
    public static Optional<DrillThroughAction> defaultFor(Cube cube, Member measure) {
        List<DrillThroughAction> offered = offeredOn(cube, measure);
        return offered.stream().filter(a -> a.getIsDefault() && a.measureGroup().isPresent()).findFirst()
                .or(() -> offered.stream().filter(DrillThroughAction::getIsDefault).findFirst());
    }
}
