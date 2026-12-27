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

import org.eclipse.daanse.olap.api.aggregator.Aggregator;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;

import org.eclipse.daanse.olap.api.Context;
import org.eclipse.daanse.olap.api.DataType;
import org.eclipse.daanse.olap.api.action.Action;
import org.eclipse.daanse.olap.api.element.LeafWise;
import org.eclipse.daanse.xmla.api.XmlaRequest;
import org.eclipse.daanse.olap.api.catalog.CatalogReader;
import org.eclipse.daanse.olap.api.connection.Connection;
import org.eclipse.daanse.olap.api.element.Catalog;
import org.eclipse.daanse.olap.api.element.Cube;
import org.eclipse.daanse.olap.api.element.Dimension;
import org.eclipse.daanse.olap.api.element.DimensionType;
import org.eclipse.daanse.olap.api.element.Hierarchy;
import org.eclipse.daanse.olap.api.element.KPI;
import org.eclipse.daanse.olap.api.element.Level;
import org.eclipse.daanse.olap.api.element.Measure;
import org.eclipse.daanse.olap.api.element.NamedSet;
import org.eclipse.daanse.olap.common.Util;
import org.eclipse.daanse.olap.function.core.text.FunctionTextServiceImpl;
import org.eclipse.daanse.olap.xmla.connector.ContextListSupplyer;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.element.StoredMeasure;
import org.eclipse.daanse.olap.api.function.FunctionTextService;
import org.eclipse.daanse.olap.api.result.Property;
import org.eclipse.daanse.olap.common.StandardProperty;
import org.eclipse.daanse.xmla.model.rowset.multidimensional.MdschemaCubesRow;
import org.eclipse.daanse.xmla.model.rowset.multidimensional.MdschemaDimensionsRow;
import org.eclipse.daanse.xmla.model.rowset.multidimensional.MdschemaHierarchiesRow;
import org.eclipse.daanse.xmla.model.rowset.multidimensional.MdschemaLevelsRow;
import org.eclipse.daanse.xmla.model.rowset.multidimensional.MdschemaMeasuresRow;
import org.eclipse.daanse.xmla.model.rowset.multidimensional.MdschemaMeasuregroupDimensionsRow;
import org.eclipse.daanse.xmla.model.rowset.multidimensional.MdschemaInputDatasourcesRow;
import org.eclipse.daanse.xmla.model.rowset.multidimensional.MdschemaMeasuregroupsRow;
import org.eclipse.daanse.xmla.model.rowset.multidimensional.MdschemaMembersRow;
import org.eclipse.daanse.xmla.model.rowset.multidimensional.MdschemaPropertiesRow;
import org.eclipse.daanse.xmla.model.rowset.multidimensional.MdschemaKpisRow;
import org.eclipse.daanse.xmla.model.rowset.multidimensional.MdschemaSetsRow;
import org.eclipse.daanse.xmla.model.rowset.multidimensional.RowsetMultidimensionalFactory;
import org.eclipse.daanse.xmla.api.RestrictionValues;
import org.eclipse.emf.ecore.EObject;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.eclipse.daanse.olap.xmla.connector.common.CatalogTimestamps;
import org.eclipse.daanse.olap.xmla.connector.common.DiscoverScope;
import org.eclipse.daanse.olap.xmla.connector.common.OleDbType;
import org.eclipse.daanse.olap.api.relational.RelationalContext;

/**
 * The MDSCHEMA_* rowsets: cubes, dimensions, hierarchies, levels, measures,
 * members and their kin, read from the OLAP metadata.
 * <p>
 * Ported from the bridge's {@code MDSchemaDiscoverService}. The port is in
 * progress; a rowset not yet carried over answers empty, which the transport
 * serves as a rowset with no rows.
 */
public class MdSchemaDiscover {

    private static final Logger LOGGER = LoggerFactory.getLogger(MdSchemaDiscover.class);
    private static final RowsetMultidimensionalFactory FACTORY = RowsetMultidimensionalFactory.eINSTANCE;

    /** MDSCHEMA_CUBES' CUBE_SOURCE mask: 1 = cubes, 2 = dimensions. */
    private static final int CUBE_SOURCE_CUBE = 1;
    private static final int CUBE_SOURCE_DIMENSION = 2;

    private final ContextListSupplyer contexts;
    private final FunctionTextService functionTexts = new FunctionTextServiceImpl();

    /**
     * The action services the connector has been handed; empty when none are
     * registered.
     */
    private final List<Action> actions;

    public MdSchemaDiscover(ContextListSupplyer contexts,
            List<Action> actions) {
        this.actions = actions;
        this.contexts = contexts;
    }

    // --- MDSCHEMA_ACTIONS, ported from the bridge's ActionServiceImpl ---

    public List<EObject> actions(RestrictionValues restrictions, XmlaRequest caller) {
        Optional<String> catalogName = restrictions.value("CATALOG_NAME").or(restrictions::catalogProperty);
        List<EObject> result = new ArrayList<>();
        for (Catalog catalog : DiscoverScope.catalogs(contexts, catalogName, caller)) {
            // the services handed to the context of this catalog, beside any handed to this discovery
            List<Action> offered = new ArrayList<>(actions);
            Connection connection = contexts.getConnection(caller, catalog.getName());
            offered.addAll(connection.getContext().getActions());
            ActionRows.collect(catalog, cubesOf(catalog, caller), connection.getRole(), offered, restrictions, result,
                    connection);
        }
        return result;
    }

    /** The cubes the caller's reader shows: a cube its role hides offers no action. */
    private List<Cube> cubesOf(Catalog catalog, XmlaRequest caller) {
        List<Cube> cubes = contexts.getConnection(caller, catalog.getName()).getCatalogReader().getCubes();
        return cubes == null ? List.of() : cubes;
    }

    // --- MDSCHEMA_CUBES, ported from Utils.getMdSchemaCubesResponseRow ---

    public List<EObject> cubes(RestrictionValues restrictions, XmlaRequest caller) {
        Optional<String> catalogName = restrictions.value("CATALOG_NAME").or(restrictions::catalogProperty);
        Optional<String> cubeName = restrictions.value("CUBE_NAME");
        Optional<String> cubeSource = restrictions.value("CUBE_SOURCE");

        List<EObject> result = new ArrayList<>();
        for (Catalog catalog : DiscoverScope.catalogs(contexts, catalogName, caller)) {
            Connection connection = contexts.getConnection(caller, catalog.getName());
            List<Cube> cubes = connection.getCatalogReader().getCubes();

            LocalDateTime servedSince = CatalogTimestamps.of(contexts, catalog.getName());

            int source = CUBE_SOURCE_CUBE;
            if (cubeSource.isPresent()) {
                source = Integer.parseInt(cubeSource.get());
            }
            if ((source & CUBE_SOURCE_CUBE) != 0) {
                // of all cubes, not of the restricted ones: the base stays the same
                Optional<String> base = DiscoverScope.baseCube(cubes);
                for (Cube cube : filterByName(cubes, cubeName)) {
                    EObject row = cubeRow(catalog.getName(), cube, servedSince, base);
                    if (row != null) {
                        result.add(row);
                    }
                }
            }
            if ((source & CUBE_SOURCE_DIMENSION) != 0) {
                // A dimension row is named $<dimension>, so CUBE_NAME is matched against
                // that name - not against the cube the dimension is found in.
                for (Cube cube : cubes) {
                    for (Dimension dimension : connection.getCatalogReader().getCubeDimensions(cube)) {
                        if (!dimension.isMeasures()
                                && cubeName.map(name -> name.equals("$" + dimension.getName())).orElse(true)) {
                            EObject row = dimensionAsCubeRow(catalog.getName(), dimension, servedSince);
                            if (row != null) {
                                result.add(row);
                            }
                        }
                    }
                }
            }
        }
        return result;
    }

    /**
     * One MDSCHEMA_CUBES row for a real cube, or {@code null} for an invisible one.
     *
     * @param base the cube the others are told to be perspectives of
     */
    private static EObject cubeRow(String catalogName, Cube cube, LocalDateTime servedSince,
            Optional<String> base) {
        if (cube == null || !cube.isVisible()) {
            return null;
        }
        String description = cube.getDescription();
        if (description == null) {
            description = catalogName + " Schema - " + cube.getName() + " Cube";
        }
        MdschemaCubesRow row = FACTORY.createMdschemaCubesRow();
        row.setCatalogName(catalogName);
        row.setCubeName(cube.getName());
        row.setCubeType("CUBE");
        row.setCreatedOn(servedSince);
        row.setLastSchemaUpdate(servedSince);
        row.setLastDataUpdate(servedSince);
        row.setDescription(description);
        row.setIsDrillThroughEnabled(Boolean.TRUE);
        row.setIsLinkable(Boolean.TRUE);
        row.setIsWriteEnabled(cube.isWriteEnabled());
        row.setIsSqlEnabled(Boolean.TRUE);
        row.setCubeCaption(cube.getCaption() == null ? cube.getName() : cube.getCaption());
        base.filter(name -> !name.equals(cube.getName())).ifPresent(row::setBaseCubeName);
        row.setCubeSource(CUBE_SOURCE_CUBE);
        row.setPreferredQueryPatterns(1);
        return row;
    }

