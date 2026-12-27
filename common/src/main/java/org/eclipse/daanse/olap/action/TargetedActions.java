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
import java.util.regex.Pattern;

import org.eclipse.daanse.olap.api.DataType;
import org.eclipse.daanse.olap.api.catalog.CatalogReader;
import org.eclipse.daanse.olap.api.connection.Connection;
import org.eclipse.daanse.olap.api.element.Cube;
import org.eclipse.daanse.olap.api.element.Dimension;
import org.eclipse.daanse.olap.api.element.Hierarchy;
import org.eclipse.daanse.olap.api.element.Level;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.element.OlapElement;
import org.eclipse.daanse.olap.api.element.TargetedAction;
import org.eclipse.daanse.olap.common.Util;

/**
 * Which standard and report actions of a cube a client is offered on a coordinate, and what they say there
 * (MDSCHEMA_ACTIONS). An action is offered where the coordinate is its target -- the cube, a dimension or hierarchy,
 * a level, a named set -- or a member of it, and where its condition holds; its caption (when MDX) and its content
 * are computed in the context of the coordinate's member ({@link ActionEvaluation}), so that
 * {@code [Geo].CurrentMember} is that member -- a member of [Measures] as well.
 * The coordinate is resolved under the connection's role: a member the role hides is offered nothing.
 */
public final class TargetedActions {

    /** MDSCHEMA_ACTIONS ACTION_TYPE of a URL; SSAS reports a report action as one. */
    private static final int URL = 0x01;

    private static final Pattern COMMENTS = Pattern.compile("(?s)/\\*.*?\\*/|(?m)(//|--).*$");

    private TargetedActions() {
    }

    /** What a client names in COORDINATE_TYPE. */
    public enum Coordinate {
        CUBE(1), DIMENSION(2), LEVEL(3), MEMBER(4), SET(5), CELL(6);

        private final int code;

        Coordinate(int code) {
            this.code = code;
        }

        public int code() {
            return code;
        }

        public static Optional<Coordinate> of(int code) {
            for (Coordinate coordinate : values()) {
                if (coordinate.code == code) {
                    return Optional.of(coordinate);
                }
            }
            return Optional.empty();
        }
    }

    /** An action as it is offered on a coordinate: the ACTION_TYPE a client is told, caption and content there. */
    public record Offer(TargetedAction action, int actionType, String caption, String content) {
    }

    /**
     * The cube's actions offered on the coordinate, in the cube's order. Cells are offered drill-through actions only.
     * An action whose condition, caption or content cannot be computed is not offered: one broken action must not take
     * the others down.
     */
    public static List<Offer> offeredOn(Connection connection, Cube cube, Coordinate type, String coordinate) {
        List<TargetedAction> actions = cube.getTargetedActions();
        if (actions.isEmpty() || coordinate == null || type == Coordinate.CELL) {
            return List.of();
        }
        CatalogReader reader = cube.getCatalogReader(connection.getRole());
        OlapElement at = switch (type) {
        case DIMENSION -> reader.lookupCompound(cube, Util.parseIdentifier(coordinate), false, DataType.DIMENSION);
        case LEVEL -> reader.lookupCompound(cube, Util.parseIdentifier(coordinate), false, DataType.LEVEL);
        case MEMBER -> reader.lookupCompound(cube, Util.parseIdentifier(coordinate), false, DataType.MEMBER);
        default -> null;
        };
        if ((type == Coordinate.DIMENSION || type == Coordinate.LEVEL || type == Coordinate.MEMBER) && at == null) {
            return List.of();
        }
        if (type == Coordinate.CUBE && !unquoted(coordinate).equalsIgnoreCase(cube.getName())) {
            return List.of();
        }
        List<Offer> offers = new ArrayList<>();
        for (TargetedAction action : actions) {
            if (targets(action, type, at, coordinate)) {
                offer(connection, cube, action, at instanceof Member member ? member : null).ifPresent(offers::add);
            }
        }
        return offers;
    }

