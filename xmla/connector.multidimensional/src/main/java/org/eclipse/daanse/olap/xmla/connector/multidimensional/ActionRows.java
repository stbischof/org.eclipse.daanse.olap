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
 *   SmartCity Jena - initial
 *   Stefan Bischof (bipolis.org) - initial
 */
package org.eclipse.daanse.olap.xmla.connector.multidimensional;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.eclipse.daanse.olap.action.DrillThroughActions;
import org.eclipse.daanse.olap.action.TargetedActions;
import org.eclipse.daanse.olap.api.DataType;
import org.eclipse.daanse.olap.api.access.Role;
import org.eclipse.daanse.olap.api.action.Action;
import org.eclipse.daanse.olap.api.action.ReportAction;
import org.eclipse.daanse.olap.api.action.UrlAction;
import org.eclipse.daanse.olap.api.catalog.CatalogReader;
import org.eclipse.daanse.olap.api.connection.Connection;
import org.eclipse.daanse.olap.api.element.Catalog;
import org.eclipse.daanse.olap.api.element.Cube;
import org.eclipse.daanse.olap.api.element.DrillThroughAction;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.element.OlapElement;
import org.eclipse.daanse.olap.api.element.TargetedAction;
import org.eclipse.daanse.olap.common.Util;
import org.eclipse.daanse.olap.xmla.connector.DrillThroughUtils;
import org.eclipse.daanse.xmla.model.rowset.multidimensional.MdschemaActionsRow;
import org.eclipse.daanse.xmla.model.rowset.multidimensional.RowsetMultidimensionalFactory;
import org.eclipse.daanse.xmla.api.RestrictionValues;
import org.eclipse.emf.ecore.EObject;

/**
 * MDSCHEMA_ACTIONS: what a client may do with a cell.
 * <p>
 * Ported from the bridge's {@code ActionServiceImpl}, which answered from two
 * sources. A cube carries its own drill-through actions, answered when the
 * client asks for the CELL coordinate type and names a coordinate — the content
 * is the DRILLTHROUGH statement built for exactly that coordinate. And any
 * {@code UrlAction}, {@code ReportAction} or {@code DrillThroughAction}
 * registered as an OSGi service is offered against every matching catalog,
 * schema and cube.
 * <p>
 * The [MS-SSAS] constants are written out here because they are the wire:
 * MDACTION_TYPE_URL 0x01, REPORT 0x80, DRILLTHROUGH 0x100;
 * MDACTION_COORDINATE_CELL 6; MDACTION_INVOCATION_NORMAL_OPERATION 1.
 */
public final class ActionRows {

    private static final RowsetMultidimensionalFactory FACTORY = RowsetMultidimensionalFactory.eINSTANCE;

    private static final int TYPE_URL = 0x01;
    private static final int TYPE_REPORT = 0x80;
    private static final int TYPE_DRILLTHROUGH = 0x100;
    private static final int COORDINATE_CELL = 6;
    private static final int INVOCATION_NORMAL = 1;

    private ActionRows() {
        // static access only
    }

    /**
     * A restriction that has to be a number, read as one. A text that is no number is a fault of the
     * request, so the refusal names the restriction rather than the text alone.
     *
     * @param value what the client sent, if anything
     * @param restriction the name the client sent it under
     * @return the number, or nothing when the client sent nothing
     */
    private static Optional<Integer> numberOf(Optional<String> value, String restriction) {
        return value.map(text -> {
            try {
                return Integer.valueOf(text.trim());
            } catch (NumberFormatException noNumber) {
                throw new IllegalArgumentException(
                        "the restriction " + restriction + " takes a number, not " + text, noNumber);
            }
        });
    }

