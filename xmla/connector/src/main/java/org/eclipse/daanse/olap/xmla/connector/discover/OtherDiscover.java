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
package org.eclipse.daanse.olap.xmla.connector.discover;

import java.io.StringWriter;
import java.math.BigInteger;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.function.Consumer;

import javax.xml.datatype.DatatypeConfigurationException;
import javax.xml.datatype.DatatypeFactory;
import javax.xml.datatype.XMLGregorianCalendar;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamWriter;

import org.eclipse.daanse.olap.api.Context;
import org.eclipse.daanse.olap.api.DataTypeJdbc;
import org.eclipse.daanse.olap.api.catalog.CatalogReader;
import org.eclipse.daanse.olap.api.connection.Connection;
import org.eclipse.daanse.olap.api.element.Catalog;
import org.eclipse.daanse.olap.api.element.DimensionType;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.element.StoredMeasure;
import org.eclipse.daanse.olap.api.result.Property;
import org.eclipse.daanse.olap.common.StandardProperty;
import org.eclipse.daanse.olap.xmla.connector.common.CatalogTimestamps;
import org.eclipse.daanse.olap.xmla.connector.common.DdlIds;
import org.eclipse.daanse.olap.xmla.connector.discover.csdl.CsdlDocuments;
import org.eclipse.daanse.olap.xmla.connector.discover.csdl.CsdlEmitterImpl;
import org.eclipse.daanse.olap.xmla.connector.discover.csdl.CsdlRequest;
import org.eclipse.daanse.olap.xmla.connector.discover.csdl.CsdlVersion;
import org.eclipse.daanse.olap.xmla.connector.discover.csdl.LocalePolicy;
import org.eclipse.daanse.olap.xmla.connector.ContextListSupplyer;
import org.eclipse.daanse.olap.xmla.connector.common.DiscoverScope;
import org.eclipse.daanse.xmla.model.engine.AggregateFunctionEnum;
import org.eclipse.daanse.xmla.model.engine.CardinalityEnum;
import org.eclipse.daanse.xmla.model.engine.Cube;
import org.eclipse.daanse.xmla.model.engine.CubeDimension;
import org.eclipse.daanse.xmla.model.engine.CubeHierarchy;
import org.eclipse.daanse.xmla.model.engine.Database;
import org.eclipse.daanse.xmla.model.engine.Dimension;
import org.eclipse.daanse.xmla.model.engine.DimensionAttribute;
import org.eclipse.daanse.xmla.model.engine.DimensionStateEnum;
import org.eclipse.daanse.xmla.model.engine.DimensionTypeEnum;
import org.eclipse.daanse.xmla.model.engine.EditionEnum;
import org.eclipse.daanse.xmla.model.engine.EngineFactory;
import org.eclipse.daanse.xmla.model.engine.Hierarchy;
import org.eclipse.daanse.xmla.model.engine.Level;
import org.eclipse.daanse.xmla.model.engine.Measure;
import org.eclipse.daanse.xmla.model.engine.MeasureDataTypeEnum;
import org.eclipse.daanse.xmla.model.engine.MeasureGroup;
import org.eclipse.daanse.xmla.model.engine.MeasureGroupAttribute;
import org.eclipse.daanse.xmla.model.engine.MeasureGroupAttributeTypeEnum;
import org.eclipse.daanse.xmla.model.engine.RegularMeasureGroupDimension;
import org.eclipse.daanse.xmla.model.engine.Server;
import org.eclipse.daanse.xmla.model.engine.StateEnum;
import org.eclipse.daanse.xmla.model.engine.StorageModeEnum;
import org.eclipse.daanse.xmla.model.io.EcoreXmlWriter;
import org.eclipse.daanse.xmla.model.io.HardenedXml;
import org.eclipse.daanse.xmla.model.io.PropertyCatalog;
import org.eclipse.daanse.xmla.model.io.XmlaNamespaces;
import org.eclipse.daanse.xmla.model.xmla.PropertyList;
import org.eclipse.daanse.xmla.api.RestrictionValues;
import org.eclipse.daanse.xmla.model.rowset.server.DiscoverCsdlMetadataRow;
import org.eclipse.daanse.xmla.model.rowset.core.DiscoverDatasourcesRow;
import org.eclipse.daanse.xmla.model.rowset.core.DiscoverEnumeratorsRow;
import org.eclipse.daanse.xmla.model.rowset.core.DiscoverKeywordsRow;
import org.eclipse.daanse.xmla.model.rowset.core.DiscoverLiteralsRow;
import org.eclipse.daanse.xmla.model.rowset.core.DiscoverPropertiesRow;
import org.eclipse.daanse.xmla.model.rowset.server.DiscoverXmlMetadataRow;
import org.eclipse.daanse.xmla.model.rowset.core.RowsetCoreFactory;
import org.eclipse.daanse.xmla.model.rowset.server.RowsetServerFactory;
import org.eclipse.daanse.xmla.api.XmlaRefusedException;
import org.eclipse.daanse.xmla.api.XmlaRequest;
import org.eclipse.daanse.xmla.model.io.RowsetCatalog;
import org.eclipse.emf.ecore.EEnum;
import org.eclipse.emf.ecore.EEnumLiteral;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.util.ExtendedMetaData;