    /**
     * One MDSCHEMA_CUBES row for a shared dimension, named {@code $Dimension} — the
     * convention by which dimensions appear as queryable cubes when CUBE_SOURCE
     * asks for them.
     */
    private static EObject dimensionAsCubeRow(String catalogName, Dimension dimension, LocalDateTime servedSince) {
        if (dimension == null || !dimension.isVisible()) {
            return null;
        }
        String description = dimension.getDescription();
        if (description == null) {
            description = catalogName + " Schema - " + dimension.getName() + " Dimension";
        }
        MdschemaCubesRow row = FACTORY.createMdschemaCubesRow();
        row.setCatalogName(catalogName);
        row.setCubeName("$" + dimension.getName());
        row.setCubeType("CUBE");
        row.setCreatedOn(servedSince);
        row.setLastDataUpdate(servedSince);
        row.setDescription(description);
        row.setIsDrillThroughEnabled(Boolean.TRUE);
        row.setIsLinkable(Boolean.TRUE);
        row.setIsWriteEnabled(Boolean.FALSE);
        row.setIsSqlEnabled(Boolean.TRUE);
        row.setCubeCaption(dimension.getCaption() == null ? "$" + dimension.getName() : dimension.getCaption());
        row.setCubeSource(CUBE_SOURCE_DIMENSION);
        row.setPreferredQueryPatterns(1);
        return row;
    }

    /**
     * Whether a {@code *_VISIBILITY} restriction lets an object through. [MS-SSAS]
     * gives the six rowsets that have one the same bitmask: 1 the visible objects,
     * 2 the hidden ones, 1 when the restriction is absent.
     */
    private static boolean shown(RestrictionValues restrictions, String restriction, boolean visible) {
        int mask = restrictions.value(restriction).map(String::trim).map(Integer::parseInt).orElse(1);
        return (mask & (visible ? 1 : 2)) != 0;
    }

    // --- MDSCHEMA_DIMENSIONS, ported from Utils.getMdSchemaDimensionsResponseRow
    // ---

    public List<EObject> dimensions(RestrictionValues restrictions, XmlaRequest caller) {
        Optional<String> catalogName = restrictions.value("CATALOG_NAME").or(restrictions::catalogProperty);
        Optional<String> cubeName = restrictions.value("CUBE_NAME");
        Optional<String> dimensionName = restrictions.value("DIMENSION_NAME");
        Optional<String> dimensionUniqueName = restrictions.value("DIMENSION_UNIQUE_NAME");

        List<EObject> result = new ArrayList<>();
        for (Catalog catalog : DiscoverScope.catalogs(contexts, catalogName, caller)) {
            Connection connection = contexts.getConnection(caller, catalog.getName());
            CatalogReader reader = connection.getCatalogReader();
            for (Cube cube : filterByName(reader.getCubes(), cubeName)) {
                List<? extends Dimension> dimensions = reader.getCubeDimensions(cube);
                for (int index = 0; index < dimensions.size(); index++) {
                    Dimension dimension = dimensions.get(index);
                    if (dimensionUniqueName.isPresent()
                            && !dimensionUniqueName.get().equals(dimension.getUniqueName())) {
                        continue;
                    }
                    if (dimensionName.isPresent() && !dimensionName.get().equals(dimension.getName())) {
                        continue;
                    }
                    if (!shown(restrictions, "DIMENSION_VISIBILITY", dimension.isVisible())) {
                        continue;
                    }
                    result.add(dimensionRow(reader, catalog.getName(), cube, dimension, index));
                }
            }
        }
        // Sorted by unique name, as the bridge sorted and the recorded servers answer.
        result.sort((left, right) -> {
            String a = ((MdschemaDimensionsRow) left).getDimensionUniqueName();
            String b = ((MdschemaDimensionsRow) right).getDimensionUniqueName();
            return (a == null ? "" : a).compareTo(b == null ? "" : b);
        });
        return result;
    }

    private static EObject dimensionRow(CatalogReader reader, String catalogName, Cube cube, Dimension dimension,
            int index) {
        String description = dimension.getDescription();
        if (description == null) {
            description = cube.getName() + " Cube - " + dimension.getName() + " Dimension";
        }

        // The first hierarchy is the default one, and the key attribute's cardinality
        // is the
        // last level of that hierarchy plus the all member - the same reckoning the
        // bridge
        // inherited from the SQL Server comparison runs.
        String firstHierarchyUniqueName = null;
        Level lastLevel = null;
        List<Hierarchy> hierarchies = reader.getDimensionHierarchies(dimension);
        if (hierarchies != null && !hierarchies.isEmpty()) {
            Hierarchy first = hierarchies.getFirst();
            firstHierarchyUniqueName = first.getUniqueName();
            if (first.getLevels() != null && !first.getLevels().isEmpty()) {
                lastLevel = first.getLevels().getLast();
            }
        }
        int cardinality = 1 + (lastLevel == null ? 0 : cube.getLevelCardinality(lastLevel, true, true));

        MdschemaDimensionsRow row = FACTORY.createMdschemaDimensionsRow();
        row.setCatalogName(catalogName);
        row.setSchemaName(catalogName);
        row.setCubeName(cube.getName());
        row.setDimensionName(dimension.getName());
        row.setDimensionUniqueName(dimension.getUniqueName());
        if (dimension.getCaption() != null) {
            row.setDimensionCaption(dimension.getCaption());
        }
        row.setDimensionOrdinal((long) index);
        Short type = dimensionType(dimension.getDimensionType());
        if (type != null) {
            row.setDimensionType(type);
        }
        row.setDimensionCardinality((long) cardinality);
        if (firstHierarchyUniqueName != null) {
            row.setDefaultHierarchy(firstHierarchyUniqueName);
        }
        row.setDescription(description);
        row.setIsVirtual(Boolean.FALSE);
        // SQL Server always returns false.
        row.setIsReadWrite(Boolean.FALSE);
        row.setDimensionUniqueSettings(0);
        row.setDimensionIsVisible(dimension.isVisible());
        return row;
    }

    /** MD_DIMTYPE ([MS-SSAS] MDSCHEMA_DIMENSIONS.DIMENSION_TYPE). */
    private static Short dimensionType(DimensionType dimensionType) {
        if (dimensionType == null) {
            return null;
        }
        return switch (dimensionType) {
        case TIME_DIMENSION -> (short) 1;
        case MEASURES_DIMENSION -> (short) 2;
        case STANDARD_DIMENSION -> (short) 3;
        case QUANTITATIVE_DIMENSION -> (short) 5;
        case ACCOUNTS_DIMENSION -> (short) 6;
        case CUSTOMERS_DIMENSION -> (short) 7;
        case PRODUCTS_DIMENSION -> (short) 8;
        case SCENARIO_DIMENSION -> (short) 9;
        case UTILITY_DIMENSION -> (short) 10;
        case CURRENCY_DIMENSION -> (short) 11;
        case RATES_DIMENSION -> (short) 12;
        case CHANNEL_DIMENSION -> (short) 13;
        case PROMOTION_DIMENSION -> (short) 14;
        case ORGANIZATION_DIMENSION -> (short) 15;
        case BILL_OF_MATERIALS_DIMENSION -> (short) 16;
        case GEOGRAPHY_DIMENSION -> (short) 17;
        };
    }

    // --- MDSCHEMA_HIERARCHIES, ported from Utils.getMdSchemaHierarchiesResponseRow
    // ---

    public List<EObject> hierarchies(RestrictionValues restrictions, XmlaRequest caller) {
        Optional<String> catalogName = restrictions.value("CATALOG_NAME").or(restrictions::catalogProperty);
        Optional<String> cubeName = restrictions.value("CUBE_NAME");
        Optional<String> dimensionUniqueName = restrictions.value("DIMENSION_UNIQUE_NAME");
        Optional<String> hierarchyName = restrictions.value("HIERARCHY_NAME");
        Optional<String> hierarchyUniqueName = restrictions.value("HIERARCHY_UNIQUE_NAME");

        List<EObject> result = new ArrayList<>();
        for (Catalog catalog : DiscoverScope.catalogs(contexts, catalogName, caller)) {
            Connection connection = contexts.getConnection(caller, catalog.getName());
            CatalogReader reader = connection.getCatalogReader();
            for (Cube cube : filterByName(reader.getCubes(), cubeName)) {
                // The ordinal numbers hierarchies across the whole cube, dimension by
                // dimension, and keeps counting past filtered-out dimensions - the position is
                // a property of the cube, not of the answer.
                int ordinal = 0;
                for (Dimension dimension : reader.getCubeDimensions(cube)) {
                    if (dimensionUniqueName.isEmpty() || dimensionUniqueName.get().equals(dimension.getUniqueName())) {
                        int inDimension = 0;
                        for (Hierarchy hierarchy : reader.getDimensionHierarchies(dimension)) {
                            if (hierarchyName.isPresent() && !hierarchyName.get().equals(hierarchy.getName())) {
                                inDimension++;
                                continue;
                            }
                            if (hierarchyUniqueName.isPresent()
                                    && !hierarchyUniqueName.get().equals(hierarchy.getUniqueName())) {
                                inDimension++;
                                continue;
                            }
                            if (!shown(restrictions, "HIERARCHY_VISIBILITY", hierarchy.isVisible())) {
                                inDimension++;
                                continue;
                            }
                            result.add(hierarchyRow(reader, cube, catalog.getName(), dimension, hierarchy,
                                    ordinal + inDimension));
                            inDimension++;
                        }
                    }
                    ordinal += dimension.getHierarchies().size();
                }
            }
        }
        result.sort((left, right) -> {
            String a = ((MdschemaHierarchiesRow) left).getHierarchyUniqueName();
            String b = ((MdschemaHierarchiesRow) right).getHierarchyUniqueName();
            return (a == null ? "" : a).compareTo(b == null ? "" : b);
        });
        return result;
    }