    /**
     * The action rows of a catalog for one caller: {@code cubes} are the cubes the caller's reader shows, so a cube
     * the role hides offers no action, and {@code role} leaves out of a drill-through's RETURN every column it hides.
     * A null role sees every column. The cubes' own standard and report actions are computed on the coordinate
     * over the caller's {@code connection}, under its role, so that a member the role hides is offered nothing.
     */
    public static void collect(Catalog catalog, List<Cube> cubes, Role role,
            List<Action> registered, RestrictionValues restrictions, List<EObject> result,
            Connection connection) {
        Optional<String> schemaName = restrictions.value("SCHEMA_NAME");
        Optional<String> cubeName = restrictions.value("CUBE_NAME");
        Optional<String> actionName = restrictions.value("ACTION_NAME");
        Optional<String> actionType = restrictions.value("ACTION_TYPE");
        Optional<String> coordinate = restrictions.value("COORDINATE");
        Optional<String> coordinateType = restrictions.value("COORDINATE_TYPE");
        // CUBE_SOURCE is a mask, 0x01 the cubes and 0x02 the dimension cubes, by default 1 ([MS-SSAS]); actions belong to
        // cubes, and Daanse has no dimension cubes: a mask without the cube bit is offered nothing
        if ((numberOf(restrictions.value("CUBE_SOURCE"), "CUBE_SOURCE").orElse(1) & 0x01) == 0) {
            return;
        }
        int start = result.size();

        // A drill-through reaches the facts behind a cell, so it is offered on cells only. A URL or report
        // action is offered on whatever coordinate it is asked for: the cell-only return used to come first
        // and hid every registered action on a member, a level or a cube.
        boolean cell = numberOf(coordinateType, "COORDINATE_TYPE").orElse(-1) == COORDINATE_CELL;
        if (cell) {
            for (Cube cube : cubes) {
                if (cubeName.isPresent() && !cubeName.get().equals(cube.getName())) {
                    continue;
                }
                drillThroughRows(catalog.getName(), cube, role, actionName, actionType, coordinate, result, connection);
            }
        }
        if (coordinate.isPresent()) {
            Optional<TargetedActions.Coordinate> type = numberOf(coordinateType,
                    "COORDINATE_TYPE").flatMap(TargetedActions.Coordinate::of);
            for (Cube cube : cubes) {
                if (type.isEmpty() || (cubeName.isPresent() && !cubeName.get().equals(cube.getName()))) {
                    continue;
                }
                targetedRows(catalog.getName(), connection, cube, type.get(), coordinate.get(), actionName, actionType,
                        result);
            }
        }
        registeredRows(catalog, registered, schemaName, cubeName, actionName, actionType, coordinate, result);
        // INVOCATION compares for equality, no mask: SSAS offers an interactive action for 1 and nothing for 3
        Optional<Integer> invocation = numberOf(restrictions.value("INVOCATION"), "INVOCATION");
        if (invocation.isPresent()) {
            result.subList(start, result.size()).removeIf(row -> row instanceof MdschemaActionsRow action
                    && !invocation.get().equals(action.getInvocation()));
        }
    }

    /**
     * The cube's standard and report actions offered on the coordinate, a row each, with caption and content as they
     * are computed there. A report action is a URL to a client: SSAS reports it as ACTION_TYPE 1 and offers none
     * to a client asking for 128.
     */
    private static void targetedRows(String catalogName, Connection connection,
            Cube cube, TargetedActions.Coordinate type, String coordinate,
            Optional<String> actionName, Optional<String> actionType, List<EObject> result) {
        Optional<Integer> askedType = numberOf(actionType, "ACTION_TYPE");
        for (TargetedActions.Offer offer
                : TargetedActions.offeredOn(connection, cube, type, coordinate)) {
            if (actionName.isPresent() && !actionName.get().equals(offer.action().getName())
                    || askedType.isPresent() && askedType.get() != offer.actionType()) {
                continue;
            }
            MdschemaActionsRow row = FACTORY.createMdschemaActionsRow();
            row.setCatalogName(catalogName);
            row.setCubeName(cube.getName());
            row.setActionName(offer.action().getName());
            row.setActionType(offer.actionType());
            row.setCoordinate(coordinate);
            row.setCoordinateType(type.code());
            row.setActionCaption(offer.caption());
            if (offer.action().getDescription() != null) {
                row.setDescription(offer.action().getDescription());
            }
            row.setContent(offer.content());
            if (offer.action().content() instanceof TargetedAction.Content.Expression
                    expression) {
                expression.application().ifPresent(row::setApplication);
            }
            row.setInvocation(offer.action().invocation().code());
            result.add(row);
        }
    }