/**
 * The DISCOVER_* rowsets: the server describing itself.
 * <p>
 * Ported from the bridge's {@code OtherDiscoverService}, with one deliberate
 * departure: the rows are built as model EObjects rather than api records —
 * there is no converter behind this any more, so what is built here is what
 * goes on the wire.
 * <p>
 * {@code DISCOVER_SCHEMA_ROWSETS} is deliberately not here. It is answered out
 * of the Ecore model by {@code DiscoverSchemaRowsetsProvider}, which is where
 * the reason is written down.
 */
public class OtherDiscover {

    private static final String DAANSE = "Daanse";
    private static final String DBLITERAL = "DBLITERAL_";
    // Two rowset factories, and the split is why: the six rowsets XMLA 1.1 defines
    // itself live in rowset.core, the server's own in rowset.server. This is the
    // only
    // rowset class here that spans both. EngineFactory, used further down, is a
    // third
    // factory but for the engine model rather than for rowsets.
    private static final RowsetCoreFactory CORE = RowsetCoreFactory.eINSTANCE;
    private static final RowsetServerFactory SERVER = RowsetServerFactory.eINSTANCE;
    private static final EngineFactory ENGINE = EngineFactory.eINSTANCE;

    private static final DateTimeFormatter FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss")
            .withZone(ZoneId.systemDefault());

    private final ContextListSupplyer contexts;

    public OtherDiscover(ContextListSupplyer contexts) {
        this.contexts = contexts;
    }

    public List<EObject> dataSources(RestrictionValues restrictions) {
        Optional<String> wanted = restrictions.catalogProperty();
        if (wanted.isEmpty()) {
            wanted = restrictions.value("DataSourceName");
        }

        List<EObject> result = new ArrayList<>();
        if (wanted.isEmpty()) {
            for (Context<?> context : contexts.getContexts()) {
                result.add(dataSource(context));
            }
        } else {
            Optional<Context<?>> context = contexts.getContext(wanted.get());
            if (context.isPresent()) {
                result.add(dataSource(context.get()));
            }
        }
        return result;
    }

    private static EObject dataSource(Context<?> context) {
        DiscoverDatasourcesRow row = CORE.createDiscoverDatasourcesRow();
        row.setDataSourceName("DataSource of " + context.getName());
        context.getDescription().ifPresent(row::setDataSourceDescription);
        // The instance name, as [MS-SSAS] asks: "Contains the information, such as the
        // instance name, that is required to connect to the data source." Over HTTP
        // this rowset is the second round trip of every connection and a client refuses
        // the connection over it, so the value has to be one - the empty string is not.
        // The client keeps it as the connection's DataSourceInfo property and sends it
        // back with every later request.
        row.setDataSourceInfo(SupportedProperties.serverName());
        row.setProviderName(DAANSE);
        row.getProviderType().add("MDP");
        row.setAuthenticationMode("Unauthenticated");
        return row;
    }

    public List<EObject> enumerators() {
        List<EObject> result = new ArrayList<>();
        // The vocabularies are in the model, not in a Java enum here: they are XMLA's
        // own and the same for every provider. The catalogue finds them by the
        // annotation they carry, so adding one is a change to the model alone.
        //
        // Both names come from the model's own wire spelling rather than from its Java
        // one: the enumeration through ExtendedMetaData, the literal through
        // getLiteral,
        // which is where Ecore keeps the text that goes out. Reading element.getName()
        // instead would be a second source for the same thing.
        //
        // The value is the model's too, and it matters that it is: XMLA 1.1 assigns
        // numbers to none of these vocabularies except TreeOp, and has the provider
        // publish through this very rowset whatever it uses. This is that publication.
        for (EEnum enumeration : RowsetCatalog.enumerators()) {
            for (EEnumLiteral element : enumeration.getELiterals()) {
                DiscoverEnumeratorsRow row = CORE.createDiscoverEnumeratorsRow();
                row.setEnumName(ExtendedMetaData.INSTANCE.getName(enumeration));
                row.setEnumType("string");
                row.setElementName(element.getLiteral());
                row.setElementValue(String.valueOf(element.getValue()));
                result.add(row);
            }
        }
        return result;
    }

    public List<EObject> keywords() {
        List<EObject> result = new ArrayList<>();
        List<Context<?>> all = contexts.getContexts();
        if (all != null && !all.isEmpty()) {
            for (String keyword : all.getFirst().getKeywordList()) {
                DiscoverKeywordsRow row = CORE.createDiscoverKeywordsRow();
                row.setKeyword(keyword);
                result.add(row);
            }
        }
        return result;
    }

    public List<EObject> literals() {
        List<EObject> result = new ArrayList<>();
        for (OleDbLiteral literal : OleDbLiteral.values()) {
            DiscoverLiteralsRow row = CORE.createDiscoverLiteralsRow();
            row.setLiteralName(DBLITERAL + literal.name());
            row.setLiteralValue(literal.literalValue());
            if (literal.literalInvalidChars() != null) {
                row.setLiteralInvalidChars(literal.literalInvalidChars());
            }
            if (literal.literalInvalidStartingChars() != null) {
                row.setLiteralInvalidStartingChars(literal.literalInvalidStartingChars());
            }
            row.setLiteralMaxLength(literal.literalMaxLength());
            row.setLiteralNameEnumValue(literal.literalNameEnumValue());
            result.add(row);
        }
        return result;
    }