    private static EObject hierarchyRow(CatalogReader reader, Cube cube, String catalogName, Dimension dimension,
            Hierarchy hierarchy, int ordinal) {
        String description = hierarchy.getDescription();
        if (description == null) {
            description = cube.getName() + " Cube - " + DiscoverScope.hierarchyName(hierarchy.getName(), dimension.getName())
                    + " Hierarchy";
        }

        // HIERARCHY_ORIGIN bitmask: 1 user defined, 2 attribute, 4 key attribute, 8
        // internal.
        int origin;
        if (Dimension.MEASURES_UNIQUE_NAME.equals(dimension.getUniqueName())) {
            origin = 6;
        } else {
            // a declared number, else 1 (user defined); a text that is no number is no reason to fail the rowset
            origin = originBitmask(hierarchy.origin());
        }

        List<Member> firstLevelMembers = reader.getLevelMembers(hierarchy.getLevels().getFirst(), true);

        MdschemaHierarchiesRow row = FACTORY.createMdschemaHierarchiesRow();
        row.setCatalogName(catalogName);
        row.setSchemaName(catalogName);
        row.setCubeName(cube.getName());
        row.setDimensionUniqueName(dimension.getUniqueName());
        row.setHierarchyName(hierarchy.getName());
        row.setHierarchyUniqueName(hierarchy.getUniqueName());
        if (hierarchy.getCaption() != null) {
            row.setHierarchyCaption(hierarchy.getCaption());
        }
        Short type = dimensionType(dimension.getDimensionType());
        if (type != null) {
            row.setDimensionType(type);
        }
        row.setHierarchyCardinality((long) hierarchyCardinality(cube, hierarchy));
        if (hierarchy.getDefaultMember() != null) {
            row.setDefaultMember(hierarchy.getDefaultMember().getUniqueName());
        }
        if (hierarchy.hasAll() && firstLevelMembers != null && !firstLevelMembers.isEmpty()) {
            row.setAllMember(firstLevelMembers.get(0).getUniqueName());
        }
        row.setDescription(description);
        row.setStructure((short) 0); // MD_STRUCTURE_FULLYBALANCED
        row.setIsVirtual(Boolean.FALSE);
        row.setIsReadWrite(Boolean.FALSE);
        // NOTE that SQL Server returns 0, not 1.
        row.setDimensionUniqueSettings(0);
        row.setDimensionIsVisible(dimension.isVisible());
        row.setHierarchyOrdinal((long) ordinal);
        row.setDimensionIsShared(Boolean.TRUE);
        row.setHierarchyIsVisible(hierarchy.isVisible());
        row.setHierarchyOrigin(origin);
        row.setHierarchyDisplayFolder(hierarchy.getDisplayFolder() == null ? "" : hierarchy.getDisplayFolder());
        return row;
    }

    private static int hierarchyCardinality(Cube cube, Hierarchy hierarchy) {
        int cardinality = 0;
        if (hierarchy.getLevels() != null) {
            for (Level level : hierarchy.getLevels()) {
                cardinality += cube.getLevelCardinality(level, true, true);
            }
        }
        return cardinality;
    }

    // --- MDSCHEMA_LEVELS, ported from Utils.getMdSchemaLevelsResponseRow ---

    public List<EObject> levels(RestrictionValues restrictions, XmlaRequest caller) {
        Optional<String> catalogName = restrictions.value("CATALOG_NAME").or(restrictions::catalogProperty);
        Optional<String> cubeName = restrictions.value("CUBE_NAME");
        Optional<String> dimensionUniqueName = restrictions.value("DIMENSION_UNIQUE_NAME");
        Optional<String> hierarchyUniqueName = restrictions.value("HIERARCHY_UNIQUE_NAME");
        Optional<String> levelName = restrictions.value("LEVEL_NAME");
        Optional<String> levelUniqueName = restrictions.value("LEVEL_UNIQUE_NAME");

        List<EObject> result = new ArrayList<>();
        for (Catalog catalog : DiscoverScope.catalogs(contexts, catalogName, caller)) {
            Connection connection = contexts.getConnection(caller, catalog.getName());
            CatalogReader reader = connection.getCatalogReader();
            List<Cube> cubes = new ArrayList<>(filterByName(reader.getCubes(), cubeName));
            cubes.sort((a, b) -> a.getName().compareTo(b.getName()));
            for (Cube cube : cubes) {
                for (Dimension dimension : reader.getCubeDimensions(cube)) {
                    if (dimensionUniqueName.isPresent()
                            && !dimensionUniqueName.get().equals(dimension.getUniqueName())) {
                        continue;
                    }
                    for (Hierarchy hierarchy : reader.getDimensionHierarchies(dimension)) {
                        if (hierarchyUniqueName.isPresent()
                                && !hierarchyUniqueName.get().equals(hierarchy.getUniqueName())) {
                            continue;
                        }
                        for (Level level : reader.getHierarchyLevels(hierarchy)) {
                            if (levelName.isPresent() && !levelName.get().equals(level.getName())) {
                                continue;
                            }
                            if (levelUniqueName.isPresent() && !levelUniqueName.get().equals(level.getUniqueName())) {
                                continue;
                            }
                            if (!shown(restrictions, "LEVEL_VISIBILITY", level.isVisible())) {
                                continue;
                            }
                            result.add(levelRow(cube, catalog.getName(), dimension.getUniqueName(), hierarchy, level));
                        }
                    }
                }
            }
        }
        return result;
    }

    /**
     * CUSTOM_ROLLUP_SETTINGS of a level ([MS-SSAS] MDSCHEMA_LEVELS): 0x04 where a level may be skipped above its
     * members, in a ragged hierarchy below its first level; 0 otherwise.
     */
    public static int customRollups(Hierarchy hierarchy, Level level) {
        return !level.isAll() && hierarchy.isRagged() && level.getDepth() > (hierarchy.hasAll() ? 1 : 0) ? 0x04 : 0;
    }

    private static EObject levelRow(Cube cube, String catalogName, String dimensionUniqueName, Hierarchy hierarchy,
            Level level) {
        String description = level.getDescription();
        if (description == null) {
            description = cube.getName() + " Cube - " + DiscoverScope.hierarchyName(hierarchy.getName(), dimensionUniqueName)
                    + " Hierarchy - " + level.getName() + " Level";
        }

        // LEVEL_UNIQUE_SETTINGS bitmask: 1 key uniqueness, 2 name uniqueness.
        int uniqueSettings = 0;
        if (level.isAll()) {
            uniqueSettings |= 2;
        }
        if (level.isUnique()) {
            uniqueSettings |= 1;
        }

        MdschemaLevelsRow row = FACTORY.createMdschemaLevelsRow();
        row.setCatalogName(catalogName);
        row.setSchemaName(catalogName);
        row.setCubeName(cube.getName());
        row.setDimensionUniqueName(dimensionUniqueName);
        row.setHierarchyUniqueName(hierarchy.getUniqueName());
        row.setLevelName(level.getName());
        row.setLevelUniqueName(level.getUniqueName());
        if (level.getCaption() != null) {
            row.setLevelCaption(level.getCaption());
        }
        row.setLevelNumber((long) level.getDepth());
        row.setLevelCardinality((long) cube.getLevelCardinality(level, true, true));
        row.setLevelType(levelType(level));
        row.setDescription(description);
        row.setCustomRollupSettings(customRollups(hierarchy, level));
        row.setLevelUniqueSettings(uniqueSettings);
        row.setLevelIsVisible(level.isVisible());
        row.setLevelOrigin(0);
        return row;
    }

