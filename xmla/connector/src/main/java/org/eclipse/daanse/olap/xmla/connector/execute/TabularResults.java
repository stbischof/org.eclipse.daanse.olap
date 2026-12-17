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
package org.eclipse.daanse.olap.xmla.connector.execute;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.time.temporal.Temporal;
import java.util.AbstractList;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

import org.eclipse.daanse.olap.api.element.Level;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.result.Cell;
import org.eclipse.daanse.olap.api.result.Property;
import org.eclipse.daanse.olap.api.result.CellSet;
import org.eclipse.daanse.olap.api.result.CellSetAxis;
import org.eclipse.daanse.olap.api.result.Position;
import org.eclipse.daanse.olap.common.StandardProperty;
import org.eclipse.daanse.olap.common.Util;
import org.eclipse.daanse.xmla.model.io.ElementNames;
import org.eclipse.daanse.xmla.model.io.ValueInfo;
import org.eclipse.daanse.xmla.model.xmla.RowsetCell;
import org.eclipse.daanse.xmla.model.xmla.RowsetColumn;
import org.eclipse.daanse.xmla.model.xmla.RowsetResult;
import org.eclipse.daanse.xmla.model.xmla.RowsetRow;
import org.eclipse.daanse.xmla.model.xmla.XmlaFactory;

/**
 * The three sources of a tabular Execute answer, each rendered as the
 * {@code RowsetResult} the codec turns into {@code xmla-rs:root}.
 * <p>
 * Ported from the bridge's {@code XmlaResponseConverter} rowset half and its
 * DMV filter: a DMV query serves the typed rows of the discover implementation
 * with the SELECT's column projection and WHERE applied; a drill-through or SQL
 * statement serves its JDBC result set; a {@code Format=Tabular} MDX answer
 * flattens the cell set — one row per position of the last axis, member
 * property columns per level, one cell column per COLUMNS position.
 */
public final class TabularResults {

    private static final XmlaFactory FACTORY = XmlaFactory.eINSTANCE;

    /** What a cell of a moment in time names as its type; {@code ValueInfo} has no constant for it. */
    private static final String XSD_DATETIME = "xsd:dateTime";

    private TabularResults() {
        // static access only
    }

    // --- DMV: typed rowset EObjects, projected and filtered
    // -----------------------------

    // --- MDX with Format=Tabular: the flattened cell set
    // --------------------------------

    /** A column of the flattened answer; it renders its cells for one row. */
    private abstract static class Column {

        protected final String name;
        protected final String encodedName;

        protected Column(String name) {
            this.name = name;
            this.encodedName = ElementNames.encode(name);
        }

        abstract void render(Cell cell, Member[] members, RowsetRow into);
    }

    /**
     * A column of cells, declared without a type as Analysis Services declares one: each cell names the type of its
     * value, of those ADOMD.NET reads - a whole number {@code xsd:int} ({@code xsd:long} beyond it, {@code xsd:short}
     * a short), a double {@code xsd:double}, a decimal {@code xsd:decimal}; a text names none.
     */
    private static final class CellColumn extends Column {

        CellColumn(String name) {
            super(name);
        }

        @Override
        void render(Cell cell, Member[] members, RowsetRow into) {
            if (cell.isNull()) {
                return;
            }
            Object value = cell.getValue();
            if (value == null) {
                return;
            }
            String dataType = (String) cell.getPropertyValue(StandardProperty.DATATYPE.getName());
            RowsetCell rendered = FACTORY.createRowsetCell();
            rendered.setName(encodedName);
            if (value instanceof String text) {
                rendered.setValue(text);
            } else {
                // a measure of whole numbers has whole cells, whatever type its source sums them in
                Object typed = "Integer".equals(dataType) ? new ValueInfo(dataType, value).value : value;
                String text = typed instanceof BigDecimal decimal ? decimal.toPlainString() : typed.toString();
                if (typed instanceof Double number && number.isInfinite()) {
                    // the same spelling as the dataset: INF and -INF
                    text = number > 0 ? "INF" : "-INF";
                } else if (typed instanceof Double || typed instanceof Float || typed instanceof BigDecimal) {
                    text = ElementNames.normalizeNumericString(text);
                }
                rendered.setValue(text);
                rendered.setXsiType(cellType(typed));
            }
            into.getCells().add(rendered);
        }
    }

    /** The type a cell names of its value, as ADOMD.NET reads it; never {@code xsd:integer}. */
    private static String cellType(Object value) {
        return switch (value) {
        case Short s -> ValueInfo.XSD_SHORT;
        case Byte b -> ValueInfo.XSD_SHORT;
        case Integer i -> ValueInfo.XSD_INTEGER;
        case Long l -> l >= ValueInfo.XSD_INT_MIN_INCLUSIVE && l <= ValueInfo.XSD_INT_MAX_INCLUSIVE
                ? ValueInfo.XSD_INTEGER : ValueInfo.XSD_LONG;
        case BigInteger i -> ValueInfo.XSD_DECIMAL;
        case Double d -> ValueInfo.XSD_DOUBLE;
        case Float f -> ValueInfo.XSD_DOUBLE;
        case BigDecimal d -> ValueInfo.XSD_DECIMAL;
        case Boolean b -> ValueInfo.XSD_BOOLEAN;
        case Date d -> XSD_DATETIME;
        case Temporal t -> XSD_DATETIME;
        default -> ValueInfo.XSD_STRING;
        };
    }

    private static final class MemberColumn extends Column {

        private final Property property;
        private final Level level;
        private final int memberOrdinal;

        MemberColumn(Property property, Level level, int memberOrdinal) {
            super(level.getUniqueName() + "." + Util.quoteMdxIdentifier(property.getName()));
            this.property = property;
            this.level = level;
            this.memberOrdinal = memberOrdinal;
        }