    public List<EObject> properties(RestrictionValues restrictions, XmlaRequest caller) {
        List<String> wanted = restrictions.values("PropertyName");
        Optional<String> catalogProperty = restrictions.catalogProperty();

        List<EObject> result = new ArrayList<>();
        for (String name : SupportedProperties.NAMES) {
            if (!wanted.isEmpty() && !wanted.contains(name)) {
                continue;
            }
            // orElseThrow is the drift alarm: a name this server answers has to be a
            // property the model states facts for.
            PropertyCatalog.Property property = PropertyCatalog.byName(name).orElseThrow();
            DiscoverPropertiesRow row = CORE.createDiscoverPropertiesRow();
            row.setPropertyName(property.name());
            if (!property.description().isEmpty()) {
                row.setPropertyDescription(property.description());
            }
            row.setPropertyType(property.type());
            row.setPropertyAccessType(property.access());
            row.setIsRequired(Boolean.FALSE);
            row.setValue(propertyValue(property, catalogProperty, caller));
            result.add(row);
        }
        return result;
    }

    private String propertyValue(PropertyCatalog.Property property, Optional<String> catalogProperty,
            XmlaRequest caller) {
        if ("Catalog".equals(property.name())) {
            // The current catalog: the one the client named where this server has it,
            // else the first the caller may open, the one the schema rowsets answer for.
            // A caller with no catalog at all gets no value rather than a fault - the
            // property exists, it is just unset.
            if (catalogProperty.isPresent()) {
                Optional<Context<?>> context = contexts.getContext(catalogProperty.get());
                if (context.isPresent()) {
                    return context.get().getName();
                }
            }
            List<Context<?>> all = contexts.getContexts();
            return all == null ? null
                    : all.stream().filter(context -> DiscoverScope.mayOpen(context, caller)).findFirst()
                            .map(Context::getName).orElse(null);
        }
        String serverTruth = SupportedProperties.VALUES.get(property.name());
        if (serverTruth != null) {
            return serverTruth;
        }
        return property.defaultValue().orElse(null);
    }

    /**
     * DISCOVER_XML_METADATA: the requested object's DDL definition, built from the
     * engine model and serialized into its own namespace - the shape every live
     * server answers with. No restriction means the Server; {@code DatabaseID}
     * selects that Database as the root instead; every {@code ObjectExpansion}
     * except ObjectProperties attaches the Databases children, ExpandObject as
     * references only.
     */
    public List<EObject> xmlMetaData(RestrictionValues restrictions, XmlaRequest caller) {
        // Only a restriction picks the object. [MS-SSAS] lists this rowset's additional
        // restrictions by name - DatabaseID, CubeID, DimensionID and the rest - and the
        // connection's Catalog is not among them: it says which database the session is
        // on, not which object is asked for. Reading it here would answer every request
        // a connected client sends with a Database as the root, and never the Server
        // element AMO reads the version and compatibility level from.
        Optional<String> databaseId = restrictions.value("DatabaseID");
        // Without an ObjectExpansion a recorded Analysis Services 17 answers the Server
        // expanded to the bottom, so the absent value is ExpandFull.
        String expansion = restrictions.value("ObjectExpansion").orElse("ExpandFull");
        // Only ObjectProperties keeps the contained objects out. [MS-SSAS] on the four
        // values: ReferenceOnly "returns only the name/ID/timestamp/state ... for the
        // requested objects and all descendant major objects recursively";
        // ObjectProperties "expands the requested object with no references to
        // contained objects"; ExpandObject is ObjectProperties plus the name, ID and
        // timestamp of contained major objects; ExpandFull expands everything.
        boolean withDatabases = !"ObjectProperties".equalsIgnoreCase(expansion);
        Shape shape = "ReferenceOnly".equalsIgnoreCase(expansion) ? Shape.REFERENCES
                : "ExpandObject".equalsIgnoreCase(expansion) ? Shape.CONTAINED_AS_REFERENCES : Shape.FULL;

        List<EObject> result = new ArrayList<>();
        if (databaseId.isPresent()) {
            Optional<Catalog> catalog = contexts.tryGetFirstByName(databaseId.get(), caller);
            if (catalog.isPresent()) {
                result.add(metadataRow(engineDocument(databaseOf(catalog.get(), servedSince(catalog.get()), shape), "Database")));
            }
            return result;
        }
        List<Catalog> catalogs = contexts.get(caller);
        if (catalogs == null || catalogs.isEmpty()) {
            return result;
        }
        Server server = EngineFactory.eINSTANCE.createServer();
        // The server's own name, not the first catalog's - this is the Server object.
        // It is the same value DISCOVER_PROPERTIES reports as ServerName, so a client
        // that compares the two finds them agreeing.
        String serverName = SupportedProperties.serverName();
        server.setName(serverName);
        server.setId(serverName);
        XMLGregorianCalendar started = timestamp(CatalogTimestamps.server());
        server.setCreatedTimestamp(started);
        server.setLastSchemaUpdate(started);
        // Every expansion states the version, ReferenceOnly too: AMO connects with a
        // ReferenceOnly request and takes Server.Version from it, and Power BI refuses
        // a live connection to a multidimensional model when the version is missing -
        // it reads that as older than SQL Server 2012 SP1 CU4.
        setProperties(server);
        if (withDatabases) {
            for (Catalog catalog : catalogs) {
                XMLGregorianCalendar date = servedSince(catalog);
                server.getDatabases().add(shape == Shape.CONTAINED_AS_REFERENCES ? databaseReference(catalog, date)
                        : databaseOf(catalog, date, shape));
            }
        }
        result.add(metadataRow(engineDocument(server, "Server")));
        return result;
    }

