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

import java.time.format.DateTimeFormatter;
import java.util.*;

import org.eclipse.daanse.olap.api.catalog.CatalogReader;
import org.eclipse.daanse.olap.api.element.Cube;
import org.eclipse.daanse.olap.api.element.Dimension;
import org.eclipse.daanse.olap.api.element.Hierarchy;
import org.eclipse.daanse.olap.api.element.Measure;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.element.PseudoLeafMember;
import org.eclipse.daanse.olap.api.execution.Statement;
import org.eclipse.daanse.olap.api.query.NameSegment;
import org.eclipse.daanse.olap.api.query.component.QueryComponent;
import org.eclipse.daanse.olap.api.result.Cell;
import org.eclipse.daanse.olap.api.result.CellSet;
import org.eclipse.daanse.olap.api.result.CellSetAxis;
import org.eclipse.daanse.olap.api.result.CellSetAxisMetaData;
import org.eclipse.daanse.olap.api.result.Datatype;
import org.eclipse.daanse.olap.api.result.IDaanseOlap4jProperty;
import org.eclipse.daanse.olap.api.result.Position;
import org.eclipse.daanse.olap.api.result.Property;
import org.eclipse.daanse.olap.common.Util;
import org.eclipse.daanse.olap.exceptions.CurrentMemberWithCompoundSlicerException;
import org.eclipse.daanse.olap.fun.MemberCaptions;
import org.eclipse.daanse.olap.xmla.connector.common.CatalogTimestamps;
import org.eclipse.daanse.xmla.api.OptimizeResponse;
import org.eclipse.daanse.xmla.model.io.ElementNames;
import org.eclipse.daanse.xmla.model.io.NormalisedAxes;
import org.eclipse.daanse.xmla.model.io.ValueInfo;
import org.eclipse.daanse.xmla.model.mddataset.Axes;
import org.eclipse.daanse.xmla.model.mddataset.AxesInfo;
import org.eclipse.daanse.xmla.model.mddataset.Axis;
import org.eclipse.daanse.xmla.model.mddataset.AxisInfo;
import org.eclipse.daanse.xmla.model.mddataset.CellData;
import org.eclipse.daanse.xmla.model.mddataset.CellInfo;
import org.eclipse.daanse.xmla.model.mddataset.CellInfoItem;
import org.eclipse.daanse.xmla.model.mddataset.CellProperty;
import org.eclipse.daanse.xmla.model.mddataset.CellType;
import org.eclipse.daanse.xmla.model.mddataset.CellTypeValue;
import org.eclipse.daanse.xmla.model.mddataset.CellTypeValueError;
import org.eclipse.daanse.xmla.model.mddataset.CubeInfo;
import org.eclipse.daanse.xmla.model.mddataset.HierarchyInfo;
import org.eclipse.daanse.xmla.model.mddataset.MdDataset;
import org.eclipse.daanse.xmla.model.mddataset.MdDatasetFactory;
import org.eclipse.daanse.xmla.model.mddataset.MemberType;
import org.eclipse.daanse.xmla.model.mddataset.OlapInfo;
import org.eclipse.daanse.xmla.model.mddataset.OlapInfoCube;
import org.eclipse.daanse.xmla.model.mddataset.SetType;
import org.eclipse.daanse.xmla.model.mddataset.TupleType;
import org.eclipse.daanse.xmla.model.mddataset.TuplesType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * A {@link CellSet} as the model's {@code MdDataset}.
 * <p>
 * Ported from the multidimensional half of the bridge's
 * {@code XmlaResponseConverter}, with the api records replaced by the EObjects
 * the codec writes: same axes, same DISPLAY_INFO arithmetic, same null-cell
 * elision — SSAS omits a null cell unless it is the very first — and the same
 * numeric normalisation of cell values. The slicer axis is written as Analysis
 * Services writes it, see {@link #slicerMembers(CellSet)}.
 */
public final class CellSetToMdDataset {

    private static final Logger LOGGER = LoggerFactory.getLogger(CellSetToMdDataset.class);

    private static final MdDatasetFactory FACTORY = MdDatasetFactory.eINSTANCE;

    /**
     * The one safe way to write a timestamp into this document.
     * <p>
     * Never {@code LocalDateTime.toString()}: it omits the seconds when they are
     * zero, which is not an {@code xsd:dateTime} - the type requires them - and a
     * client refuses the whole answer rather than the offending value. Wrong once a
     * minute and correct the other fifty-nine seconds, which is what makes it hard
     * to see.
     */
    private static final DateTimeFormatter XSD_DATE_TIME = DateTimeFormatter
            .ofPattern("yyyy-MM-dd'T'HH:mm:ss");

    public static final String SLICER_AXIS = "SlicerAxis";
    public static final String CELL_ORDINAL = "CELL_ORDINAL";
    public static final String VALUE = "VALUE";
    public static final String FORMATTED_VALUE = "FORMATTED_VALUE";
    private static final String XSD_UNSIGNED_INT = "xsd:unsignedInt";

    /** The short wire names against the long property names they stand for. */
    private static final Map<String, Property.StandardMemberProperty> LONG_PROPS = new HashMap<>();

    static {
        LONG_PROPS.put("UName", Property.StandardMemberProperty.MEMBER_UNIQUE_NAME);
        LONG_PROPS.put("Caption", Property.StandardMemberProperty.MEMBER_CAPTION);
        LONG_PROPS.put("LName", Property.StandardMemberProperty.LEVEL_UNIQUE_NAME);
        LONG_PROPS.put("LNum", Property.StandardMemberProperty.LEVEL_NUMBER);
        LONG_PROPS.put("DisplayInfo", Property.StandardMemberProperty.DISPLAY_INFO);
    }

    /**
     * One queryable cell property: its name, its wire alias, its xsd type if fixed.
     */
    record WireCellProperty(String name, String alias, String xsdType) {
    }

    private static final Map<String, WireCellProperty> CELL_PROPERTIES = new HashMap<>();

    static {
        CELL_PROPERTIES.put(CELL_ORDINAL, new WireCellProperty(CELL_ORDINAL, "CellOrdinal", XSD_UNSIGNED_INT));
        CELL_PROPERTIES.put(VALUE, new WireCellProperty(VALUE, "Value", null));
        CELL_PROPERTIES.put(FORMATTED_VALUE, new WireCellProperty(FORMATTED_VALUE, "FmtValue", "xsd:string"));
        CELL_PROPERTIES.put("FORMAT_STRING", new WireCellProperty("FORMAT_STRING", "FormatString", "xsd:string"));
        CELL_PROPERTIES.put("LANGUAGE", new WireCellProperty("LANGUAGE", "Language", XSD_UNSIGNED_INT));
        CELL_PROPERTIES.put("BACK_COLOR", new WireCellProperty("BACK_COLOR", "BackColor", XSD_UNSIGNED_INT));
        CELL_PROPERTIES.put("FORE_COLOR", new WireCellProperty("FORE_COLOR", "ForeColor", XSD_UNSIGNED_INT));
        CELL_PROPERTIES.put("FONT_FLAGS", new WireCellProperty("FONT_FLAGS", "FontFlags", "xsd:int"));
        CELL_PROPERTIES.put("UPDATEABLE", new WireCellProperty("UPDATEABLE", "Updateable", XSD_UNSIGNED_INT));
    }

    private static final List<Property> DEFAULT_PROPS = List.of(
            rename(Property.StandardMemberProperty.MEMBER_UNIQUE_NAME, "UName"),
            rename(Property.StandardMemberProperty.MEMBER_CAPTION, "Caption"),
            rename(Property.StandardMemberProperty.LEVEL_UNIQUE_NAME, "LName"),
            rename(Property.StandardMemberProperty.LEVEL_NUMBER, "LNum"),
            rename(Property.StandardMemberProperty.DISPLAY_INFO, "DisplayInfo"));

    private CellSetToMdDataset() {
        // static access only
    }

    /** The whole dataset: OlapInfo, axes with slicer, cells. */
    public static MdDataset toMdDataset(CellSet cellSet) {
        return toMdDataset(cellSet, 0L);
    }

    /**
     * The whole dataset, shaped by the bits of DbpropMsmdOptimizeResponse the client sent.
     *
     * @param optimizeResponse the bits; 0 when the client sent none
     */
    public static MdDataset toMdDataset(CellSet cellSet, long optimizeResponse) {
        List<String> queryCellPropertyNames = queryCellPropertyNames(cellSet);
        Optional<List<Member>> slicer = slicerMembers(cellSet);
        // the slicer holds no information: an AxisInfo without hierarchies and an Axis with an empty set of tuples,
        // as Analysis Services writes it
        if (OptimizeResponse.asks(optimizeResponse, OptimizeResponse.EMPTY_SLICER_AXIS)) {
            slicer = slicer.map(members -> List.of());
        }

        MdDataset dataset = FACTORY.createMdDataset();
        dataset.setOlapInfo(olapInfo(cellSet, queryCellPropertyNames, slicer));
        Axes axes = axes(cellSet, slicer);
        if (OptimizeResponse.asks(optimizeResponse, OptimizeResponse.AXIS_NORMALIZATION)) {
            normalise(axes);
        }
        dataset.setAxes(axes);
        dataset.setCellData(cellData(cellSet, queryCellPropertyNames));
        return dataset;
    }

    // --- OlapInfo ---

    private static OlapInfo olapInfo(CellSet cellSet, List<String> queryCellPropertyNames,
            Optional<List<Member>> slicer) {
        Cube cube = cellSet.getMetaData().getCube();

        OlapInfoCube infoCube = FACTORY.createOlapInfoCube();
        infoCube.setCubeName(cube.getName());
        // The time MDSCHEMA_CUBES reports, so a client sees the same cube timestamps from
        // both. Formatted without a trailing Z or fractional digits, as SSAS writes it.
        String servedSince = XSD_DATE_TIME.format(CatalogTimestamps.of(cube));
        infoCube.setLastDataUpdate(servedSince);
        infoCube.setLastSchemaUpdate(servedSince);
        CubeInfo cubeInfo = FACTORY.createCubeInfo();
        cubeInfo.getCube().add(infoCube);

        OlapInfo olapInfo = FACTORY.createOlapInfo();
        olapInfo.setCubeInfo(cubeInfo);
        olapInfo.setAxesInfo(axesInfo(cellSet, slicer));
        olapInfo.setCellInfo(cellInfo(queryCellPropertyNames));
        return olapInfo;
    }

    private static CellInfo cellInfo(List<String> queryCellPropertyNames) {
        CellInfo cellInfo = FACTORY.createCellInfo();
        for (String propertyName : queryCellPropertyNames) {
            if (propertyName != null) {
                propertyName = propertyName.toUpperCase();
            }
            WireCellProperty property = CELL_PROPERTIES.get(propertyName);
            if (property != null) {
                CellInfoItem item = FACTORY.createCellInfoItem();
                item.setTagName(property.alias());
                item.setName(propertyName);
                if (property.xsdType() != null) {
                    item.setType(property.xsdType());
                }
                cellInfo.getAny().add(item);
            }
        }
        return cellInfo;
    }

    private static AxesInfo axesInfo(CellSet cellSet, Optional<List<Member>> slicer) {
        AxesInfo axesInfo = FACTORY.createAxesInfo();
        final List<CellSetAxis> axes = cellSet.getAxes();
        for (int i = 0; i < axes.size(); i++) {
            axesInfo.getAxisInfo().add(axisInfo(axes.get(i), "Axis" + i));
        }
        slicer.ifPresent(members -> {
            AxisInfo slicerInfo = FACTORY.createAxisInfo();
            slicerInfo.setName(SLICER_AXIS);
            hierarchyInfos(slicerInfo, members.stream().map(Member::getHierarchy).toList(),
                    props(cellSet.getFilterAxis().getAxisMetaData()));
            axesInfo.getAxisInfo().add(slicerInfo);
        });
        return axesInfo;
    }

    private static AxisInfo axisInfo(CellSetAxis axis, String axisName) {
        List<Hierarchy> hierarchies = hierarchiesOf(axis);
        List<Property> props = new ArrayList<>(props(axis.getAxisMetaData()));
        props.removeIf(prop -> !isValidProp(axis.getPositions(), prop));

        AxisInfo axisInfo = FACTORY.createAxisInfo();
        axisInfo.setName(axisName);
        hierarchyInfos(axisInfo, hierarchies, props);
        return axisInfo;
    }

    private static void hierarchyInfos(AxisInfo into, List<Hierarchy> hierarchies, List<Property> props) {
        for (Hierarchy hierarchy : hierarchies) {
            HierarchyInfo info = FACTORY.createHierarchyInfo();
            info.setName(hierarchy.getUniqueName());
            for (Property prop : props) {
                if (prop instanceof IDaanseOlap4jProperty own) {
                    if (hierarchy.getName().equals(own.getLevel().getHierarchy().getName())) {
                        info.getAny().add(cellInfoItem(hierarchy, prop));
                    }
                } else {
                    info.getAny().add(cellInfoItem(hierarchy, prop));
                }
            }
            into.getHierarchyInfo().add(info);
        }
    }

    private static CellInfoItem cellInfoItem(Hierarchy hierarchy, Property prop) {
        Property longProp = LONG_PROPS.getOrDefault(prop.getName(), null);
        if (longProp == null) {
            longProp = prop;
        }
        CellInfoItem item = FACTORY.createCellInfoItem();
        item.setTagName(ElementNames.encode(prop.getName()));
        item.setName(hierarchy.getUniqueName() + "." + Util.quoteMdxIdentifier(longProp.getName()));
        if (!(longProp instanceof IDaanseOlap4jProperty)) {
            String type = xsdType(longProp);
            if (type != null) {
                item.setType(type);
            }
        }
        return item;
    }

    private static List<Hierarchy> hierarchiesOf(CellSetAxis axis) {
        Iterator<Position> it = axis.getPositions().iterator();
        if (it.hasNext()) {
            List<Hierarchy> hierarchies = new ArrayList<>();
            for (Member member : it.next()) {
                hierarchies.add(member.getHierarchy());
            }
            return hierarchies;
        }
        // an empty set has no hierarchy of its own: crossed with another, the axis is typed with that one only
        return axis.getAxisMetaData().getHierarchies().stream().filter(Objects::nonNull).toList();
    }

    // --- axes ---

    private static Axes axes(CellSet cellSet, Optional<List<Member>> slicer) {
        Axes axesResult = FACTORY.createAxes();
        final List<CellSetAxis> axes = cellSet.getAxes();
        for (int i = 0; i < axes.size(); i++) {
            final CellSetAxis axis = axes.get(i);
            axesResult.getAxis().add(axis(cellSet, axis, props(axis.getAxisMetaData()), "Axis" + i));
        }

        slicer.ifPresent(members -> {
            Axis slicerAxis = FACTORY.createAxis();
            slicerAxis.setName(SLICER_AXIS);
            TuplesType tuples = FACTORY.createTuplesType();
            // an empty slicer is an empty set of tuples, not a set of one empty tuple
            if (!members.isEmpty()) {
                TupleType tuple = FACTORY.createTupleType();
                List<Property> props = props(cellSet.getFilterAxis().getAxisMetaData());
                for (Member member : members) {
                    tuple.getMember().add(slicerMember(localeOf(cellSet), member, props));
                }
                tuples.getTuple().add(tuple);
            }
            slicerAxis.getSetType().add(tuples);
            axesResult.getAxis().add(slicerAxis);
        });
        return axesResult;
    }

    /**
     * Every set of tuples of more than one hierarchy as a NormTupleSet, as Analysis Services writes it for bit 0x01:
     * the axes and the slicer alike. A set of one hierarchy and an empty one stay Tuples.
     */
    private static void normalise(Axes axes) {
        for (Axis axis : axes.getAxis()) {
            List<SetType> sets = axis.getSetType();
            for (int index = 0; index < sets.size(); index++) {
                if (sets.get(index) instanceof TuplesType tuples && !tuples.getTuple().isEmpty()
                        && tuples.getTuple().getFirst().getMember().size() > 1) {
                    sets.set(index, NormalisedAxes.normalised(tuples));
                }
            }
        }
    }

    private static Axis axis(CellSet cellSet, CellSetAxis axis, List<Property> props, String name) {
        Axis result = FACTORY.createAxis();
        result.setName(name);

        TuplesType tuples = FACTORY.createTuplesType();
        result.getSetType().add(tuples);

        List<Position> positions = axis.getPositions();
        Iterator<Position> it = positions.iterator();
        Position prevPosition = null;
        Position position = it.hasNext() ? it.next() : null;
        Position nextPosition = it.hasNext() ? it.next() : null;
        while (position != null) {
            TupleType tuple = FACTORY.createTupleType();
            tuples.getTuple().add(tuple);
            int k = 0;
            for (Member member : position.getMembers()) {
                tuple.getMember().add(member(localeOf(cellSet), member, prevPosition, nextPosition, k++, props));
            }
            prevPosition = position;
            position = nextPosition;
            nextPosition = it.hasNext() ? it.next() : null;
        }
        return result;
    }

    /**
     * The language of the session the answer is for: the captions of its members are written in it, as Analysis
     * Services writes them (Montant, Bateau, Tous les Clients).
     */
    private static Locale localeOf(CellSet cellSet) {
        return cellSet.getStatement() == null || cellSet.getStatement().getDaanseConnection() == null ? null
                : cellSet.getStatement().getDaanseConnection().getLocale();
    }

    /** A member's property for an answer: its caption in the language of the session, every other as it is. */
    private static Object propertyValue(Locale locale, Member member, Property property) {
        return property == Property.StandardMemberProperty.MEMBER_CAPTION
                ? MemberCaptions.inLanguage(member, locale)
                : member.getPropertyValue(property.getName());
    }

    private static MemberType member(Locale locale, Member member, Position prevPosition,
            Position nextPosition, int k, List<Property> props) {
        MemberType result = FACTORY.createMemberType();
        result.setHierarchy(member.getHierarchy().getUniqueName());
        for (final Property prop : props) {
            Object value;
            Property longProp = LONG_PROPS.get(prop.getName());
            if (longProp == null) {
                longProp = prop;
            }
            if (longProp == Property.StandardMemberProperty.DISPLAY_INFO) {
                Integer childrenCard = (Integer) member
                        .getPropertyValue(Property.StandardMemberProperty.CHILDREN_CARDINALITY.getName());
                value = displayInfo(prevPosition, nextPosition, member, k, childrenCard);
            } else if (longProp == Property.StandardMemberProperty.DEPTH) {
                value = member.getDepth();
            } else if (longProp instanceof IDaanseOlap4jProperty own) {
                if (!member.getHierarchy().getName().equals(own.getLevel().getHierarchy().getName())) {
                    // The property belongs to another hierarchy.
                    continue;
                }
                value = member.getPropertyValue(own.getName());
            } else {
                value = propertyValue(locale, member, longProp);
            }
            if (longProp != prop && value == null) {
                value = defaultValue(prop);
            }
            if (value != null) {
                CellProperty property = FACTORY.createCellProperty();
                property.setTagName(ElementNames.encode(prop.getName()));
                property.setValue(value.toString());
                if (longProp instanceof IDaanseOlap4jProperty) {
                    String type = xsdType(prop);
                    if (type != null) {
                        property.setType(type);
                    }
                }
                result.getAny().add(property);
            }
        }
        return result;
    }

    private static MemberType slicerMember(Locale locale, Member member, List<Property> props) {
        MemberType result = FACTORY.createMemberType();
        result.setHierarchy(member.getHierarchy().getUniqueName());
        for (Property prop : props) {
            Object value;
            Property longProp = LONG_PROPS.get(prop.getName());
            if (longProp == null) {
                longProp = prop;
            }
            if (longProp == Property.StandardMemberProperty.DISPLAY_INFO) {
                Integer childrenCard = (Integer) member
                        .getPropertyValue(Property.StandardMemberProperty.CHILDREN_CARDINALITY.getName());
                value = childrenCard == null ? null : 0xffff & childrenCard;
            } else if (longProp == Property.StandardMemberProperty.DEPTH) {
                value = member.getDepth();
            } else {
                value = propertyValue(locale, member, longProp);
            }
            if (value == null) {
                value = defaultValue(prop);
            }
            if (value != null) {
                CellProperty property = FACTORY.createCellProperty();
                property.setTagName(ElementNames.encode(prop.getName()));
                property.setValue(value.toString());
                result.getAny().add(property);
            }
        }
        return result;
    }

    // --- cells ---

    private static CellData cellData(CellSet cellSet, List<String> queryCellPropertyNames) {
        CellData cellData = FACTORY.createCellData();
        final int axisCount = cellSet.getAxes().size();
        List<Integer> pos = new ArrayList<>();
        for (int i = 0; i < axisCount; i++) {
            pos.add(-1);
        }
        int[] cellOrdinal = new int[] { 0 };
        recurse(cellSet, pos, axisCount - 1, cellOrdinal, queryCellPropertyNames, cellData.getCell());
        return cellData;
    }

    private static void recurse(CellSet cellSet, List<Integer> pos, int axisOrdinal, int[] cellOrdinal,
            List<String> queryCellPropertyNames, List<CellType> into) {
        if (axisOrdinal < 0) {
            cell(cellSet, pos, cellOrdinal[0]++, queryCellPropertyNames, into);
        } else {
            CellSetAxis axis = cellSet.getAxes().get(axisOrdinal);
            List<Position> positions = axis.getPositions();
            for (int i = 0, n = positions.size(); i < n; i++) {
                pos.set(axisOrdinal, i);
                recurse(cellSet, pos, axisOrdinal - 1, cellOrdinal, queryCellPropertyNames, into);
            }
        }
    }

    private static void cell(CellSet cellSet, List<Integer> pos, int ordinal, List<String> queryCellPropertyNames,
            List<CellType> into) {
        Cell cell = cellSet.getCell(pos);

        boolean allPropertiesEmpty = true;
        for (String propertyName : queryCellPropertyNames) {
            if (cell.getPropertyValue(propertyName) != null) {
                allPropertiesEmpty = false;
                break;
            }
        }
        if (cell.isNull() && allPropertiesEmpty && ordinal != 0) {
            // Ignore null cells like MS AS, except for the 0th ordinal.
            return;
        }

        CellType cellType = FACTORY.createCellType();
        cellType.setCellOrdinal((long) ordinal);
        for (String propertyName : queryCellPropertyNames) {
            if (propertyName != null && propertyName.toUpperCase().equals(CELL_ORDINAL)) {
                continue;
            }
            Object value = cell.getPropertyValue(propertyName);
            if (value == null) {
                continue;
            }
            if (Property.StandardCellProperty.VALUE.getName().equals(propertyName)) {
                if (cell.isNull()) {
                    // Return the cell without a value, as AS2005 does.
                    continue;
                }
                if (cell.isError()) {
                    // A failed cell is not a cell whose value is the text of a failure (spec p. 42): the
                    // value carries an error, so a client can tell one from the other. The engine raises a
                    // reason, not a number: a number is written only where Analysis Services was seen to give
                    // the same failure one.
                    CellTypeValue failed = FACTORY.createCellTypeValue();
                    CellTypeValueError error = FACTORY.createCellTypeValueError();
                    codeOf(value).ifPresent(code -> error.setErrorCode(Long.toString(code)));
                    error.setDescription(reasonOf(value));
                    failed.getError().add(error);
                    cellType.setValue(failed);
                    continue;
                }
                final ValueInfo vi = new ValueInfo(null, value);
                final String valueString;
                if (vi.value instanceof Double doubleValue && doubleValue == Double.POSITIVE_INFINITY) {
                    valueString = "INF";
                } else if (vi.isDecimal) {
                    valueString = ElementNames.normalizeNumericString(vi.value.toString());
                } else {
                    valueString = vi.value.toString();
                }
                CellTypeValue cellValue = FACTORY.createCellTypeValue();
                cellValue.setType(vi.valueType);
                cellValue.setValue(valueString);
                cellType.setValue(cellValue);
            } else {
                WireCellProperty wire = CELL_PROPERTIES.get(propertyName.toUpperCase());
                CellProperty property = FACTORY.createCellProperty();
                property.setTagName(wire == null ? propertyName : wire.alias());
                property.setValue(value.toString());
                cellType.getAny().add(property);
            }
        }
        into.add(cellType);
    }

    /** The reason a cell failed: what the throwable says, or what it is when it says nothing. */
    /** The number Analysis Services gives a CurrentMember asked of a hierarchy the WHERE clause holds a set of. */
    private static final long CURRENT_MEMBER_OF_A_SET = 0xC10A00D3L;

    /** The number of a failed cell, where Analysis Services was seen to give the same failure one. */
    private static Optional<Long> codeOf(Object value) {
        for (Throwable failure = value instanceof Throwable thrown ? thrown : null; failure != null; failure = failure
                .getCause()) {
            if (failure instanceof CurrentMemberWithCompoundSlicerException) {
                return Optional.of(CURRENT_MEMBER_OF_A_SET);
            }
            if (failure.getCause() == failure) {
                break;
            }
        }
        return Optional.empty();
    }

    private static String reasonOf(Object value) {
        if (value instanceof Throwable failure) {
            return failure.getMessage() == null ? failure.toString() : failure.getMessage();
        }
        return String.valueOf(value);
    }

    // --- shared reckonings, unchanged from the bridge ---

    private static int displayInfo(Position prevPosition, Position nextPosition, Member currentMember,
            int memberOrdinal, Integer childrenCount) {
        if (currentMember instanceof PseudoLeafMember) {
            return 0;
        }
        int displayInfo = 0xffff & (childrenCount == null ? 0 : childrenCount);
        if (nextPosition != null) {
            Member nextMember = nextPosition.getMembers().get(memberOrdinal);
            if (currentMember.equals(nextMember.getParentMember())) {
                displayInfo |= 0x10000;
            }
        }
        if (prevPosition != null) {
            String currentParent = parentUniqueName(currentMember);
            Member prevMember = prevPosition.getMembers().get(memberOrdinal);
            if (currentParent != null && currentParent.equals(parentUniqueName(prevMember))) {
                displayInfo |= 0x20000;
            }
        }
        return displayInfo;
    }

    private static String parentUniqueName(Member member) {
        final Member parent = member.getParentMember();
        return parent == null ? null : parent.getUniqueName();
    }

    private static Object defaultValue(Property property) {
        Datatype datatype = property.getDatatype();
        if (datatype == null) {
            return null;
        }
        switch (datatype) {
        case UNSIGNED_INTEGER:
        case INTEGER:
            return 0;
        case DOUBLE:
            return 0d;
        case LARGE_INTEGER:
            return 0L;
        case BOOLEAN:
            return false;
        default:
            return null;
        }
    }

    private static String xsdType(Property property) {
        Datatype datatype = property.getDatatype();
        if (datatype == null) {
            return null;
        }
        switch (datatype) {
        case UNSIGNED_INTEGER:
            return "xsd:unsignedInt";
        case DOUBLE:
            return "xsd:double";
        case LARGE_INTEGER:
            return "xsd:long";
        case INTEGER:
            return "xsd:int";
        case BOOLEAN:
            return "xsd:boolean";
        default:
            return "xsd:string";
        }
    }

    private static boolean isValidProp(List<Position> positions, Property prop) {
        if (!(prop instanceof IDaanseOlap4jProperty own)) {
            return true;
        }
        for (Position pos : positions) {
            for (Member member : pos.getMembers()) {
                if (member.getHierarchy().getName().equals(own.getLevel().getHierarchy().getName())
                        && Objects.nonNull(member.getPropertyValue(own.getName()))) {
                    return true;
                }
            }
        }
        return false;
    }

    private static List<Property> props(CellSetAxisMetaData queryAxis) {
        if (queryAxis == null) {
            return DEFAULT_PROPS;
        }
        List<Property> composite = new ArrayList<>(DEFAULT_PROPS);
        composite.addAll(queryAxis.getProperties());
        return composite;
    }

    /**
     * The members of the slicer axis, as Analysis Services names them: every hierarchy of the cube the caller may see
     * that stands on no axis, with the member the WHERE clause names for it, else with its default member. A hidden
     * hierarchy stands there only when the WHERE clause names it; a subselect sets no member and does not show.
     * Hierarchies are told apart by their unique name, so the two uses of a dimension used twice keep their own
     * members.
     * <p>
     * The members the WHERE clause names come first, in its order; the others follow in the order of the cube.
     * <p>
     * A WHERE clause that is a set of several members or tuples, or an empty set, leaves no slicer at all: there is
     * no one member the cells were read at. Without a WHERE clause the filter axis has one position of no members.
     */
    static Optional<List<Member>> slicerMembers(CellSet cellSet) {
        List<Position> positions = cellSet.getFilterAxis().getPositions();
        if (positions.size() != 1) {
            return Optional.empty();
        }
        Map<String, Member> named = new LinkedHashMap<>();
        for (Member member : positions.getFirst().getMembers()) {
            named.putIfAbsent(member.getHierarchy().getUniqueName(), member);
        }
        Set<String> onAxes = new HashSet<>();
        for (CellSetAxis axis : cellSet.getAxes()) {
            for (Hierarchy hierarchy : hierarchiesOf(axis)) {
                onAxes.add(hierarchy.getUniqueName());
            }
        }
        CatalogReader reader = cellSet.getStatement().getCatalogReader();
        if (whereIsIgnored(cellSet, named.values(), reader)) {
            return Optional.empty();
        }
        List<Member> members = new ArrayList<>(named.values());
        for (Dimension dimension : reader.getCubeDimensions(cellSet.getMetaData().getCube())) {
            for (Hierarchy hierarchy : reader.getDimensionHierarchies(dimension)) {
                if (named.containsKey(hierarchy.getUniqueName()) || onAxes.contains(hierarchy.getUniqueName())
                        || !dimension.isVisible() || !hierarchy.isVisible()) {
                    continue;
                }
                // the member the WHERE members determine, else the default
                Member member = cellSet.slicerMember(hierarchy);
                if (member == null) {
                    LOGGER.warn("no default member for the hierarchy {}; the slicer leaves it out",
                            hierarchy.getUniqueName());
                    continue;
                }
                members.add(member);
            }
        }
        return Optional.of(members);
    }

    /**
     * Whether a measure the answer reads ignores a dimension the WHERE clause names a member of: its group does not
     * relate to it and reads a member of it as the whole of it. Analysis Services then writes no slicer, the cells of
     * that measure not having been read at that member, whatever the other measures do. The All member names
     * nothing to ignore. A calculated measure says nothing either way.
     */
    private static boolean whereIsIgnored(CellSet cellSet, Collection<Member> where, CatalogReader reader) {
        Cube cube = cellSet.getMetaData().getCube();
        List<Measure> measures = measuresRead(cellSet, where, reader);
        if (measures.isEmpty()) {
            return false;
        }
        for (Member member : where) {
            Dimension dimension = member.getHierarchy().getDimension();
            if (dimension.isMeasures() || member.isAll()) {
                continue;
            }
            if (measures.stream()
                    .anyMatch(measure -> !measure.varies(dimension) && cube.unrelatedDimensionsStayFor(measure))) {
                return true;
            }
        }
        return false;
    }

    /** The stored measures the cells are read with: those on the axes, else the WHERE's, else the default. */
    private static List<Measure> measuresRead(CellSet cellSet,
            Collection<Member> where, CatalogReader reader) {
        Set<Member> found = new LinkedHashSet<>();
        for (CellSetAxis axis : cellSet.getAxes()) {
            if (hierarchiesOf(axis).stream().noneMatch(hierarchy -> hierarchy.getDimension().isMeasures())) {
                continue;
            }
            for (Position position : axis.getPositions()) {
                for (Member member : position.getMembers()) {
                    if (member.isMeasure()) {
                        found.add(member);
                    }
                }
            }
        }
        if (found.isEmpty()) {
            where.stream().filter(Member::isMeasure).forEach(found::add);
        }
        if (found.isEmpty()) {
            for (Dimension dimension : reader.getCubeDimensions(cellSet.getMetaData().getCube())) {
                if (dimension.isMeasures()) {
                    for (Hierarchy hierarchy : reader.getDimensionHierarchies(dimension)) {
                        Member member = reader.getHierarchyDefaultMember(hierarchy);
                        if (member != null) {
                            found.add(member);
                        }
                    }
                }
            }
        }
        return found.stream().filter(Measure.class::isInstance)
                .map(Measure.class::cast).toList();
    }

    static List<String> queryCellPropertyNames(CellSet cellSet) {
        List<String> names = new ArrayList<>();
        final Statement statement = cellSet.getStatement();
        for (QueryComponent queryPart : statement.getQuery().getCellProperties()) {
            org.eclipse.daanse.olap.api.query.component.CellProperty cellProperty = (org.eclipse.daanse.olap.api.query.component.CellProperty) queryPart;
            names.add(((NameSegment) Util.parseIdentifier(cellProperty.toString()).get(0)).getName());
        }
        if (names.isEmpty()) {
            names.add(VALUE);
            names.add(FORMATTED_VALUE);
        }
        return names;
    }

    private static Property rename(final Property property, final String name) {
        return new Property() {
            @Override
            public Datatype getDatatype() {
                return property.getDatatype();
            }

            @Override
            public Set<TypeFlag> getType() {
                return property.getType();
            }

            @Override
            public String getCaption() {
                return property.getCaption();
            }

            @Override
            public String getName() {
                return name;
            }
        };
    }
}