        @Override
        void render(Cell cell, Member[] members, RowsetRow into) {
            Member member = members[memberOrdinal];
            int depth = level.getDepth();
            if (member.getDepth() < depth) {
                // A level below the current member: nothing to write.
                return;
            }
            while (member.getDepth() > depth) {
                member = member.getParentMember();
            }
            Object value = member.getPropertyValue(property.getName());
            if (value == null) {
                return;
            }
            RowsetCell rendered = FACTORY.createRowsetCell();
            rendered.setName(encodedName);
            rendered.setValue(value.toString());
            into.getCells().add(rendered);
        }
    }

    public static RowsetResult fromCellSet(CellSet cellSet, boolean schemaIncluded) {
        List<CellSetAxis> axes = cellSet.getAxes();
        int axisCount = axes.size();
        int[] pos = new int[axisCount];
        List<Integer> posList = new PositionList(pos);

        boolean empty = false;
        int dimensionCount = 0;
        for (int index = axes.size() - 1; index > 0; index--) {
            CellSetAxis axis = axes.get(index);
            if (axis.getPositions().isEmpty()) {
                empty = true;
                continue;
            }
            dimensionCount += axis.getPositions().getFirst().getMembers().size();
        }

        Level[] levels = new Level[dimensionCount];
        List<Column> columns = new ArrayList<>();
        int memberOrdinal = 0;
        if (!empty) {
            for (int index = axes.size() - 1; index > 0; index--) {
                CellSetAxis axis = axes.get(index);
                int rewind = memberOrdinal;
                int positionIndex = 0;
                for (Position position : axis.getPositions()) {
                    memberOrdinal = rewind;
                    for (Member member : position.getMembers()) {
                        if (positionIndex == 0 || member.getLevel().getDepth() > levels[memberOrdinal].getDepth()) {
                            levels[memberOrdinal] = member.getLevel();
                        }
                        memberOrdinal++;
                    }
                    positionIndex++;
                }
                List<Property> dimensionProperties = axis.getAxisMetaData().getProperties();
                if (dimensionProperties.isEmpty()) {
                    dimensionProperties = List.of(Property.StandardMemberProperty.MEMBER_CAPTION);
                }
                for (int j = rewind; j < memberOrdinal; j++) {
                    Level level = levels[j];
                    for (int k = 0; k <= level.getDepth(); k++) {
                        Level upper = level.getHierarchy().getLevels().get(k);
                        // the All level has no column; the All member's row leaves the columns below it out
                        if (upper.isAll()) {
                            continue;
                        }
                        for (Property property : dimensionProperties) {
                            columns.add(new MemberColumn(property, upper, j));
                        }
                    }
                }
            }
        }
        Member[] members = new Member[memberOrdinal + 1];

        if (!axes.isEmpty()) {
            for (Position position : axes.getFirst().getPositions()) {
                StringBuilder name = new StringBuilder();
                for (Member member : position.getMembers()) {
                    if (name.length() > 0) {
                        name.append('.');
                    }
                    name.append(member.getUniqueName());
                }
                columns.add(new CellColumn(name.toString()));
            }
        }

        RowsetResult result = FACTORY.createRowsetResult();
        result.setSchemaIncluded(schemaIncluded);

        if (!empty) {
            if (axisCount == 0) {
                Cell cell = cellSet.getCell(posList);
                if (cell.getValue() != null) {
                    RowsetRow row = FACTORY.createRowsetRow();
                    for (Column column : columns) {
                        column.render(cell, members, row);
                    }
                    result.getRows().add(row);
                }
            } else {
                renderAxis(cellSet, axisCount - 1, 0, columns, members, pos, posList, result);
            }
        }

        for (Column column : columns) {
            RowsetColumn declared = FACTORY.createRowsetColumn();
            declared.setField(column.name);
            declared.setName(column.encodedName);
            // a member property is text; a cell column has no type, each cell names its own
            declared.setXsdType(column instanceof CellColumn ? null : ValueInfo.XSD_STRING);
            result.getColumns().add(declared);
        }
        return result;
    }

    private static void renderAxis(CellSet cellSet, int axis, int memberStart, List<Column> columns, Member[] members,
            int[] pos, List<Integer> posList, RowsetResult result) {
        List<Position> positions = cellSet.getAxes().get(axis).getPositions();
        // the columns axis alone is one row of its cells, none where it is empty (NON EMPTY)
        int length = axis == 0 ? Math.min(1, positions.size()) : positions.size();
        for (int index = 0; index < length; index++) {
            Position position = positions.get(index);
            int ordinal = memberStart;
            List<Member> positionMembers = position.getMembers();
            for (int j = 0; j < positionMembers.size() && ordinal < members.length; j++, ordinal++) {
                members[ordinal] = positionMembers.get(j);
            }
            if (axis >= 2) {
                renderAxis(cellSet, axis - 1, ordinal, columns, members, pos, posList, result);
            } else {
                RowsetRow row = FACTORY.createRowsetRow();
                pos[axis] = index;
                pos[0] = 0;
                for (Column column : columns) {
                    if (column instanceof MemberColumn) {
                        column.render(null, members, row);
                    } else {
                        column.render(cellSet.getCell(posList), null, row);
                        pos[0]++;
                    }
                }
                result.getRows().add(row);
            }
        }
    }

    /** A live view of the coordinate array, as the cell lookup wants it. */
    private static final class PositionList extends AbstractList<Integer> {

        private final int[] values;

        PositionList(int[] values) {
            this.values = values;
        }

        @Override
        public Integer get(int index) {
            return values[index];
        }

        @Override
        public int size() {
            return values.length;
        }
    }
}