    private static void setProperties(Server server) {
        // Exactly the seven elements a recorded Analysis Services writes here, and in
        // its order: Name, ID, CreatedTimestamp, LastSchemaUpdate, Version, Edition,
        // EditionID. An element more is not free - a reader takes this sequence in
        // order and an unexpected one arrives in the wrong place.
        server.setVersion("13.0.4001.0");
        server.setEdition(EditionEnum.ENTERPRISE64);
        server.setEditionID(1804890536L);
    }

    /** How much of a database an answer shows, after the ObjectExpansion asked for. */
    private enum Shape {
        /** ExpandFull: everything down to the bottom. */
        FULL,
        /** ExpandObject: the database, and name, ID and timestamps of its dimensions and cubes. */
        CONTAINED_AS_REFERENCES,
        /**
         * ReferenceOnly: name, ID, timestamps and state of the database and of every
         * major object below it - dimensions, cubes and their measure groups.
         */
        REFERENCES
    }

    /**
     * The compatibility level of a multidimensional database, stated rather than
     * left out.
     * <p>
     * AMO reads it from the Database element of DISCOVER_XML_METADATA and, finding
     * none, falls back to 1050 - the 2008 R2 level, below what a client needs for a
     * live connection to a multidimensional model. 1100 is SQL Server 2012, which
     * this engine is; 1200 and above mean tabular metadata, which it has not.
     */
    private static final BigInteger MULTIDIMENSIONAL_COMPATIBILITY_LEVEL = BigInteger
            .valueOf(1100);

    /**
     * A database as a reference: name, ID, timestamps and state. A ROLAP catalog
     * answers queries as it stands, which is what Processed says.
     */
    private static Database databaseReference(Catalog catalog, XMLGregorianCalendar date) {
        Database database = ENGINE.createDatabase();
        database.setName(catalog.getName());
        database.setId(idOf(catalog.getName()));
        database.setCreatedTimestamp(date);
        database.setLastSchemaUpdate(date);
        database.setLastProcessed(date);
        database.setState(StateEnum.PROCESSED);
        return database;
    }

    /**
     * The database with its dimensions and cubes, or with only their name, ID and
     * timestamps, as the shape asks. Every name below the database is one AMO
     * accepts.
     */
    private static Database databaseOf(Catalog catalog, XMLGregorianCalendar date, Shape shape) {
        Database database = databaseReference(catalog, date);
        AmoNames dimensionNames = new AmoNames();
        AmoNames dimensionIdsByName = new AmoNames();
        AmoNames cubeNames = new AmoNames();
        AmoNames cubeIds = new AmoNames();
        Map<String, String> idsByName = new HashMap<>();
        // by database dimension ID: the attribute ID of each level name
        Map<String, Map<String, String>> attributeIds = new HashMap<>();
        for (org.eclipse.daanse.olap.api.element.Cube olapCube : catalog.getCubes()) {
            Map<String, String> dimensionIds = new HashMap<>();
            for (var olapDimension : olapCube.getDimensions()) {
                if (!olapDimension.isMeasures()) {
                    String name = olapDimension.getName().trim();
                    String key = name.toLowerCase(Locale.ROOT);
                    String id = idsByName.get(key);
                    if (id == null) {
                        // from the name, so that every answer names the dimension alike
                        id = dimensionIdsByName.id(name);
                        idsByName.put(key, id);
                        Dimension dimension = dimensionOf(olapDimension, id, dimensionNames.name(name), date,
                                attributeIds.computeIfAbsent(id, dimensionId -> new HashMap<>()));
                        database.getDimensions().add(shape == Shape.FULL ? dimension : reference(dimension, shape));
                    }
                    dimensionIds.put(olapDimension.getUniqueName(), id);
                }
            }
            Cube cube = cubeOf(olapCube, dimensionIds, attributeIds, cubeNames.name(olapCube.getName()),
                    cubeIds.id(olapCube.getUniqueName()), date);
            database.getCubes().add(shape == Shape.FULL ? cube : reference(cube, shape));
        }
        return database;
    }

    /**
     * A contained dimension as a reference. ReferenceOnly adds the state: processed
     * as the catalog stands, since it is served.
     */
    private static Dimension reference(Dimension full, Shape shape) {
        Dimension dimension = ENGINE.createDimension();
        dimension.setName(full.getName());
        dimension.setId(full.getId());
        dimension.setCreatedTimestamp(full.getCreatedTimestamp());
        dimension.setLastSchemaUpdate(full.getLastSchemaUpdate());
        if (shape == Shape.REFERENCES) {
            dimension.setLastProcessed(full.getLastSchemaUpdate());
            dimension.setState(DimensionStateEnum.PROCESSED);
        }
        return dimension;
    }

    /** A contained cube as a reference; ReferenceOnly adds its state and its measure groups. */
    private static Cube reference(Cube full, Shape shape) {
        Cube cube = ENGINE.createCube();
        cube.setName(full.getName());
        cube.setId(full.getId());
        cube.setCreatedTimestamp(full.getCreatedTimestamp());
        cube.setLastSchemaUpdate(full.getLastSchemaUpdate());
        if (shape == Shape.REFERENCES) {
            cube.setLastProcessed(full.getLastSchemaUpdate());
            cube.setState(StateEnum.PROCESSED);
            for (MeasureGroup group : full.getMeasureGroups()) {
                cube.getMeasureGroups().add(reference(group));
            }
        }
        return cube;
    }