    /** The LEVEL_TYPE constants, as the api's LevelTypeEnum numbered them. */
    private static int levelType(Level level) {
        if (level.isAll()) {
            return 0x0001;
        }
        switch (level.getLevelType()) {
        case REGULAR:
            return 0x0000;
        case TIME_YEARS:
            return 0x0014;
        case TIME_HALF_YEARS:
            return 0x0024;
        case TIME_QUARTERS:
            return 0x0044;
        case TIME_MONTHS:
            return 0x0004; // the api mapped months to plain TIME
        case TIME_WEEKS:
            return 0x0104;
        case TIME_DAYS:
            return 0x0204;
        case TIME_HOURS:
            return 0x0004;
        case TIME_MINUTES:
            return 0x0004;
        case TIME_SECONDS:
            return 0x0804;
        case TIME_UNDEFINED:
            return 0x1004;
        case GEO_CONTINENT:
            return 0x2001;
        case GEO_REGION:
            return 0x2002;
        case GEO_COUNTRY:
            return 0x2003;
        case GEO_STATE_OR_PROVINCE:
            return 0x2004;
        case GEO_COUNTY:
            return 0x2005;
        case GEO_CITY:
            return 0x2006;
        case GEO_POSTALCODE:
            return 0x2007;
        case GEO_POINT:
            return 0x2008;
        case ORG_UNIT:
            return 0x1011;
        case BOM_RESOURCE:
            return 0x1012;
        case QUANTITATIVE:
            return 0x1013;
        case ACCOUNT:
            return 0x1014;
        case CUSTOMER:
            return 0x1021;
        case CUSTOMER_GROUP:
            return 0x1022;
        case CUSTOMER_HOUSEHOLD:
            return 0x1023;
        case PRODUCT:
            return 0x1031;
        case PRODUCT_GROUP:
            return 0x1032;
        case SCENARIO:
            return 0x1015;
        default:
            return 0x0000;
        }
    }

    // --- MDSCHEMA_MEASURES, ported from Utils.getMdSchemaMeasuresResponseRow ---

    public List<EObject> measures(RestrictionValues restrictions, XmlaRequest caller) {
        Optional<String> catalogName = restrictions.value("CATALOG_NAME").or(restrictions::catalogProperty);
        Optional<String> cubeName = restrictions.value("CUBE_NAME");
        Optional<String> measureName = restrictions.value("MEASURE_NAME");
        Optional<String> measureUniqueName = restrictions.value("MEASURE_UNIQUE_NAME");

        List<EObject> result = new ArrayList<>();
        for (Catalog catalog : DiscoverScope.catalogs(contexts, catalogName, caller)) {
            Connection connection = contexts.getConnection(caller, catalog.getName());
            CatalogReader reader = connection.getCatalogReader();
            // the cubes the caller's role may see: a role without access to a cube is told nothing about it
            for (Cube cube : filterByName(reader.getCubes(), cubeName)) {
                measuresOfCube(reader, catalog.getName(), cube, measureName, measureUniqueName,
                        visible -> shown(restrictions, "MEASURE_VISIBILITY", visible), result);
            }
        }
        return result;
    }

    private static void measuresOfCube(CatalogReader reader, String catalogName, Cube cube,
            Optional<String> measureName, Optional<String> measureUniqueName, Predicate<Boolean> shown,
            List<EObject> result) {
        // A role may see the cube and not its measures; the engine refuses to list them.
        Hierarchy measuresHierarchy = cube.getDimensions().getFirst().getHierarchies().getFirst();
        if (!reader.getRole().canAccess(measuresHierarchy)) {
            return;
        }
        // LEVELS_LIST names the deepest level of every non-measures hierarchy - the
        // grain a
        // stored measure aggregates over. A calculated member has no grain and gets
        // none.
        StringBuilder levelList = new StringBuilder();
        for (Dimension dimension : cube.getDimensions()) {
            if (DimensionType.MEASURES_DIMENSION.equals(dimension.getDimensionType())) {
                continue;
            }
            for (Hierarchy hierarchy : dimension.getHierarchies()) {
                List<? extends Level> levels = hierarchy.getLevels();
                if (levels != null && !levels.isEmpty()) {
                    if (levelList.length() > 0) {
                        levelList.append(',');
                    }
                    levelList.append(levels.getLast().getUniqueName());
                }
            }
        }

        List<String> groups = measureGroupsOf(cube);
        Level measuresLevel = measuresHierarchy.getLevels().getFirst();
        List<Member> members = reader.getLevelMembers(measuresLevel, true);
        for (Member member : members) {
            if (measureName.isPresent() && !measureName.get().equals(member.getName())) {
                continue;
            }
            if (measureUniqueName.isPresent() && !measureUniqueName.get().equals(member.getUniqueName())) {
                continue;
            }
            if (!shown.test(isVisible(member))) {
                continue;
            }
            EObject row = measureRow(catalogName, cube.getName(), member.isCalculated() ? null : levelList.toString(),
                    member, shownGroupOf(member, cube, groups));
            if (row != null) {
                result.add(row);
            }
        }
    }

    /**
     * The group a client is shown a measure with. A stored measure is read with its group. A calculated measure
     * belongs to the group it names as ASSOCIATED_MEASURE_GROUP; one that names none belongs to the one group of a
     * cube that has one, and to none where there are several.
     */
    private static Optional<String> shownGroupOf(Member measure, Cube cube, List<String> groups) {
        if (!measure.isCalculated()) {
            return Optional.of(groupOf(measure, cube));
        }
        Object said = measure.getPropertyValue(ASSOCIATED_MEASURE_GROUP);
        if (said != null && groups.contains(said.toString())) {
            return Optional.of(said.toString());
        }
        return groups.size() == 1 ? Optional.of(groups.getFirst()) : Optional.empty();
    }

    /** The member property by which a calculated measure names its group, as in Analysis Services. */
    private static final String ASSOCIATED_MEASURE_GROUP = "ASSOCIATED_MEASURE_GROUP";

    /** A measure is shown unless its {@code $visible} property says otherwise. */
    private static boolean isVisible(Member member) {
        return !Boolean.FALSE.equals(member.getPropertyValue(Property.StandardMemberProperty.$visible.getName()));
    }

    private static EObject measureRow(String catalogName, String cubeName, String levelList, Member member,
            Optional<String> group) {
        boolean visible = isVisible(member);
        String description = member.getDescription();
        if (description == null) {
            description = cubeName + " Cube - " + member.getName() + " Member";
        }
        String formatString = (String) member.getPropertyValue(Property.StandardCellProperty.FORMAT_STRING.getName());

        // DATA_TYPE: a DBType guess from the member's declared datatype, string
        // otherwise.
        OleDbType dbType = OleDbType.WSTR;
        String datatype = (String) member.getPropertyValue(Property.StandardCellProperty.DATATYPE.getName());
        if ("Integer".equals(datatype)) {
            dbType = OleDbType.I4;
        } else if ("Numeric".equals(datatype)) {
            dbType = OleDbType.R8;
        }
        String displayFolder = "";
        if (member.getPropertyValue(StandardProperty.DISPLAY_FOLDER.getName()) != null) {
            displayFolder = (String) member.getPropertyValue(StandardProperty.DISPLAY_FOLDER.getName());
        }

        MdschemaMeasuresRow row = FACTORY.createMdschemaMeasuresRow();
        row.setCatalogName(catalogName);
        row.setSchemaName(catalogName);
        row.setCubeName(cubeName);
        row.setMeasureName(member.getName());
        row.setMeasureUniqueName(member.getUniqueName());
        if (member.getCaption() != null) {
            row.setMeasureCaption(member.getCaption());
        }
        row.setMeasureAggregator(aggregator(member));
        row.setDataType(dbType.dbTypeOrdinal());
        row.setDescription(description);
        row.setMeasureIsVisible(visible);
        if (levelList != null) {
            row.setLevelsList(levelList);
        }
        // a calculated measure shows its formula, as the engine read it
        if (member.isCalculated() && member.getExpression() != null) {
            row.setExpression(Util.unparse(member.getExpression()));
        }
        group.ifPresent(row::setMeasureGroupName);
        row.setMeasureDisplayFolder(displayFolder);
        if (formatString != null) {
            row.setDefaultFormatString(formatString);
        }
        return row;
    }

    /**
     * How the measure rolls up, by the name the model gives it. A measure that carries its own
     * aggregator says so; otherwise the property every measure answers does, whoever built the
     * catalog. Asked rather than tested for a type, so a client reads the same answer either way.
     */
    private static String aggregateFunctionOf(Member member) {
        if (member instanceof StoredMeasure stored && stored.getAggregateFunction() != null) {
            return stored.getAggregateFunction();
        }
        Object value = member.getPropertyValue(StandardProperty.AGGREGATION_TYPE.getName());
        return value instanceof Aggregator found ? found.getName() : null;
    }