    /** Whether the coordinate is one of the action's targets or a member of one -- any of them, as SSAS AttributeMembers. */
    private static boolean targets(TargetedAction action, Coordinate type, OlapElement at, String coordinate) {
        List<OlapElement> targets = action.targetElements();
        return switch (action.targetType()) {
        case CUBE -> type == Coordinate.CUBE;
        case SET -> type == Coordinate.SET && action.targetSets().stream().anyMatch(unquoted(coordinate)::equalsIgnoreCase);
        case DIMENSION -> type == Coordinate.DIMENSION && at instanceof Dimension && oneOf(at, targets);
        case HIERARCHY -> type == Coordinate.DIMENSION && at instanceof Hierarchy && oneOf(at, targets);
        case LEVEL -> type == Coordinate.LEVEL && at instanceof Level && oneOf(at, targets);
        // a member coordinate that names a level or hierarchy instead is no member, and offered nothing here
        case DIMENSION_MEMBERS -> type == Coordinate.MEMBER && at instanceof Member m && oneOf(m.getDimension(), targets);
        case HIERARCHY_MEMBERS -> type == Coordinate.MEMBER && at instanceof Member m && oneOf(m.getHierarchy(), targets);
        case LEVEL_MEMBERS -> type == Coordinate.MEMBER && at instanceof Member m && oneOf(m.getLevel(), targets);
        };
    }

    /** Compared by unique name: the reader of a role hands out elements of its own. */
    private static boolean oneOf(OlapElement a, List<OlapElement> targets) {
        return a != null && targets.stream().anyMatch(b -> b != null && a.getUniqueName().equals(b.getUniqueName()));
    }

    private static String unquoted(String name) {
        String trimmed = name.trim();
        return trimmed.startsWith("[") && trimmed.endsWith("]") ? trimmed.substring(1, trimmed.length() - 1) : trimmed;
    }

    /** Condition, caption and content computed at the member, or at the cube for any other coordinate. */
    private static Optional<Offer> offer(Connection connection, Cube cube, TargetedAction action, Member member) {
        List<String> formulas = new ArrayList<>();
        Optional<String> condition = action.condition().filter(TargetedActions::hasExpression);
        condition.ifPresent(formulas::add);
        if (action.captionIsMdx()) {
            formulas.add(action.getCaption());
        }
        int contentAt = formulas.size();
        switch (action.content()) {
        case TargetedAction.Content.Expression expression -> formulas.add(expression.mdx());
        case TargetedAction.Content.Report report -> report.parameters().forEach(p -> formulas.add(p.value()));
        }
        Optional<List<Object>> computed = ActionEvaluation.at(connection, cube,
                member == null ? List.of() : List.of(member), formulas);
        if (computed.isEmpty()) {
            return Optional.empty();
        }
        List<Object> values = computed.get();
        if (condition.isPresent() && !ActionEvaluation.holds(values.get(0))) {
            return Optional.empty();
        }
        String caption = action.captionIsMdx() ? ActionEvaluation.text(values.get(condition.isPresent() ? 1 : 0))
                : action.getCaption();
        return Optional.of(switch (action.content()) {
        case TargetedAction.Content.Expression expression ->
            new Offer(action, expression.type().code(), caption, ActionEvaluation.text(values.get(contentAt)));
        case TargetedAction.Content.Report report ->
            new Offer(action, URL, caption, reportUrl(report, values.subList(contentAt, values.size())));
        });
    }

    /**
     * The report's URL as SSAS writes it: server/path, then each parameter and each format parameter as &name=value,
     * the values as computed -- UrlEscapeFragment is the definition's business, not this method's.
     */
    private static String reportUrl(TargetedAction.Content.Report report, List<Object> values) {
        StringBuilder url = new StringBuilder(report.server()).append('/').append(report.path());
        for (int i = 0; i < report.parameters().size(); i++) {
            url.append('&').append(report.parameters().get(i).name()).append('=')
                    .append(ActionEvaluation.text(values.get(i)));
        }
        for (TargetedAction.Parameter format : report.formatParameters()) {
            url.append('&').append(format.name()).append('=').append(format.value());
        }
        return url.toString();
    }

    /**
     * Whether MDX text holds more than comments: a report action whose condition is only a comment is
     * offered. Stripping comments without reading string literals can only leave text behind, never remove a
     * real expression entirely, which is all this needs.
     */
    public static boolean hasExpression(String mdx) {
        return !COMMENTS.matcher(mdx).replaceAll("").isBlank();
    }
}