    /** A measure group as ReferenceOnly shows it. */
    private static MeasureGroup reference(MeasureGroup full) {
        MeasureGroup group = ENGINE.createMeasureGroup();
        group.setName(full.getName());
        group.setId(full.getId());
        group.setCreatedTimestamp(full.getCreatedTimestamp());
        group.setLastSchemaUpdate(full.getLastSchemaUpdate());
        group.setLastProcessed(full.getLastSchemaUpdate());
        group.setState(StateEnum.PROCESSED);
        return group;
    }

    /**
     * The database dimension: every non-All level becomes an attribute, every
     * hierarchy a user hierarchy over those attributes. The attributes keep their
     * own attribute hierarchies hidden - the cube has no hierarchy but the ones
     * the schema declares.
     */
    private static Dimension dimensionOf(org.eclipse.daanse.olap.api.element.Dimension olapDimension, String id,
            String dimensionName, XMLGregorianCalendar date, Map<String, String> attributeIds) {
        Dimension dimension = ENGINE.createDimension();
        dimension.setName(dimensionName);
        dimension.setId(id);
        dimension.setCreatedTimestamp(date);
        dimension.setLastSchemaUpdate(date);
        setIfPresent(olapDimension.getDescription(), dimension::setDescription);
        dimension.setType(olapDimension.getDimensionType() == DimensionType.TIME_DIMENSION ? DimensionTypeEnum.TIME
                : DimensionTypeEnum.REGULAR);
        dimension.setStorageMode(StorageModeEnum.ROLAP);

        // Attributes and hierarchies share one namespace in a dimension - AMO refuses
        // a hierarchy whose ID or name an attribute already holds. A single-level
        // hierarchy is usually named like its level, so the attribute steps aside.
        AmoNames names = new AmoNames();
        AmoNames ids = new AmoNames();
        Map<org.eclipse.daanse.olap.api.element.Hierarchy, String> hierarchyNames = new HashMap<>();
        for (var olapHierarchy : olapDimension.getHierarchies()) {
            hierarchyNames.put(olapHierarchy, names.name(olapHierarchy.getName()));
            // kept as it is: a cube hierarchy names it by this ID
            ids.unique(idOf(olapHierarchy.getUniqueName()));
        }
        Map<String, DimensionAttribute> attributes = new LinkedHashMap<>();
        for (var olapHierarchy : olapDimension.getHierarchies()) {
            Hierarchy hierarchy = ENGINE.createHierarchy();
            hierarchy.setName(hierarchyNames.get(olapHierarchy));
            hierarchy.setId(idOf(olapHierarchy.getUniqueName()));
            setIfPresent(olapHierarchy.getDescription(), hierarchy::setDescription);
            setIfPresent(olapHierarchy.getDisplayFolder(), hierarchy::setDisplayFolder);
            if (olapHierarchy.hasAll() && olapHierarchy.getAllMember() != null) {
                hierarchy.setAllMemberName(olapHierarchy.getAllMember().getName());
            }
            AmoNames levelNames = new AmoNames();
            AmoNames levelIds = new AmoNames();
            for (var olapLevel : olapHierarchy.getLevels()) {
                if (olapLevel.isAll()) {
                    continue;
                }
                DimensionAttribute attribute = attributes.computeIfAbsent(olapLevel.getName(), levelName -> {
                    String name = names.holdsName(levelName) ? names.name(levelName + " Attribute")
                            : names.name(levelName);
                    DimensionAttribute a = ENGINE.createDimensionAttribute();
                    a.setName(name);
                    a.setId(ids.id(name));
                    a.setAttributeHierarchyVisible(Boolean.FALSE);
                    attributeIds.put(levelName, a.getId());
                    return a;
                });
                Level level = ENGINE.createLevel();
                level.setName(levelNames.name(olapLevel.getName()));
                level.setId(levelIds.id(olapLevel.getUniqueName()));
                setIfPresent(olapLevel.getDescription(), level::setDescription);
                level.setSourceAttributeID(attribute.getId());
                hierarchy.getLevels().add(level);
            }
            dimension.getHierarchies().add(hierarchy);
        }
        dimension.getAttributes().addAll(attributes.values());
        return dimension;
    }