    /**
     * MDMEASURE_AGGR_*: 1 sum, 2 count, 3 min, 4 max, 5 avg, 8 distinct count, 9 none, 10 average of children, 11 first
     * child, 12 last child, 13 first non-empty, 14 last non-empty, 15 by account, 127 calculated, 0 unknown ([MS-SSAS]
     * MDSCHEMA_MEASURES).
     */
    private static int aggregator(Member member) {
        // MDMEASURE_AGGR_CALCULATED: a measure a formula works out rolls up however the formula does, and
        // that is what a client is told instead of a made-up function (S. 292).
        if (member.isCalculated()) {
            return 127;
        }
        // a measure that does not add up over time is read as a sum at each leaf and says how it is made one value: an
        // average rate 10, an end of day rate 14, an amount by account 15
        if (member instanceof Measure measure
                && measure.leafWise().orElse(null) instanceof LeafWise.ByAccount) {
            return 15;
        }
        if (member instanceof Measure measure
                && measure.leafWise().orElse(null) instanceof LeafWise.OverTime overTime) {
            return switch (overTime.combine()) {
            case AVERAGE -> 10;
            case FIRST_CHILD -> 11;
            case LAST_CHILD -> 12;
            case FIRST -> 13;
            case LAST -> 14;
            };
        }
        {
            String function = aggregateFunctionOf(member);
            if (function != null) {
                if (function.equalsIgnoreCase("Sum")) {
                    return 1;
                }
                if (function.equalsIgnoreCase("Count")) {
                    return 2;
                }
                if (function.equalsIgnoreCase("Min")) {
                    return 3;
                }
                if (function.equalsIgnoreCase("Max")) {
                    return 4;
                }
                if (function.equalsIgnoreCase("Avg")) {
                    return 5;
                }
                if (function.equalsIgnoreCase("DistinctCount")) {
                    return 8;
                }
            }
        }
        return 0;
    }

    // --- MDSCHEMA_MEASUREGROUPS: one row per measure group ---

    public List<EObject> measureGroups(RestrictionValues restrictions, XmlaRequest caller) {
        Optional<String> catalogName = restrictions.value("CATALOG_NAME").or(restrictions::catalogProperty);
        Optional<String> cubeName = restrictions.value("CUBE_NAME");
        Optional<String> measureGroupName = restrictions.value("MEASUREGROUP_NAME");

        List<EObject> result = new ArrayList<>();
        for (Catalog catalog : DiscoverScope.catalogs(contexts, catalogName, caller)) {
            for (Cube cube : filterByName(accessibleCubes(catalog, caller), cubeName)) {
                for (String group : measureGroupsOf(cube)) {
                    if (measureGroupName.isPresent() && !measureGroupName.get().equals(group)) {
                        continue;
                    }
                    MdschemaMeasuregroupsRow row = FACTORY.createMdschemaMeasuregroupsRow();
                    row.setCatalogName(catalog.getName());
                    row.setCubeName(cube.getName());
                    row.setMeasureGroupName(group);
                    row.setDescription("");
                    row.setIsWriteEnabled(cube.isWriteEnabled());
                    row.setMeasureGroupCaption(group);
                    result.add(row);
                }
            }
        }
        return result;
    }

    /**
     * The measure groups of a cube, in the order its stored measures name them. A cube whose measures name no group
     * is the one group there is, named like the cube.
     */
    private static List<String> measureGroupsOf(Cube cube) {
        List<String> groups = new ArrayList<>();
        for (Member measure : storedMeasuresOf(cube)) {
            String group = groupOf(measure, cube);
            if (!groups.contains(group)) {
                groups.add(group);
            }
        }
        return groups.isEmpty() ? List.of(cube.getName()) : groups;
    }

    /** The stored measures of a cube, without the calculated ones it defines. */
    private static List<Member> storedMeasuresOf(Cube cube) {
        List<Member> measures = cube.getMeasures();
        return measures == null ? List.of() : measures.stream().filter(measure -> !measure.isCalculated()).toList();
    }

    /** The group a stored measure is read with: the one it names, else the cube's. */
    private static String groupOf(Member measure, Cube cube) {
        return measure instanceof Measure stored
                ? stored.measureGroup().orElse(cube.getName())
                : cube.getName();
    }

    // --- MDSCHEMA_MEASUREGROUP_DIMENSIONS ---

    /**
     * One row per measure group and dimension the group relates to, as Analysis Services answers it: a dimension the
     * facts of the group carry no coordinate for is no dimension of the group, and the measures are none either.
     */
    public List<EObject> measureGroupDimensions(RestrictionValues restrictions, XmlaRequest caller) {
        Optional<String> catalogName = restrictions.value("CATALOG_NAME").or(restrictions::catalogProperty);
        Optional<String> cubeName = restrictions.value("CUBE_NAME");
        Optional<String> measureGroupName = restrictions.value("MEASUREGROUP_NAME");
        Optional<String> dimensionUniqueName = restrictions.value("DIMENSION_UNIQUE_NAME");

        List<EObject> result = new ArrayList<>();
        for (Catalog catalog : DiscoverScope.catalogs(contexts, catalogName, caller)) {
            List<Cube> cubes = accessibleCubes(catalog, caller);
            for (Cube cube : filterByName(cubes, cubeName)) {
                List<? extends Dimension> dimensions = cube.getDimensions() == null ? List.of() : cube.getDimensions();
                for (String group : measureGroupsOf(cube)) {
                    if (measureGroupName.isPresent() && !measureGroupName.get().equals(group)) {
                        continue;
                    }
                    List<Measure> measures = measuresOfGroup(cube, group);
                    for (Dimension dimension : dimensions) {
                        if (dimension.isMeasures() || (dimensionUniqueName.isPresent()
                                && !dimensionUniqueName.get().equals(dimension.getUniqueName()))) {
                            continue;
                        }
                        if (!shown(restrictions, "DIMENSION_VISIBILITY", dimension.isVisible())) {
                            continue;
                        }
                        // a group of no stored measure - a cube that names none - relates to every dimension
                        Optional<Measure> varying = measures.stream()
                                .filter(measure -> measure.varies(dimension)).findFirst();
                        if (varying.isEmpty() && !measures.isEmpty()) {
                            continue;
                        }
                        MdschemaMeasuregroupDimensionsRow row = FACTORY.createMdschemaMeasuregroupDimensionsRow();
                        row.setCatalogName(catalog.getName());
                        row.setCubeName(cube.getName());
                        row.setMeasureGroupName(group);
                        // ONE and MANY for every dimension a group reaches by one key, a dimension of the facts
                        // themselves too
                        row.setMeasureGroupCardinality("ONE");
                        row.setDimensionUniqueName(dimension.getUniqueName());
                        row.setDimensionCardinality("MANY");
                        row.setDimensionIsVisible(dimension.isVisible());
                        row.setDimensionIsFactDimension(dimension.isFactDimension());
                        row.setDimensionGranularity(granularityOf(varying, dimension));
                        result.add(row);
                    }
                }
            }
        }
        return result;
    }

    /**
     * Where the facts of a group reach a dimension, named as Analysis Services names it: the unique name of the
     * attribute hierarchy of that level, the hierarchy whose one level it is. A level without such a hierarchy is
     * named itself. A group that names no level reaches the lowest level of the dimension's first hierarchy.
     */
    private static String granularityOf(Optional<Measure> measure,
            Dimension dimension) {
        Optional<Level> level = measure.flatMap(stored -> stored.granularityIn(dimension))
                .or(() -> lowestLevelOf(dimension));
        return level.map(reached -> attributeHierarchyOf(dimension, reached).map(Hierarchy::getUniqueName)
                .orElse(reached.getUniqueName())).orElse("");
    }