    /**
     * The cube's own drill-through actions offered on the cell, one row per action, for a named coordinate: those on
     * the measure group of the cell's measure and those on every cell (SSAS MeasureGroupMeasures; a cube
     * with one default per group offers a cell its group's default only). A condition and an MDX caption are computed at the
     * cell, its measure included ({@code DrillThroughActions.offeredAt}); an action whose condition does not hold
     * there, or that cannot be computed, gets no row.
     */
    private static void drillThroughRows(String catalogName, Cube cube, Role role,
            Optional<String> actionName, Optional<String> actionType, Optional<String> coordinate,
            List<EObject> result, Connection connection) {
        if (coordinate.isEmpty()) {
            return;
        }
        List<String> coordinateElements = DrillThroughUtils.getCoordinateElements(coordinate.get());
        // computed at the cell over the caller's connection: the one caller (MdSchemaDiscover.actions) opens one per
        // catalog, so a branch without a connection -- which offered only the actions without condition and MDX
        // caption -- had no way in and is gone
        List<DrillThroughActions.Offer> offers = DrillThroughActions
                .offeredAt(connection, cube, membersAt(cube, role, coordinateElements));
        // A client that asks for one type of action is answered with that type, here as well: these
        // rows are all of the drillthrough kind.
        if (numberOf(actionType, "ACTION_TYPE").filter(asked -> asked != TYPE_DRILLTHROUGH).isPresent()) {
            return;
        }
        for (DrillThroughActions.Offer offer : offers) {
            DrillThroughAction action = offer.action();
            if (actionName.isPresent() && !actionName.get().equals(action.getName())) {
                continue;
            }
            List<OlapElement> columns = action.getOlapElements().stream()
                    .filter(column -> role == null || role.canAccess(column)).toList();
            String query = DrillThroughUtils.getDrillThroughQuery(coordinateElements, columns, cube,
                    action.maximumRows().orElse(DrillThroughUtils.DEFAULT_MAXIMUM_ROWS));
            MdschemaActionsRow row = FACTORY.createMdschemaActionsRow();
            row.setCatalogName(catalogName);
            row.setCubeName(cube.getName());
            row.setActionName(action.getName());
            row.setActionType(TYPE_DRILLTHROUGH);
            row.setCoordinate(coordinate.get());
            row.setCoordinateType(COORDINATE_CELL);
            if (offer.caption() != null) {
                row.setActionCaption(offer.caption());
            }
            if (action.getDescription() != null) {
                row.setDescription(action.getDescription());
            }
            row.setContent(query);
            row.setInvocation(action.invocation().code());
            result.add(row);
        }
    }

    /** The members a cell coordinate names, as the caller's role sees them; a name that is no member is passed over. */
    private static List<Member> membersAt(Cube cube,
            Role role, List<String> coordinateElements) {
        CatalogReader reader = cube.getCatalogReader(role);
        List<Member> members = new ArrayList<>();
        for (String element : coordinateElements) {
            try {
                if (reader.lookupCompound(cube, Util.parseIdentifier(element), false,
                        DataType.MEMBER) instanceof Member
                        member) {
                    members.add(member);
                }
            } catch (RuntimeException notAMember) {
                // a name the cube does not know does not narrow the cell
            }
        }
        return members;
    }

    /**
     * The registered action services, filtered the way the bridge filtered them: an
     * action that does not name a catalog, schema or cube matches every one.
     */
    private static void registeredRows(Catalog catalog, List<Action> registered, Optional<String> schemaName,
            Optional<String> cubeName, Optional<String> actionName, Optional<String> actionType,
            Optional<String> coordinate, List<EObject> result) {
        for (Action action : registered) {
            if (namedAndDiffers(action.catalogName(), Optional.of(catalog.getName()))
                    || namedAndDiffers(action.schemaName(), schemaName)
                    || (cubeName.isPresent() && action.cubeName() != null && !cubeName.get().equals(action.cubeName()))
                    || namedAndDiffers(action.actionName(), actionName)) {
                continue;
            }
            int type = typeOf(action);
            if (numberOf(actionType, "ACTION_TYPE").filter(asked -> asked != type).isPresent()) {
                continue;
            }
            MdschemaActionsRow row = FACTORY.createMdschemaActionsRow();
            action.catalogName().ifPresent(row::setCatalogName);
            action.schemaName().ifPresent(row::setSchemaName);
            if (action.cubeName() != null) {
                row.setCubeName(action.cubeName());
            }
            action.actionName().ifPresent(row::setActionName);
            row.setActionType(type);
            coordinate.ifPresent(row::setCoordinate);
            // The bridge's coordinate-type mapping discarded its own result and always sent
            // nothing; what clients have seen is no COORDINATE_TYPE column, so none is
            // sent.
            action.actionCaption().ifPresent(row::setActionCaption);
            action.description().ifPresent(row::setDescription);
            String content = action.content(coordinate.orElse(null), action.cubeName());
            if (content != null) {
                row.setContent(content);
            }
            row.setInvocation(INVOCATION_NORMAL);
            result.add(row);
        }
    }

    /** An action that names the thing and names it differently is filtered out. */
    private static boolean namedAndDiffers(Optional<String> named, Optional<String> wanted) {
        return named.isPresent() && wanted.isPresent() && !wanted.get().equals(named.get());
    }

    private static int typeOf(Action action) {
        if (action instanceof org.eclipse.daanse.olap.api.action.DrillThroughAction) {
            return TYPE_DRILLTHROUGH;
        }
        if (action instanceof ReportAction) {
            return TYPE_REPORT;
        }
        if (action instanceof UrlAction) {
            return TYPE_URL;
        }
        return 0;
    }
}