    /** {@code dimensionIds} maps a dimension unique name to the ID of its database dimension. */
    private static Cube cubeOf(org.eclipse.daanse.olap.api.element.Cube olapCube, Map<String, String> dimensionIds,
            Map<String, Map<String, String>> attributeIds, String name, String id, XMLGregorianCalendar date) {
        Cube cube = ENGINE.createCube();
        cube.setName(name);
        cube.setId(id);
        cube.setCreatedTimestamp(date);
        cube.setLastSchemaUpdate(date);
        setIfPresent(olapCube.getDescription(), cube::setDescription);
        if (!olapCube.isVisible()) {
            cube.setVisible(Boolean.FALSE);
        }

        AmoNames cubeDimensionNames = new AmoNames();
        for (var olapDimension : olapCube.getDimensions()) {
            if (olapDimension.isMeasures()) {
                continue;
            }
            CubeDimension cubeDimension = ENGINE.createCubeDimension();
            cubeDimension.setId(idOf(olapDimension.getUniqueName()));
            cubeDimension.setName(cubeDimensionNames.name(olapDimension.getName()));
            cubeDimension.setDimensionID(dimensionIds.get(olapDimension.getUniqueName()));
            if (!olapDimension.isVisible()) {
                cubeDimension.setVisible(Boolean.FALSE);
            }
            for (var olapHierarchy : olapDimension.getHierarchies()) {
                if (!olapHierarchy.isVisible()) {
                    CubeHierarchy cubeHierarchy = ENGINE.createCubeHierarchy();
                    cubeHierarchy.setHierarchyID(idOf(olapHierarchy.getUniqueName()));
                    cubeHierarchy.setVisible(Boolean.FALSE);
                    cubeDimension.getHierarchies().add(cubeHierarchy);
                }
            }
            cube.getDimensions().add(cubeDimension);
        }

        // One measure group per fact cube: a stored measure of a virtual cube names
        // the base cube it comes from, and its group takes that cube's name.
        // Calculated measures are no part of a measure group - they live in the
        // MDX script.
        Map<String, MeasureGroup> measureGroups = new LinkedHashMap<>();
        Map<MeasureGroup, List<StoredMeasure>> groupMeasures = new HashMap<>();
        Map<MeasureGroup, org.eclipse.daanse.olap.api.element.Cube> factCubes = new HashMap<>();
        Map<MeasureGroup, AmoNames> measureNames = new HashMap<>();
        Map<MeasureGroup, AmoNames> measureIds = new HashMap<>();
        AmoNames groupNames = new AmoNames();
        AmoNames groupIds = new AmoNames();
        for (Member olapMeasure : olapCube.getMeasures()) {
            if (!(olapMeasure instanceof StoredMeasure stored)) {
                continue;
            }
            org.eclipse.daanse.olap.api.element.Cube factCube = stored.getCube() != null ? stored.getCube() : olapCube;
            MeasureGroup measureGroup = measureGroups.computeIfAbsent(factCube.getUniqueName(),
                    key -> measureGroupOf(groupNames.name(factCube.getName()), groupIds.id(factCube.getUniqueName()),
                            date));
            factCubes.putIfAbsent(measureGroup, factCube);
            groupMeasures.computeIfAbsent(measureGroup, group -> new ArrayList<>()).add(stored);
            measureGroup.getMeasures().add(measureOf(stored,
                    measureNames.computeIfAbsent(measureGroup, group -> new AmoNames()),
                    measureIds.computeIfAbsent(measureGroup, group -> new AmoNames())));
        }
        for (MeasureGroup measureGroup : measureGroups.values()) {
            addDimensions(measureGroup, olapCube, factCubes.get(measureGroup), groupMeasures.get(measureGroup),
                    dimensionIds, attributeIds);
        }
        cube.getMeasureGroups().addAll(measureGroups.values());
        return cube;
    }

    private static MeasureGroup measureGroupOf(String name, String id, XMLGregorianCalendar date) {
        MeasureGroup measureGroup = ENGINE.createMeasureGroup();
        measureGroup.setName(name);
        measureGroup.setId(id);
        measureGroup.setCreatedTimestamp(date);
        measureGroup.setLastSchemaUpdate(date);
        return measureGroup;
    }

    /**
     * The dimensions of a measure group, the ones MDSCHEMA_MEASUREGROUP_DIMENSIONS
     * lists: a dimension of the cube that the fact cube joins - for a virtual cube
     * not every dimension reaches every base cube - and a measure of the group
     * varies by. Each is written as a recorded Analysis Services writes it:
     * cardinality One, and the attribute of the level the facts reach as the
     * granularity.
     */
    private static void addDimensions(MeasureGroup measureGroup, org.eclipse.daanse.olap.api.element.Cube olapCube,
            org.eclipse.daanse.olap.api.element.Cube factCube, List<StoredMeasure> measures,
            Map<String, String> dimensionIds, Map<String, Map<String, String>> attributeIds) {
        Set<String> factDimensions = new HashSet<>();
        for (var olapDimension : factCube.getDimensions()) {
            factDimensions.add(olapDimension.getUniqueName());
        }
        for (var olapDimension : olapCube.getDimensions()) {
            if (olapDimension.isMeasures() || !factDimensions.contains(olapDimension.getUniqueName())) {
                continue;
            }
            Optional<StoredMeasure> varying = measures.stream().filter(measure -> measure.varies(olapDimension))
                    .findFirst();
            if (varying.isEmpty()) {
                continue;
            }
            RegularMeasureGroupDimension dimension = ENGINE.createRegularMeasureGroupDimension();
            dimension.setCubeDimensionID(idOf(olapDimension.getUniqueName()));
            dimension.setCardinality(CardinalityEnum.ONE);
            Map<String, String> ofDimension = attributeIds.getOrDefault(
                    dimensionIds.get(olapDimension.getUniqueName()), Map.of());
            varying.get().granularityIn(olapDimension).or(() -> lowestLevelOf(olapDimension))
                    .map(level -> ofDimension.get(level.getName())).ifPresent(attributeId -> {
                        MeasureGroupAttribute granularity = ENGINE.createMeasureGroupAttribute();
                        granularity.setAttributeID(attributeId);
                        granularity.setType(MeasureGroupAttributeTypeEnum.GRANULARITY);
                        dimension.getAttributes().add(granularity);
                    });
            measureGroup.getDimensions().add(dimension);
        }
    }