    private static Optional<Level> lowestLevelOf(Dimension dimension) {
        List<? extends Hierarchy> hierarchies = dimension.getHierarchies();
        if (hierarchies == null || hierarchies.isEmpty() || hierarchies.getFirst().getLevels() == null
                || hierarchies.getFirst().getLevels().isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(hierarchies.getFirst().getLevels().getLast());
    }

    /** The hierarchy of the dimension whose one level below All bears the level's name. */
    private static Optional<Hierarchy> attributeHierarchyOf(Dimension dimension, Level level) {
        for (Hierarchy hierarchy : dimension.getHierarchies()) {
            List<? extends Level> own = hierarchy.getLevels() == null ? List.of()
                    : hierarchy.getLevels().stream().filter(candidate -> !candidate.isAll()).toList();
            if (own.size() == 1 && own.getFirst().getName().equals(level.getName())) {
                return Optional.of(hierarchy);
            }
        }
        return Optional.empty();
    }

    /** The stored measures of a cube read with that group. */
    private static List<Measure> measuresOfGroup(Cube cube, String group) {
        List<Measure> measures = new ArrayList<>();
        for (Member measure : storedMeasuresOf(cube)) {
            if (measure instanceof Measure stored
                    && groupOf(measure, cube).equals(group)) {
                measures.add(stored);
            }
        }
        return measures;
    }

    // --- MDSCHEMA_MEMBERS, ported from Utils.getMdSchemaMembersResponseRow ---

    public List<EObject> members(RestrictionValues restrictions, XmlaRequest caller) {
        Optional<String> catalogName = restrictions.value("CATALOG_NAME").or(restrictions::catalogProperty);
        Optional<String> cubeName = restrictions.value("CUBE_NAME");
        Optional<String> dimensionUniqueName = restrictions.value("DIMENSION_UNIQUE_NAME");
        Optional<String> hierarchyUniqueName = restrictions.value("HIERARCHY_UNIQUE_NAME");
        Optional<String> levelUniqueName = restrictions.value("LEVEL_UNIQUE_NAME");
        Optional<String> levelNumber = restrictions.value("LEVEL_NUMBER");
        Optional<String> memberUniqueName = restrictions.value("MEMBER_UNIQUE_NAME");
        Optional<String> treeOp = restrictions.value("TREE_OP");
        Predicate<Member> called = calledBy(restrictions.value("MEMBER_NAME"), restrictions.value("MEMBER_CAPTION"),
                restrictions.value("MEMBER_TYPE"));
        // the members of a level are read by that name, or caption, alone; the predicate then checks both
        Optional<NamedBy> namedBy = restrictions.value("MEMBER_NAME").map(name -> new NamedBy(name, false))
                .or(() -> restrictions.value("MEMBER_CAPTION").map(caption -> new NamedBy(caption, true)));

        // every combination is answered, the cube or the catalog alone included, and nothing is cut short; only
        // TREE_OP without a member and without anything else that names members answers no rows
        if (treeOp.isPresent() && memberUniqueName.isEmpty() && levelUniqueName.isEmpty()
                && hierarchyUniqueName.isEmpty() && dimensionUniqueName.isEmpty()) {
            return List.of();
        }
        List<EObject> result = new ArrayList<>();
        for (Catalog catalog : DiscoverScope.catalogs(contexts, catalogName, caller)) {
            CatalogReader reader = readerFor(catalog, caller);
            for (Cube cube : filterByName(accessibleCubes(reader), cubeName)) {
                if (memberUniqueName.isPresent() && treeOp.isPresent()) {
                    relativesOfMember(reader, catalog.getName(), cube, memberUniqueName.get(), mask(treeOp.get()),
                            called, result);
                    continue;
                }
                membersOfCube(reader, catalog.getName(), cube, dimensionUniqueName, hierarchyUniqueName,
                        levelUniqueName, levelNumber, called.and(member -> memberUniqueName
                                .map(name -> name.equals(member.getUniqueName())).orElse(true)),
                        namedBy, result);
            }
        }
        return result;
    }

    /**
     * The restrictions by what a member is called and what kind it is: MEMBER_NAME and MEMBER_CAPTION ignoring case,
     * as every name of this server; MEMBER_TYPE as the number of the kind (1 regular, 2 All, 3 measure, 4 formula).
     */
    private static Predicate<Member> calledBy(Optional<String> memberName, Optional<String> memberCaption,
            Optional<String> memberType) {
        return member -> memberName.map(name -> name.equalsIgnoreCase(member.getName())).orElse(true)
                && memberCaption.map(caption -> caption.equalsIgnoreCase(member.getCaption())).orElse(true)
                && memberType.map(type -> Integer.parseInt(type.trim()) == memberType(member.getMemberType()))
                        .orElse(true);
    }

    /** The bits of TREE_OP; a value that is no number asks for nothing. */
    private static int mask(String treeOp) {
        try {
            return Integer.parseInt(treeOp.trim());
        } catch (NumberFormatException e) {
            LOGGER.warn("TREE_OP {} is no number; answering no relatives", treeOp);
            return 0;
        }
    }

    /**
     * The members a client asks for around one member: TREE_OP says which relations it wants, the bits of the
     * specification: 0x01 children, 0x02 siblings, 0x04 parent, 0x08 the member itself, 0x10 descendants, 0x20
     * ancestors. Each member once, those the role may see.
     */
    private static void relativesOfMember(CatalogReader reader, String catalogName, Cube cube, String uniqueName,
            int treeOp, Predicate<Member> called, List<EObject> result) {
        Member member = Util.lookupCompound(reader, cube,
                Util.parseIdentifier(uniqueName), false,
                DataType.MEMBER) instanceof Member found ? found : null;
        if (member == null) {
            return;
        }
        List<Member> wanted = new ArrayList<>();
        if ((treeOp & 0x08) != 0) {
            wanted.add(member);
        }
        if ((treeOp & 0x04) != 0 && member.getParentMember() != null) {
            wanted.add(member.getParentMember());
        }
        if ((treeOp & 0x20) != 0) {
            for (Member above = member.getParentMember(); above != null; above = above.getParentMember()) {
                wanted.add(above);
            }
        }
        if ((treeOp & 0x02) != 0) {
            for (Member sibling : reader.getLevelMembers(member.getLevel(), true)) {
                if (!sibling.equals(member) && Objects.equals(sibling.getParentMember(),
                        member.getParentMember())) {
                    wanted.add(sibling);
                }
            }
        }
        if ((treeOp & 0x01) != 0) {
            wanted.addAll(reader.getMemberChildren(member));
        }
        if ((treeOp & 0x10) != 0) {
            List<Member> level = new ArrayList<>(reader.getMemberChildren(member));
            while (!level.isEmpty()) {
                wanted.addAll(level);
                List<Member> below = new ArrayList<>();
                for (Member each : level) {
                    below.addAll(reader.getMemberChildren(each));
                }
                level = below;
            }
        }
        List<String> seen = new ArrayList<>();
        for (Member relative : wanted) {
            if (!called.test(relative) || seen.contains(relative.getUniqueName()) || !visible(relative)) {
                continue;
            }
            seen.add(relative.getUniqueName());
            result.add(memberRow(catalogName, cube, relative));
        }
    }

    /** The name, or caption, a request for members names its members by. */
    private record NamedBy(String text, boolean caption) {
    }

    /** The members of a level; where the request names them, only those it names, read without the others. */
    private static List<Member> levelMembers(CatalogReader reader, Level level, Optional<NamedBy> namedBy) {
        return namedBy.isPresent() ? reader.getLevelMembersCalled(level, namedBy.get().text(), namedBy.get().caption())
                : reader.getLevelMembers(level, true);
    }

    /** The members the role may see, of the levels, hierarchies and dimensions the restrictions name. */
    private static void membersOfCube(CatalogReader reader, String catalogName, Cube cube,
            Optional<String> dimensionUniqueName, Optional<String> hierarchyUniqueName,
            Optional<String> levelUniqueName, Optional<String> levelNumber, Predicate<Member> wanted,
            Optional<NamedBy> namedBy, List<EObject> result) {
        if (levelUniqueName.isPresent()) {
            Level level = lookupLevel(reader, cube, levelUniqueName.get());
            if (level != null) {
                membersOfLevelList(catalogName, cube, levelMembers(reader, level, namedBy), wanted, result);
            }
            return;
        }
        for (Dimension dimension : reader.getCubeDimensions(cube)) {
            if (dimensionUniqueName.isPresent() && !dimensionUniqueName.get().equals(dimension.getUniqueName())) {
                continue;
            }
            for (Hierarchy hierarchy : reader.getDimensionHierarchies(dimension)) {
                if (hierarchyUniqueName.isPresent() && !hierarchyUniqueName.get().equals(hierarchy.getUniqueName())) {
                    continue;
                }
                membersOfHierarchy(reader, catalogName, cube, hierarchy, levelNumber, wanted, namedBy, result);
            }
        }
    }

    /** The members of a hierarchy, level by level, or of one depth of it. */
    private static void membersOfHierarchy(CatalogReader reader, String catalogName, Cube cube, Hierarchy hierarchy,
            Optional<String> levelNumber, Predicate<Member> wanted, Optional<NamedBy> namedBy, List<EObject> result) {
        List<? extends Level> levels = hierarchy.getLevels() == null ? List.of() : hierarchy.getLevels();
        if (levelNumber.isPresent()) {
            int number = Integer.parseInt(levelNumber.get().trim());
            if (number >= 0 && number < levels.size()) {
                membersOfLevelList(catalogName, cube, levelMembers(reader, levels.get(number), namedBy), wanted,
                        result);
            }
            return;
        }
        // each member once, at the first level that lists it
        Set<String> listed = new HashSet<>();
        for (Level level : levels) {
            membersOfLevelList(catalogName, cube, levelMembers(reader, level, namedBy),
                    wanted.and(member -> listed.add(member.getUniqueName())), result);
        }
    }

    private static void membersOfLevelList(String catalogName, Cube cube, List<Member> members,
            Predicate<Member> wanted, List<EObject> result) {
        for (Member member : members) {
            if (wanted.test(member) && visible(member)) {
                result.add(memberRow(catalogName, cube, member));
            }
        }
    }

    /** Whether the member is shown: a member marked invisible is in no list. */
    private static boolean visible(Member member) {
        Object visible = member.getPropertyValue("$visible");
        return !(visible instanceof Boolean shown) || shown;
    }

    private static EObject memberRow(String catalogName, Cube cube, Member member) {
        Level level = member.getLevel();
        Hierarchy hierarchy = level.getHierarchy();
        Dimension dimension = hierarchy.getDimension();
        int depth = level.getDepth();

        String parentUniqueName = null;
        if (depth != 0 && member.getParentMember() != null) {
            parentUniqueName = member.getParentMember().getUniqueName();
        }

        MdschemaMembersRow row = FACTORY.createMdschemaMembersRow();
        row.setCatalogName(catalogName);
        row.setCubeName(cube.getName());
        row.setDimensionUniqueName(dimension.getUniqueName());
        row.setHierarchyUniqueName(hierarchy.getUniqueName());
        row.setLevelUniqueName(level.getUniqueName());
        row.setLevelNumber((long) depth);
        row.setMemberOrdinal(0L);
        row.setMemberName(member.getName());
        row.setMemberUniqueName(member.getUniqueName());
        row.setMemberType(memberType(member.getMemberType()));
        if (member.getCaption() != null) {
            row.setMemberCaption(member.getCaption());
        }
        row.setChildrenCardinality(100L);
        row.setParentLevel((long) (depth == 0 ? 0 : depth - 1));
        if (parentUniqueName != null) {
            row.setParentUniqueName(parentUniqueName);
        }
        row.setParentCount((long) (member.getParentMember() == null ? 0 : 1));
        if (member.getDescription() != null) {
            row.setDescription(member.getDescription());
        }
        return row;
    }

    /** MDMEMBER_TYPE_*: 1 regular, 2 all, 3 measure, 4 formula, 0 unknown. */
    private static int memberType(Member.MemberType memberType) {
        if (memberType == null) {
            return 1;
        }
        switch (memberType) {
        case REGULAR:
            return 1;
        case ALL:
            return 2;
        case MEASURE:
            return 3;
        case FORMULA:
            return 4;
        case UNKNOWN:
            return 0;
        default:
            return 1;
        }
    }

    /** The level among those the role may see, or null. */
    private static Level lookupLevel(CatalogReader reader, Cube cube, String levelUniqueName) {
        for (Dimension dimension : reader.getCubeDimensions(cube)) {
            for (Hierarchy hierarchy : reader.getDimensionHierarchies(dimension)) {
                for (Level level : hierarchy.getLevels()) {
                    if (levelUniqueName.equals(level.getUniqueName())) {
                        return level;
                    }
                }
            }
        }
        return null;
    }

    // --- MDSCHEMA_PROPERTIES, ported from Utils.getMdSchemaPropertiesResponseRow
    // ---

    public List<EObject> properties(RestrictionValues restrictions, XmlaRequest caller) {
        Optional<String> catalogName = restrictions.value("CATALOG_NAME").or(restrictions::catalogProperty);
        Optional<String> cubeName = restrictions.value("CUBE_NAME");
        Optional<String> dimensionUniqueName = restrictions.value("DIMENSION_UNIQUE_NAME");
        Optional<String> hierarchyUniqueName = restrictions.value("HIERARCHY_UNIQUE_NAME");
        Optional<String> levelUniqueName = restrictions.value("LEVEL_UNIQUE_NAME");
        Optional<String> propertyName = restrictions.value("PROPERTY_NAME");
        Optional<String> propertyType = restrictions.value("PROPERTY_TYPE");

        // Every property this engine has is a visible one.
        if (!shown(restrictions, "PROPERTY_VISIBILITY", true)) {
            return List.of();
        }
        // PROPERTY_TYPE: 1 member property (the default), 2 cell property.
        int type = 1;
        if (propertyType.isPresent()) {
            type = Integer.parseInt(propertyType.get());
        }
        if (type == 2) {
            return cellProperties();
        }
        if (type != 1) {
            return List.of();
        }

        List<EObject> result = new ArrayList<>();
        for (Catalog catalog : DiscoverScope.catalogs(contexts, catalogName, caller)) {
            CatalogReader reader = readerFor(catalog, caller);
            for (Cube cube : filterByName(accessibleCubes(reader), cubeName)) {
                if (levelUniqueName.isPresent()) {
                    // A level unique name names its dimension and hierarchy implicitly.
                    Level level = lookupLevel(reader, cube, levelUniqueName.get());
                    if (level != null) {
                        propertiesOfLevel(catalog.getName(), cube, level, propertyName, result);
                    }
                    continue;
                }
                List<? extends Dimension> dimensions = cube.getDimensions() == null ? List.of() : cube.getDimensions();
                for (Dimension dimension : dimensions) {
                    if (dimensionUniqueName.isPresent()
                            && !dimensionUniqueName.get().equals(dimension.getUniqueName())) {
                        continue;
                    }
                    List<? extends Hierarchy> hierarchies = dimension.getHierarchies() == null ? List.of()
                            : dimension.getHierarchies();
                    for (Hierarchy hierarchy : hierarchies) {
                        if (hierarchyUniqueName.isPresent()
                                && !hierarchyUniqueName.get().equals(hierarchy.getUniqueName())) {
                            continue;
                        }
                        List<? extends Level> levels = hierarchy.getLevels() == null ? List.of()
                                : hierarchy.getLevels();
                        for (Level level : levels) {
                            propertiesOfLevel(catalog.getName(), cube, level, propertyName, result);
                        }
                    }
                }
            }
        }
        return result;
    }

    private static void propertiesOfLevel(String catalogName, Cube cube, Level level, Optional<String> propertyName,
            List<EObject> result) {
        org.eclipse.daanse.olap.api.element.Property[] properties = level.getProperties();
        if (properties == null) {
            return;
        }
        for (org.eclipse.daanse.olap.api.element.Property property : properties) {
            if (property == null) {
                continue;
            }
            if (propertyName.isPresent() && !propertyName.get().equals(property.getName())) {
                continue;
            }
            result.add(memberPropertyRow(catalogName, cube, level, property));
        }
    }

    private static EObject memberPropertyRow(String catalogName, Cube cube, Level level,
            org.eclipse.daanse.olap.api.element.Property property) {
        Hierarchy hierarchy = level.getHierarchy();
        Dimension dimension = hierarchy.getDimension();
        String description = cube.getName() + " Cube - " + DiscoverScope.hierarchyName(hierarchy.getName(), dimension.getName())
                + " Hierarchy - " + level.getName() + " Level - " + property.getName() + " Property";

        MdschemaPropertiesRow row = FACTORY.createMdschemaPropertiesRow();
        row.setCatalogName(catalogName);
        row.setCubeName(cube.getName());
        row.setDimensionUniqueName(dimension.getUniqueName());
        row.setHierarchyUniqueName(hierarchy.getUniqueName());
        row.setLevelUniqueName(level.getUniqueName());
        row.setPropertyType((short) 1); // MDPROP_MEMBER
        row.setPropertyName(property.getName());
        if (property.getCaption() != null) {
            row.setPropertyCaption(property.getCaption());
        }
        row.setDataType(dbTypeOf(property));
        row.setDescription(description);
        row.setPropertyContentType((short) 0); // MD_PROPTYPE_REGULAR
        row.setPropertyIsVisible(Boolean.TRUE);
        return row;
    }

    /**
     * The cell properties every cube answers with, from the engine's standard set.
     */
    private static List<EObject> cellProperties() {
        List<EObject> result = new ArrayList<>();
        for (Property.StandardCellProperty property : Property.StandardCellProperty.values()) {
            int mask = 0;
            for (Property.TypeFlag flag : property.getType()) {
                mask |= flag.xmlaOrdinal();
            }
            MdschemaPropertiesRow row = FACTORY.createMdschemaPropertiesRow();
            row.setPropertyType((short) mask);
            row.setPropertyName(property.name());
            if (property.getCaption() != null) {
                row.setPropertyCaption(property.getCaption());
            }
            row.setDataType(property.getDatatype().xmlaOrdinal());
            row.setPropertyIsVisible(Boolean.TRUE);
            result.add(row);
        }
        return result;
    }

    /** DBTYPE constants: 130 string, 5 double, 11 boolean. */
    private static int dbTypeOf(org.eclipse.daanse.olap.api.element.Property property) {
        if (property.getType() == null) {
            return 130;
        }
        switch (property.getType()) {
        case TYPE_STRING:
            return 130;
        case TYPE_INTEGER:
        case TYPE_LONG:
        case TYPE_NUMERIC:
            return 5;
        case TYPE_BOOLEAN:
            return 11;
        default:
            return 130;
        }
    }

    // --- MDSCHEMA_KPIS, ported from Utils.getMdSchemaKpisResponseRow ---

    public List<EObject> kpis(RestrictionValues restrictions, XmlaRequest caller) {
        Optional<String> catalogName = restrictions.value("CATALOG_NAME").or(restrictions::catalogProperty);
        Optional<String> cubeName = restrictions.value("CUBE_NAME");
        Optional<String> kpiName = restrictions.value("KPI_NAME");

        List<EObject> result = new ArrayList<>();
        for (Catalog catalog : DiscoverScope.catalogs(contexts, catalogName, caller)) {
            for (Cube cube : filterByName(accessibleCubes(catalog, caller), cubeName)) {
                for (KPI kpi : cube.getKPIs()) {
                    if (kpiName.isPresent() && !kpiName.get().equals(kpi.getName())) {
                        continue;
                    }
                    result.add(kpiRow(catalog.getName(), cube.getName(), kpi));
                }
            }
        }
        return result;
    }

    private static EObject kpiRow(String catalogName, String cubeName, KPI kpi) {
        MdschemaKpisRow row = FACTORY.createMdschemaKpisRow();
        row.setCatalogName(catalogName);
        row.setCubeName(cubeName);
        row.setMeasureGroupName(cubeName);
        row.setKpiName(kpi.getName());
        row.setKpiCaption(kpi.getName());
        if (kpi.getDescription() != null) {
            row.setKpiDescription(kpi.getDescription());
        }
        if (kpi.getDisplayFolder() != null) {
            row.setKpiDisplayFolder(kpi.getDisplayFolder());
        }
        if (kpi.getValue() != null) {
            row.setKpiValue(kpi.getValue());
        }
        if (kpi.getGoal() != null) {
            row.setKpiGoal(kpi.getGoal());
        }
        if (kpi.getStatus() != null) {
            row.setKpiStatus(kpi.getStatus());
        }
        if (kpi.getTrend() != null) {
            row.setKpiTrend(kpi.getTrend());
        }
        if (kpi.getStatusGraphic() != null) {
            row.setKpiStatusGraphic(kpi.getStatusGraphic());
        }
        if (kpi.getTrendGraphic() != null) {
            row.setKpiTrendGraphic(kpi.getTrendGraphic());
        }
        if (kpi.getWeight() != null) {
            row.setKpiWeight(kpi.getWeight());
        }
        if (kpi.getCurrentTimeMember() != null) {
            row.setKpiCurrentTimeMember(kpi.getCurrentTimeMember());
        }
        if (kpi.getParentKpi() != null) {
            row.setKpiParentKpiName(kpi.getParentKpi().getName());
        }
        return row;
    }

    // --- MDSCHEMA_SETS, ported from Utils.getMdSchemaSetsResponseRow ---

    public List<EObject> sets(RestrictionValues restrictions, XmlaRequest caller) {
        Optional<String> catalogName = restrictions.value("CATALOG_NAME").or(restrictions::catalogProperty);
        Optional<String> cubeName = restrictions.value("CUBE_NAME");
        Optional<String> setName = restrictions.value("SET_NAME");

        List<EObject> result = new ArrayList<>();
        for (Catalog catalog : DiscoverScope.catalogs(contexts, catalogName, caller)) {
            List<Cube> cubes = accessibleCubes(catalog, caller);
            for (Cube cube : filterByName(cubes, cubeName)) {
                NamedSet[] sets = cube.getNamedSets();
                if (sets == null) {
                    continue;
                }
                for (NamedSet set : sets) {
                    if (setName.isPresent() && !setName.get().equals(set.getName())) {
                        continue;
                    }
                    result.add(setRow(catalog.getName(), cube.getName(), set));
                }
            }
        }
        return result;
    }

    private static EObject setRow(String catalogName, String cubeName, NamedSet set) {
        StringBuilder dimensions = new StringBuilder();
        for (Hierarchy hierarchy : set.getHierarchies()) {
            if (dimensions.length() > 0) {
                dimensions.append(',');
            }
            dimensions.append(hierarchy.getUniqueName());
        }

        MdschemaSetsRow row = FACTORY.createMdschemaSetsRow();
        row.setCatalogName(catalogName);
        row.setCubeName(cubeName);
        row.setSetName(set.getName());
        row.setScope(1); // MDSET_SCOPE_GLOBAL
        if (set.getDescription() != null) {
            row.setDescription(set.getDescription());
        }
        if (set.getExp() != null) {
            row.setExpression(set.getExp().toString());
        }
        row.setDimensions(dimensions.toString());
        if (set.getCaption() != null) {
            row.setSetCaption(set.getCaption());
        }
        if (set.getDisplayFolder() != null) {
            row.setSetDisplayFolder(set.getDisplayFolder());
        }
        row.setSetEvaluationContext(1); // MDSET_RESOLUTION_STATIC
        return row;
    }

    // --- MDSCHEMA_FUNCTIONS: the function catalogue is context independent ---

    public List<EObject> functions(RestrictionValues restrictions) {
        List<Context<?>> all = contexts.getContexts();
        if (all.isEmpty()) {
            return List.of();
        }
        String lcid = restrictions.properties() == null ? null
                : restrictions.properties().getLocaleIdentifier() == null ? null
                        : String.valueOf(restrictions.properties().getLocaleIdentifier());
        return FunctionRows.rows(all.get(0).getFunctionService(), functionTexts, FunctionRows.localeOf(lcid),
                restrictions.value("FUNCTION_NAME"), restrictions.value("ORIGIN"), restrictions.value("INTERFACE_NAME"),
                restrictions.value("LIBRARY_NAME"));
    }

    // --- shared helpers, the connector's counterpart of the bridge's Utils filters
    // ---

    /** The catalog as the caller's role sees it. */
    private CatalogReader readerFor(Catalog catalog, XmlaRequest caller) {
        return contexts.getConnection(caller, catalog.getName()).getCatalogReader();
    }

    /** The cubes of the catalog the caller's role may see. */
    private List<Cube> accessibleCubes(Catalog catalog, XmlaRequest caller) {
        return accessibleCubes(readerFor(catalog, caller));
    }

    private static List<Cube> accessibleCubes(CatalogReader reader) {
        List<Cube> cubes = reader.getCubes();
        return cubes == null ? List.of() : cubes;
    }

    /**
     * The catalogs in scope: the named one when the server has it, all of them
     * otherwise.
     */
    /**
     * Whether a name a restriction carries names this element: without regard to case, as the query's
     * name resolution reads names.
     */
    private static int originBitmask(String declared) {
        try {
            return declared == null ? 1 : Integer.parseInt(declared.strip());
        } catch (NumberFormatException notANumber) {
            return 1;
        }
    }

    static boolean sameName(String restricted, String name) {
        return restricted.equalsIgnoreCase(name);
    }

    private static List<Cube> filterByName(List<Cube> cubes, Optional<String> cubeName) {
        if (cubeName.isEmpty()) {
            return cubes;
        }
        List<Cube> filtered = new ArrayList<>();
        for (Cube cube : cubes) {
            if (cubeName.get().equals(cube.getName())) {
                filtered.add(cube);
            }
        }
        return filtered;
    }

    // --- MDSCHEMA_INPUT_DATASOURCES ---

    /** The two values [MS-SSAS] allows for DATASOURCE_TYPE; this server is the first. */
    private static final String RELATIONAL = "Relational";

    /**
     * The data source each catalog reads from, one row per catalog.
     * <p>
     * "The data source objects defined within the database", as [MS-SSAS] puts it.
     * Analysis Services keeps a data source view holding several named sources; a
     * context here has exactly one, so the row describes the context's own store and
     * carries its name. {@code DATASOURCE_TYPE} is {@code Relational}, the other of
     * the two values the specification allows being {@code Olap}.
     * <p>
     * Four columns stay absent rather than plausible. {@code SCHEMA_NAME} is
     * product-specific and a real server leaves it empty. {@code CREATED_ON} and
     * {@code LAST_SCHEMA_UPDATE} would have to be invented, and a timestamp of "now"
     * is worse than none - a client caching on it re-reads the metadata after every
     * query. {@code TIMEOUT} and {@code DBMS_VERSION} would need a live JDBC
     * connection, which is more than a metadata request should open; the dialect
     * names the store without one.
     */
    public List<EObject> inputDatasources(RestrictionValues restrictions, XmlaRequest caller) {
        Optional<String> catalogName = restrictions.value("CATALOG_NAME").or(restrictions::catalogProperty);
        Optional<String> datasourceName = restrictions.value("DATASOURCE_NAME");
        Optional<String> datasourceType = restrictions.value("DATASOURCE_TYPE");

        // A restriction on a column this server never fills matches nothing. Returning
        // every row instead would do the one thing a restriction must never do: widen.
        if (restrictions.value("SCHEMA_NAME").isPresent()) {
            return List.of();
        }
        if (datasourceType.isPresent() && !RELATIONAL.equalsIgnoreCase(datasourceType.get())) {
            return List.of();
        }

        List<EObject> result = new ArrayList<>();
        for (Catalog catalog : DiscoverScope.catalogs(contexts, catalogName, caller)) {
            if (datasourceName.isPresent() && !datasourceName.get().equals(catalog.getName())) {
                continue;
            }
            result.add(inputDatasourceRow(catalog));
        }
        return result;
    }

    private EObject inputDatasourceRow(Catalog catalog) {
        MdschemaInputDatasourcesRow row = FACTORY.createMdschemaInputDatasourcesRow();
        row.setCatalogName(catalog.getName());
        row.setDatasourceName(catalog.getName());
        row.setDatasourceType(RELATIONAL);
        contexts.getContext(catalog.getName()).ifPresent(context -> {
            context.getDescription().ifPresent(row::setDescription);
            if (context instanceof RelationalContext<?> relational && relational.getDialect() != null) {
                row.setDbmsName(relational.getDialect().name());
            }
        });
        return row;
    }
}