    /** The lowest level of a dimension's first hierarchy: where facts that name no level reach it. */
    private static Optional<org.eclipse.daanse.olap.api.element.Level> lowestLevelOf(
            org.eclipse.daanse.olap.api.element.Dimension dimension) {
        List<? extends org.eclipse.daanse.olap.api.element.Hierarchy> hierarchies = dimension.getHierarchies();
        if (hierarchies == null || hierarchies.isEmpty() || hierarchies.getFirst().getLevels() == null
                || hierarchies.getFirst().getLevels().isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(hierarchies.getFirst().getLevels().getLast());
    }

    private static Measure measureOf(StoredMeasure olapMeasure, AmoNames names, AmoNames ids) {
        Measure measure = ENGINE.createMeasure();
        measure.setName(names.name(olapMeasure.getName()));
        measure.setId(ids.id(olapMeasure.getUniqueName()));
        setIfPresent(olapMeasure.getDescription(), measure::setDescription);
        aggregateFunctionOf(olapMeasure.getAggregateFunction()).ifPresent(measure::setAggregateFunction);
        olapMeasure.getDataType().flatMap(OtherDiscover::measureDataTypeOf).ifPresent(measure::setDataType);
        Object format = olapMeasure.getPropertyValue(StandardProperty.FORMAT_STRING.getName());
        if (format instanceof String s && !s.isEmpty()) {
            measure.setFormatString(s);
        }
        Object folder = olapMeasure.getPropertyValue(StandardProperty.DISPLAY_FOLDER.getName());
        if (folder instanceof String s && !s.isEmpty()) {
            measure.setDisplayFolder(s);
        }
        // hidden as MDSCHEMA_MEASURES reads it, by the $visible property
        if (olapMeasure.isHidden() || Boolean.FALSE
                .equals(olapMeasure.getPropertyValue(Property.StandardMemberProperty.$visible.getName()))) {
            measure.setVisible(Boolean.FALSE);
        }
        return measure;
    }

    /** No AggregateFunction for an aggregator Analysis Services has no name for, avg among them. */
    private static Optional<AggregateFunctionEnum> aggregateFunctionOf(String aggregator) {
        if (aggregator == null) {
            return Optional.empty();
        }
        return switch (aggregator.toLowerCase(Locale.ROOT)) {
        case "sum" -> Optional.of(AggregateFunctionEnum.SUM);
        case "count" -> Optional.of(AggregateFunctionEnum.COUNT);
        case "min" -> Optional.of(AggregateFunctionEnum.MIN);
        case "max" -> Optional.of(AggregateFunctionEnum.MAX);
        case "distinct-count" -> Optional.of(AggregateFunctionEnum.DISTINCT_COUNT);
        case "none" -> Optional.of(AggregateFunctionEnum.NONE);
        default -> Optional.empty();
        };
    }

    private static Optional<MeasureDataTypeEnum> measureDataTypeOf(DataTypeJdbc dataType) {
        return switch (dataType) {
        case VARCHAR -> Optional.of(MeasureDataTypeEnum.WCHAR);
        case INTEGER -> Optional.of(MeasureDataTypeEnum.INTEGER);
        case BIGINT -> Optional.of(MeasureDataTypeEnum.BIG_INT);
        case SMALLINT -> Optional.of(MeasureDataTypeEnum.SMALLINT);
        case REAL -> Optional.of(MeasureDataTypeEnum.SINGLE);
        case FLOAT, DOUBLE, NUMERIC, DECIMAL -> Optional.of(MeasureDataTypeEnum.DOUBLE);
        case BOOLEAN -> Optional.of(MeasureDataTypeEnum.BOOL);
        case DATE, TIMESTAMP -> Optional.of(MeasureDataTypeEnum.DATE);
        default -> Optional.empty();
        };
    }


    /** The characters AMO refuses, left out of every ID. */
    private static String idOf(String value) {
        return DdlIds.of(value);
    }

    private static void setIfPresent(String value, Consumer<String> setter) {
        if (value != null && !value.isEmpty()) {
            setter.accept(value);
        }
    }

    private static EObject metadataRow(String document) {
        DiscoverXmlMetadataRow row = SERVER.createDiscoverXmlMetadataRow();
        row.setMetaData(document);
        return row;
    }

    /** The engine model's DDL, serialized into its own namespace. */
    private static String engineDocument(EObject object, String elementName) {
        try {
            StringWriter out = new StringWriter();
            XMLStreamWriter writer = HardenedXml.output().createXMLStreamWriter(out);
            new EcoreXmlWriter(XmlaNamespaces.ENGINE).write(writer, object, elementName);
            writer.flush();
            writer.close();
            return out.toString();
        } catch (XMLStreamException e) {
            throw new IllegalStateException("the engine definition did not serialize", e);
        }
    }

    private XMLGregorianCalendar servedSince(Catalog catalog) {
        return timestamp(CatalogTimestamps.of(contexts, catalog.getName()));
    }

    private static XMLGregorianCalendar timestamp(LocalDateTime utc) {
        try {
            return DatatypeFactory.newInstance()
                    .newXMLGregorianCalendar(utc.format(FORMATTER));
        } catch (DatatypeConfigurationException e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * The CSDL versions the emitters produce, by the {@code <integer>.<integer>}
     * text a client asks with. [MS-SSAS] 3.1.4.2.2.1.3.61.2 fixes only the shape of
     * the value, not a vocabulary, so what is listed here is what this server can
     * actually emit rather than what the specification enumerates.
     */
    private static final Map<String, CsdlVersion> CSDL_VERSIONS = Map.of("1.1", CsdlVersion.V1_1,
            "2.0", CsdlVersion.V2_0,
            // 2.5 is not in [MS-CSDLBI], which stops at 2.0, but it is what a client
            // asks for before establishing a live connection, and a recorded Analysis
            // Services answers it with a document. Served by the 2.0 emitter, the
            // closest this server has - an approximation, and where to look if a 2.5
            // document turns out to differ in a way that matters.
            "2.5", CsdlVersion.V2_0);

    private static final CsdlVersion CSDL_DEFAULT = CsdlVersion.V2_0;

    /**
     * DISCOVER_CSDL_METADATA: the catalog as an Edmx document, one row holding the
     * whole of it. The emitters were ported from the bridge's
     * {@code discover/csdl/dimensional} intact; an unnamed catalog falls back to
     * the first one, exactly like DISCOVER_XML_METADATA above.
     * <p>
     * The document describes one cube: the one PERSPECTIVE_NAME names, else the one
     * the {@code Cube} property names, else the catalog's only cube. A catalog of
     * several cubes asked without either is refused as Analysis Services refuses it.
     * <p>
     * The VERSION restriction is honoured: an unsupported version is refused the way
     * Analysis Services refuses it (error {@code 0xC114022F}), never silently
     * answered with a different one.
     */
    public List<EObject> csdlMetaData(RestrictionValues restrictions, XmlaRequest caller) {
        Optional<String> catalogName = restrictions.value("CATALOG_NAME");
        if (catalogName.isEmpty()) {
            catalogName = restrictions.catalogProperty();
        }
        Optional<String> perspectiveName = restrictions.value("PERSPECTIVE_NAME");
        CsdlVersion version = csdlVersion(restrictions.value("VERSION"));

        Catalog catalog = null;
        if (catalogName.isPresent()) {
            Optional<Catalog> found = contexts.tryGetFirstByName(catalogName.get(), caller);
            if (found.isPresent()) {
                catalog = found.get();
            }
        } else {
            List<Catalog> catalogs = contexts.get(caller);
            if (catalogs != null && !catalogs.isEmpty()) {
                catalog = catalogs.get(0);
            }
        }
        if (catalog == null) {
            return List.of();
        }

        Connection connection = contexts.getConnection(caller,
                catalog.getName());
        CatalogReader reader = connection.getCatalogReader();
        String cubeName = perspectiveName.or(() -> cubeProperty(restrictions)).or(() -> onlyCube(reader))
                .orElseThrow(OtherDiscover::noCubeNamed);

        // The DAX statements that follow name the catalog but not the cube.
        contexts.rememberCube(caller, catalogName.orElse(catalog.getName()), cubeName);

        LocalePolicy localePolicy = new LocalePolicy.ServerDefault(Locale.getDefault());
        // the context of the catalog is set to one view, which every client is shown
        CsdlRequest csdlRequest = new CsdlRequest(version, Optional.of(cubeName), localePolicy,
                connection.getContext().getConfig().tableView());
        DiscoverCsdlMetadataRow row = SERVER.createDiscoverCsdlMetadataRow();
        row.setMetaData(CsdlDocuments.asString(new CsdlEmitterImpl().emit(reader, csdlRequest)));
        return List.of((EObject) row);
    }

    /** The {@code Cube} property: Power BI sends it beside PERSPECTIVE_NAME, a connection string names it. */
    private static Optional<String> cubeProperty(RestrictionValues restrictions) {
        PropertyList properties = restrictions.properties();
        if (properties == null || properties.getCube() == null || properties.getCube().isBlank()) {
            return Optional.empty();
        }
        return Optional.of(properties.getCube());
    }

    /**
     * The catalog's cube where it has exactly one. DAX Studio names a cube only when it is a perspective, so a
     * catalog of one cube is asked for without a name, and Analysis Services answers it with that cube.
     */
    private static Optional<String> onlyCube(CatalogReader reader) {
        List<String> names = reader.getCubes().stream().map(cube -> cube.getName()).toList();
        return names.size() == 1 ? Optional.of(names.get(0)) : Optional.empty();
    }

    /** Analysis Services' number for a CSDL request that names no cube in a database of several. */
    private static final long MORE_THAN_ONE_CUBE = 0xC1140231L;

    private static XmlaRefusedException noCubeNamed() {
        return new XmlaRefusedException(XmlaRefusedException.Side.CLIENT, MORE_THAN_ONE_CUBE,
                "Errors in the metadata manager. The database contains more than one cube. You must specify a "
                        + "specific cube or perspective name.");
    }

    /**
     * @throws IllegalArgumentException if the value is malformed or names a version
     *                                  this server cannot emit — better a refusal
     *                                  the client can read than a document in a
     *                                  version it did not ask for
     */
    private static CsdlVersion csdlVersion(Optional<String> requested) {
        if (requested.isEmpty()) {
            return CSDL_DEFAULT;
        }
        String asked = requested.get().trim();
        if (!asked.matches("\\d+\\.\\d+")) {
            throw new IllegalArgumentException(
                    "the VERSION restriction must be of the format <integer>.<integer>, not '" + asked + "'");
        }
        CsdlVersion known = CSDL_VERSIONS.get(asked);
        if (known == null) {
            throw new IllegalArgumentException("CSDL version " + asked + " is not supported; this server emits "
                    + new TreeSet<>(CSDL_VERSIONS.keySet()));
        }
        return known;
    }

}
