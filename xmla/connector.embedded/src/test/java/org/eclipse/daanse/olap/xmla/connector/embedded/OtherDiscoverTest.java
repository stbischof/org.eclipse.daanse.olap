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
package org.eclipse.daanse.olap.xmla.connector.embedded;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.StringReader;
import java.security.Principal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

import javax.xml.parsers.DocumentBuilderFactory;

import org.eclipse.daanse.olap.api.Context;
import org.eclipse.daanse.olap.api.catalog.CatalogReader;
import org.eclipse.daanse.olap.api.connection.Connection;
import org.eclipse.daanse.olap.api.element.Catalog;
import org.eclipse.daanse.olap.api.element.Cube;
import org.eclipse.daanse.olap.api.element.Dimension;
import org.eclipse.daanse.olap.api.element.Hierarchy;
import org.eclipse.daanse.olap.api.element.Level;
import org.eclipse.daanse.olap.api.element.StoredMeasure;
import org.eclipse.daanse.olap.common.MapContextConfig;
import org.eclipse.daanse.olap.xmla.connector.ContextListSupplyer;
import org.eclipse.daanse.xmla.api.RowsetProvider;
import org.eclipse.daanse.xmla.api.RowsetScope;
import org.eclipse.daanse.xmla.api.XmlaRequest;
import org.eclipse.daanse.xmla.model.io.RowsetCatalog;
import org.eclipse.daanse.xmla.model.rowset.core.DiscoverDatasourcesRow;
import org.eclipse.daanse.xmla.model.rowset.core.DiscoverKeywordsRow;
import org.eclipse.daanse.xmla.model.rowset.core.DiscoverLiteralsRow;
import org.eclipse.daanse.xmla.model.rowset.core.DiscoverPropertiesRow;
import org.eclipse.emf.ecore.EObject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentMatchers;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;
import org.xml.sax.InputSource;

/**
 * The bridge's {@code OtherDiscoverServiceTest}, ported onto the connector's
 * EMF rows.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class OtherDiscoverTest {

    @Mock
    private Context<?> context1;
    @Mock
    private Context<?> context2;
    @Mock
    private ContextListSupplyer contexts;

    @Mock
    private Catalog catalog;   // the existing test mocks context1, context2 and contexts only

    @Mock
    private Connection connection;

    @Mock
    private CatalogReader callerReader;

    @Mock
    private Cube cube;

    private final XmlaRequest anonymous = XmlaRequest.anonymous();

    @BeforeEach
    void setup() {
    }

    /**
     * One rowset through its provider - the whiteboard's dispatch, minus OSGi: the
     * provider for this request type, called with the scope the connector would
     * have built.
     */
    private List<EObject> discover(String requestType, Map<String, String> restrictions) {
        RowsetProvider<ContextListSupplyer> provider = Providers.of(requestType);
        return provider.rows(
                RowsetScope.of(Requests.discover(requestType, restrictions), anonymous, contexts, Providers.served()));
    }

    /** The same, with the connection's current database stated as a property. */
    private List<EObject> discover(String requestType, Map<String, String> restrictions, String catalog) {
        RowsetProvider<ContextListSupplyer> provider = Providers.of(requestType);
        return provider.rows(RowsetScope.of(Requests.discover(requestType, restrictions, catalog), anonymous, contexts,
                Providers.served()));
    }

    /** A caller who holds roles, the way CatalogScopeTest builds one. */
    private static XmlaRequest named(String user, Set<String> roles) {
        Principal principal = () -> user;
        return new XmlaRequest(principal, roles, Map.of(), "http://localhost/xmla", "127.0.0.1");
    }

    private List<EObject> discover(String requestType, Map<String, String> restrictions, XmlaRequest caller) {
        RowsetProvider<ContextListSupplyer> provider = Providers.of(requestType);
        return provider.rows(
                RowsetScope.of(Requests.discover(requestType, restrictions), caller, contexts, Providers.served()));
    }

    
    @Test
    void dataSources() {
        when(contexts.getContexts()).thenReturn(List.of(context1, context2));
        when(context1.getName()).thenReturn("foo");
        when(context1.getDescription()).thenReturn(Optional.of("fooDescription"));
        when(context2.getName()).thenReturn("bar");
        when(context2.getDescription()).thenReturn(Optional.empty());

        List<EObject> rows = discover("DISCOVER_DATASOURCES", Map.of());
        assertThat(rows).hasSize(2);
        DiscoverDatasourcesRow row = (DiscoverDatasourcesRow) rows.get(0);
        assertThat(row.getDataSourceName()).isEqualTo("DataSource of foo");
        assertThat(row.getDataSourceDescription()).isEqualTo("fooDescription");
        assertThat(row.getProviderName()).isEqualTo("Daanse");
        assertThat(row.getProviderType()).containsExactly("MDP");
        assertThat(row.getAuthenticationMode()).isEqualTo("Unauthenticated");
        // Carries a value, and empty is not one. Over HTTP this rowset is the second
        // round trip of every connection, and a client refuses the connection over it.
        assertThat(row.getDataSourceInfo()).isNotNull().isNotEmpty();
    }

    @Test
    void keywordsComeFromTheFirstContext() {
        when(contexts.getContexts()).thenReturn(List.of(context1, context2));
        when(context1.getKeywordList()).thenReturn(List.of("SELECT", "FROM"));

        List<EObject> rows = discover("DISCOVER_KEYWORDS", Map.of());
        assertThat(rows).extracting(row -> ((DiscoverKeywordsRow) row).getKeyword()).containsExactly("SELECT", "FROM");
    }

    @Test
    void literalsCarryTheDbliteralPrefix() {
        List<EObject> rows = discover("DISCOVER_LITERALS", Map.of());
        assertThat(rows).isNotEmpty();
        assertThat(rows)
                .allSatisfy(row -> assertThat(((DiscoverLiteralsRow) row).getLiteralName()).startsWith("DBLITERAL_"));
    }

    @Test
    void enumeratorsAreServed() {
        assertThat(discover("DISCOVER_ENUMERATORS", Map.of())).isNotEmpty();
    }

    @Test
    void propertiesAnswerTheCatalogWithTheCurrentOne() {
        when(contexts.getContexts()).thenReturn(List.of(context1));
        when(context1.getName()).thenReturn("foo");

        List<EObject> rows = discover("DISCOVER_PROPERTIES", Map.of("PropertyName", "Catalog"));
        assertThat(rows).hasSize(1);
        DiscoverPropertiesRow row = (DiscoverPropertiesRow) rows.get(0);
        assertThat(row.getPropertyName()).isEqualTo("Catalog");
        assertThat(row.getValue()).isEqualTo("foo");
    }

    @Test
    void theCurrentCatalogIsTheFirstTheCallerMayOpen() {
        when(contexts.getContexts()).thenReturn(List.of(context1, context2));
        when(context1.getName()).thenReturn("Wardens");
        when(context1.getAccessRoles()).thenReturn(List.of("Warden"));
        when(context2.getName()).thenReturn("Visitors");
        when(context2.getAccessRoles()).thenReturn(List.of());

        List<EObject> rows = discover("DISCOVER_PROPERTIES", Map.of("PropertyName", "Catalog"),
                named("ranger", Set.of("Visitor")));

        assertThat(((DiscoverPropertiesRow) rows.get(0)).getValue())
                .as("the catalog the schema rowsets answer for when a request names none").isEqualTo("Visitors");
    }

    /**
     * DISCOVER_XML_METADATA answers the engine model's DDL, serialized into the
     * engine namespace rather than the rowset one.
     */
    @Test
    void theServerDefinitionIsTheEngineModelsInItsNamespace() {
        Catalog catalog = Mockito
                .mock(Catalog.class);
        when(catalog.getName()).thenReturn("FoodMart");
        when(contexts.get(ArgumentMatchers.any(XmlaRequest.class)))
                .thenReturn(List.of(catalog));

        List<EObject> rows = discover("DISCOVER_XML_METADATA", Map.of());
        assertThat(rows).hasSize(1);
        String document = (String) rows.get(0).eGet(rows.get(0).eClass().getEStructuralFeature("metaData"));
        assertThat(document).contains("xmlns=\"http://schemas.microsoft.com/analysisservices/2003/engine\"")
                .contains("<Name>FoodMart</Name>").contains("<Version>13.0.4001.0</Version>")
                .contains("<Edition>Enterprise64</Edition>").contains("<EditionID>1804890536</EditionID>")
                .contains("<Databases>");
    }

    /**
     * A DatabaseID restriction selects that Database as the root, the way SSMS
     * asks.
     */
    @Test
    void aDatabaseIdMakesTheDatabaseTheRoot() {
        Catalog catalog = Mockito
                .mock(Catalog.class);
        when(catalog.getName()).thenReturn("FoodMart");
        when(contexts.tryGetFirstByName(ArgumentMatchers.eq("FoodMart"),
                ArgumentMatchers.any(XmlaRequest.class)))
                .thenReturn(Optional.of(catalog));

        List<EObject> rows = discover("DISCOVER_XML_METADATA", Map.of("DatabaseID", "FoodMart"));
        String document = (String) rows.get(0).eGet(rows.get(0).eClass().getEStructuralFeature("metaData"));
        assertThat(document).startsWith("<Database").doesNotContain("<Server");
    }

    /**
     * ReferenceOnly still carries the contained objects - only ObjectProperties
     * does not.
     * <p>
     * [MS-SSAS] on the four values: ReferenceOnly "returns only the
     * name/ID/timestamp/state ... for the requested objects <em>and all descendant
     * major objects recursively</em>"; ObjectProperties "expands the requested
     * object <em>with no references to contained objects</em>". ReferenceOnly is
     * the form a client asks with, so getting this the wrong way round leaves it
     * with a Server and no databases in it.
     */
    @Test
    void referenceOnlyStillCarriesTheDatabases() {
        Catalog catalog = Mockito
                .mock(Catalog.class);
        when(catalog.getName()).thenReturn("FoodMart");
        when(contexts.get(ArgumentMatchers.any(XmlaRequest.class)))
                .thenReturn(List.of(catalog));

        String document = documentOf(discover("DISCOVER_XML_METADATA", Map.of("ObjectExpansion", "ReferenceOnly")));
        assertThat(document).contains("<Server").contains("<Databases>").contains("<Name>FoodMart</Name>");
    }

    /** ObjectProperties is the one expansion that keeps them out. */
    @Test
    void objectPropertiesCarriesNoDatabases() {
        Catalog catalog = Mockito
                .mock(Catalog.class);
        when(catalog.getName()).thenReturn("FoodMart");
        when(contexts.get(ArgumentMatchers.any(XmlaRequest.class)))
                .thenReturn(List.of(catalog));

        String document = documentOf(discover("DISCOVER_XML_METADATA", Map.of("ObjectExpansion", "ObjectProperties")));
        assertThat(document).contains("<Server").doesNotContain("<Databases>");
    }

    /**
     * The connection's Catalog does not pick the object - only a restriction does.
     * <p>
     * [MS-SSAS] lists this rowset's additional restrictions by name - DatabaseID,
     * CubeID, DimensionID and the rest - and Catalog is not among them: it says
     * which database the session is on, not which object is being asked for. Every
     * request a connected client sends carries Catalog, so reading it here answers
     * all of them with a Database as the root and never the Server element AMO
     * reads the version and compatibility level from.
     */
    @Test
    void theCatalogPropertyDoesNotMakeTheDatabaseTheRoot() {
        Catalog catalog = Mockito
                .mock(Catalog.class);
        when(catalog.getName()).thenReturn("FoodMart");
        when(contexts.get(ArgumentMatchers.any(XmlaRequest.class)))
                .thenReturn(List.of(catalog));

        String document = documentOf(
                discover("DISCOVER_XML_METADATA", Map.of("ObjectExpansion", "ReferenceOnly"), "FoodMart"));

        assertThat(document).as("the Server element is what a client comes here for").contains("<Server")
                .doesNotStartWith("<Database ").doesNotStartWith("<Database>");
    }

    private static String documentOf(List<EObject> rows) {
        assertThat(rows).hasSize(1);
        return (String) rows.get(0).eGet(rows.get(0).eClass().getEStructuralFeature("metaData"));
    }

    /** ExpandObject on the Server: each database by name, ID, timestamps and state, nothing inside it. */
    @Test
    void expandObjectListsEachDatabaseAsAReference() {
        Catalog pegel = pegelCatalog();
        when(contexts.get(any(XmlaRequest.class))).thenReturn(List.of(pegel));

        String document = documentOf(discover("DISCOVER_XML_METADATA", Map.of("ObjectExpansion", "ExpandObject")));

        assertThat(document).contains("<Server").contains("<Name>Pegel Saale + Unstrut</Name>")
                .contains("<State>Processed</State>").doesNotContain("<Cubes>").doesNotContain("<Dimensions>");
    }

    /** ExpandObject on a Database: its cubes and dimensions by name, ID and timestamps only. */
    @Test
    void expandObjectOnADatabaseNamesWhatItContains() {
        Catalog pegel = pegelCatalog();
        when(contexts.tryGetFirstByName(eq("Pegel Saale + Unstrut"), any(XmlaRequest.class)))
                .thenReturn(Optional.of(pegel));

        String document = documentOf(discover("DISCOVER_XML_METADATA",
                Map.of("DatabaseID", "Pegel Saale + Unstrut", "ObjectExpansion", "ExpandObject")));

        assertThat(document).startsWith("<Database").contains("<Name>Pegel _Saale_</Name>")
                .contains("<Name>Messstelle</Name>").doesNotContain("<MeasureGroups>")
                .doesNotContain("<Hierarchies>");
    }

    /**
     * Without an ObjectExpansion the Server comes expanded to the bottom, as a
     * recorded Analysis Services 17 answers it.
     */
    @Test
    void withoutAnExpansionTheServerIsExpandedToTheBottom() {
        Catalog pegel = pegelCatalog();
        when(contexts.get(any(XmlaRequest.class))).thenReturn(List.of(pegel));

        String document = documentOf(discover("DISCOVER_XML_METADATA", Map.of()));

        assertThat(document).contains("<Databases>").contains("<MeasureGroups>").contains("<Hierarchies>");
    }

    /**
     * Every Name and ID below the database passes the checks AMO runs while it
     * reads them; the database keeps its own name, which a client connects with.
     */
    @Test
    void everyNameBelowTheDatabaseIsOneAmoAccepts() throws Exception {
        Catalog pegel = pegelCatalog();
        when(contexts.tryGetFirstByName(eq("Pegel Saale + Unstrut"), any(XmlaRequest.class)))
                .thenReturn(Optional.of(pegel));

        String document = documentOf(discover("DISCOVER_XML_METADATA",
                Map.of("DatabaseID", "Pegel Saale + Unstrut", "ObjectExpansion", "ExpandFull")));

        assertThat(amoRefusals(document)).as("what AMO would refuse").isEmpty();
        assertThat(document).contains("<Name>Pegel Saale + Unstrut</Name>").contains("<Name>Anteil 0_25</Name>")
                .contains("<Name>Anteil 0_25 2</Name>").contains("<Name>Messstelle _Fluss_</Name>")
                .contains("<Name>Ort_Station</Name>");
    }

    /**
     * A database dimension has one ID in every answer: AMO joins what it read from
     * the Server and what it read from the Database by it.
     */
    @Test
    void aDatabaseDimensionHasTheSameIdInEveryAnswer() {
        Catalog pegel = pegelCatalog();
        when(contexts.get(any(XmlaRequest.class))).thenReturn(List.of(pegel));
        when(contexts.tryGetFirstByName(eq("Pegel Saale + Unstrut"), any(XmlaRequest.class)))
                .thenReturn(Optional.of(pegel));
        Map<String, String> database = Map.of("DatabaseID", "Pegel Saale + Unstrut", "ObjectExpansion", "ExpandFull");

        String first = documentOf(discover("DISCOVER_XML_METADATA", database));
        String second = documentOf(discover("DISCOVER_XML_METADATA", database));
        String server = documentOf(discover("DISCOVER_XML_METADATA", Map.of("ObjectExpansion", "ExpandFull")));

        for (String document : List.of(first, second, server)) {
            assertThat(document).contains("<Dimension><Name>Messstelle</Name><ID>Messstelle</ID>")
                    .contains("<DimensionID>Messstelle</DimensionID>");
        }
    }

    /** A measure MDSCHEMA_MEASURES reads as hidden is a hidden one in the DDL too. */
    @Test
    void aHiddenMeasureIsHiddenInTheDefinition() {
        Catalog pegel = pegelCatalog();
        Cube pegelCube = pegel.getCubes().getFirst();
        StoredMeasure counted = measure("Anzahl Messungen", pegelCube);
        when(counted.getPropertyValue("$visible")).thenReturn(Boolean.FALSE);
        when(pegelCube.getMeasures()).thenReturn(List.of(counted));
        when(contexts.tryGetFirstByName(eq("Pegel Saale + Unstrut"), any(XmlaRequest.class)))
                .thenReturn(Optional.of(pegel));

        String document = documentOf(discover("DISCOVER_XML_METADATA",
                Map.of("DatabaseID", "Pegel Saale + Unstrut", "ObjectExpansion", "ExpandFull")));

        int start = document.indexOf("<Measure><Name>Anzahl Messungen</Name>");
        assertThat(start).as("the measure is in the definition").isNotNegative();
        assertThat(document.substring(start, document.indexOf("</Measure>", start)))
                .contains("<Visible>false</Visible>");
    }

    /**
     * The mode is not told: for a server of the mode Multidimensional DAX Studio
     * replaces its connections and leaves the one for queries closed.
     */
    @Test
    void noDescriptionOfTheServerNamesItsMode() throws Exception {
        Catalog pegel = pegelCatalog();
        when(contexts.get(any(XmlaRequest.class))).thenReturn(List.of(pegel));

        for (String expansion : List.of("ReferenceOnly", "ObjectProperties", "ExpandObject", "ExpandFull")) {
            assertThat(documentOf(discover("DISCOVER_XML_METADATA", Map.of("ObjectExpansion", expansion))))
                    .as(expansion).contains("<Version>13.0.4001.0</Version>").doesNotContain("ServerMode");
        }
    }

    /**
     * ReferenceOnly on the Server: [MS-SSAS] gives "the name/ID/timestamp/state
     * ... for the requested objects and all descendant major objects
     * recursively" - the databases, their dimensions and cubes, and the measure
     * groups of the cubes, each with its state, and nothing a major object only
     * contains.
     */
    @Test
    void referenceOnlyNamesEveryMajorObjectWithItsState() throws Exception {
        Catalog pegel = pegelCatalog();
        when(contexts.get(any(XmlaRequest.class))).thenReturn(List.of(pegel));

        String document = documentOf(discover("DISCOVER_XML_METADATA", Map.of("ObjectExpansion", "ReferenceOnly")));

        assertThat(document).as("the Server with the version AMO and Power BI read").startsWith("<Server")
                .contains("<Version>13.0.4001.0</Version>").contains("<Edition>Enterprise64</Edition>")
                .contains("<EditionID>1804890536</EditionID>");
        assertThat(referenceOnlyExcess(document)).as("what a reference holds beyond name, ID, timestamps and state")
                .isEmpty();
        assertThat(majorObjects(document)).containsExactly("Database Pegel Saale + Unstrut", "Dimension Messstelle",
                "Cube Pegel _Saale_", "MeasureGroup Pegel _Saale_");
    }

    /** The times of a database are since when its catalog is served, not the time of the answer. */
    @Test
    void theTimesOfADatabaseAreSinceWhenItIsServed() throws Exception {
        Catalog pegel = pegelCatalog();
        when(contexts.get(any(XmlaRequest.class))).thenReturn(List.of(pegel));
        when(contexts.getContext("Pegel Saale + Unstrut")).thenReturn(Optional.of(context1));
        when(context1.getServedSince()).thenReturn(Optional.of(Instant.parse("2026-03-04T05:06:07.890Z")));

        String document = documentOf(discover("DISCOVER_XML_METADATA", Map.of("ObjectExpansion", "ReferenceOnly")));

        String databases = document.substring(document.indexOf("<Databases>"), document.indexOf("</Databases>"));
        assertThat(Pattern.compile("<(?:CreatedTimestamp|LastSchemaUpdate|LastProcessed)>([^<]*)").matcher(databases)
                .results().map(found -> found.group(1)).distinct()).containsExactly("2026-03-04T05:06:07");
    }

    /** ReferenceOnly on a Database, the request AMO refreshes its state and last processing with. */
    @Test
    void referenceOnlyOnADatabaseNamesWhatItContainsWithItsState() throws Exception {
        Catalog pegel = pegelCatalog();
        when(contexts.tryGetFirstByName(eq("Pegel Saale + Unstrut"), any(XmlaRequest.class)))
                .thenReturn(Optional.of(pegel));

        String document = documentOf(discover("DISCOVER_XML_METADATA",
                Map.of("DatabaseID", "Pegel Saale + Unstrut", "ObjectExpansion", "ReferenceOnly")));

        assertThat(document).startsWith("<Database");
        assertThat(referenceOnlyExcess(document)).isEmpty();
        assertThat(majorObjects(document)).containsExactly("Database Pegel Saale + Unstrut", "Dimension Messstelle",
                "Cube Pegel _Saale_", "MeasureGroup Pegel _Saale_");
    }

    private static final Set<String> MAJOR_OBJECTS = Set.of("Database", "Dimension", "Cube", "MeasureGroup");

    private static final Set<String> REFERENCE_FIELDS = Set.of("Name", "ID", "CreatedTimestamp", "LastSchemaUpdate",
            "LastProcessed", "State", "Databases", "Dimensions", "Cubes", "MeasureGroups");

    /** Every child of a major object that is no part of a reference, and every major object without a state. */
    private static List<String> referenceOnlyExcess(String document) throws Exception {
        List<String> excess = new ArrayList<>();
        for (Element object : majorObjectElements(document)) {
            for (Element child : children(object)) {
                if (!REFERENCE_FIELDS.contains(child.getLocalName())) {
                    excess.add(object.getLocalName() + " holds " + child.getLocalName());
                }
            }
            if (!"Processed".equals(childText(object, "State"))) {
                excess.add(object.getLocalName() + " " + childText(object, "Name") + " has no state");
            }
        }
        return excess;
    }

    private static List<String> majorObjects(String document) throws Exception {
        return majorObjectElements(document).stream()
                .map(object -> object.getLocalName() + " " + childText(object, "Name")).toList();
    }

    private static List<Element> majorObjectElements(String document) throws Exception {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(true);
        Element root = factory.newDocumentBuilder().parse(new InputSource(new StringReader(document)))
                .getDocumentElement();
        List<Element> objects = new ArrayList<>();
        collectMajorObjects(root, objects);
        return objects;
    }

    private static void collectMajorObjects(Element element, List<Element> objects) {
        if (MAJOR_OBJECTS.contains(element.getLocalName())) {
            objects.add(element);
        }
        for (Element child : children(element)) {
            collectMajorObjects(child, objects);
        }
    }

    /**
     * A measure group names the cube dimensions it relates to, as a recorded
     * Analysis Services writes them: {@code <Dimension
     * xsi:type="RegularMeasureGroupDimension">} with the cube dimension, the
     * cardinality One and the attribute of the level the facts reach as the
     * granularity. Without them SSMS shows no dimension usage.
     */
    @Test
    void aMeasureGroupNamesItsDimensionsAndTheirGranularity() throws Exception {
        Catalog pegel = pegelCatalog();
        when(contexts.tryGetFirstByName(eq("Pegel Saale + Unstrut"), any(XmlaRequest.class)))
                .thenReturn(Optional.of(pegel));

        Element database = parsed(documentOf(discover("DISCOVER_XML_METADATA",
                Map.of("DatabaseID", "Pegel Saale + Unstrut", "ObjectExpansion", "ExpandFull"))));

        Element messstelle = descendants(database, "Dimension").getFirst();
        Element cube = descendants(database, "Cube").getFirst();
        Element cubeDimension = descendants(cube, "Dimension").getFirst();
        Element group = descendants(cube, "MeasureGroup").getFirst();
        List<Element> groupDimensions = descendants(group, "Dimension");
        assertThat(groupDimensions).hasSize(1);
        Element dimension = groupDimensions.getFirst();
        assertThat(dimension.getAttributeNS("http://www.w3.org/2001/XMLSchema-instance", "type"))
                .isEqualTo("RegularMeasureGroupDimension");
        assertThat(childText(dimension, "CubeDimensionID")).isEqualTo(childText(cubeDimension, "ID"));
        assertThat(childText(dimension, "Cardinality")).isEqualTo("One");
        Element granularity = descendants(dimension, "Attribute").getFirst();
        assertThat(childText(granularity, "Type")).isEqualTo("Granularity");
        // the lowest level of the hierarchy, the level a measure that names none reaches
        Element station = descendants(messstelle, "Attribute").stream()
                .filter(attribute -> "Ort_Station".equals(childText(attribute, "Name"))).findFirst().orElseThrow();
        assertThat(childText(granularity, "AttributeID")).isEqualTo(childText(station, "ID"));
    }

    private static Element parsed(String document) throws Exception {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(true);
        return factory.newDocumentBuilder().parse(new InputSource(new StringReader(document))).getDocumentElement();
    }

    private static List<Element> descendants(Element element, String localName) {
        List<Element> found = new ArrayList<>();
        NodeList nodes = element.getElementsByTagNameNS("*", localName);
        for (int i = 0; i < nodes.getLength(); i++) {
            found.add((Element) nodes.item(i));
        }
        return found;
    }

    /**
     * A catalog of river gauges on the Saale and the Unstrut, its names full of
     * the characters AMO refuses: one cube, one dimension with one hierarchy of
     * two levels, and two measures whose names differ only in those characters.
     */
    private static Catalog pegelCatalog() {
        Level fluss = Mockito.mock(Level.class);
        when(fluss.getName()).thenReturn("Fluss");
        when(fluss.getUniqueName()).thenReturn("[Messstelle].[Messstelle (Fluss)].[Fluss]");
        Level station = Mockito.mock(Level.class);
        when(station.getName()).thenReturn("Ort/Station");
        when(station.getUniqueName()).thenReturn("[Messstelle].[Messstelle (Fluss)].[Ort/Station]");
        Hierarchy hierarchy = Mockito.mock(Hierarchy.class);
        when(hierarchy.getName()).thenReturn("Messstelle (Fluss)");
        when(hierarchy.getUniqueName()).thenReturn("[Messstelle].[Messstelle (Fluss)]");
        Mockito.doReturn(List.of(fluss, station)).when(hierarchy).getLevels();
        when(hierarchy.isVisible()).thenReturn(true);
        Dimension dimension = Mockito.mock(Dimension.class);
        when(dimension.getName()).thenReturn("Messstelle");
        when(dimension.getUniqueName()).thenReturn("[Messstelle]");
        Mockito.doReturn(List.of(hierarchy)).when(dimension).getHierarchies();
        when(dimension.isVisible()).thenReturn(true);

        Cube pegelCube = Mockito.mock(Cube.class);
        when(pegelCube.getName()).thenReturn("Pegel (Saale)");
        when(pegelCube.getUniqueName()).thenReturn("[Pegel (Saale)]");
        when(pegelCube.isVisible()).thenReturn(true);
        Mockito.doReturn(List.of(dimension)).when(pegelCube).getDimensions();
        StoredMeasure point = measure("Anteil 0.25", pegelCube);
        StoredMeasure comma = measure("Anteil 0,25", pegelCube);
        when(pegelCube.getMeasures()).thenReturn(List.of(point, comma));

        Catalog pegel = Mockito.mock(Catalog.class);
        when(pegel.getName()).thenReturn("Pegel Saale + Unstrut");
        when(pegel.getCubes()).thenReturn(List.of(pegelCube));
        return pegel;
    }

    private static StoredMeasure measure(String name, Cube cube) {
        StoredMeasure measure = Mockito.mock(StoredMeasure.class);
        when(measure.getName()).thenReturn(name);
        when(measure.getUniqueName()).thenReturn("[Measures].[" + name + "]");
        when(measure.getCube()).thenReturn(cube);
        when(measure.getAggregateFunction()).thenReturn("sum");
        when(measure.varies(any())).thenReturn(true);
        return measure;
    }

    /** The characters AMO refuses in a Name or ID below a database. */
    private static final Pattern AMO_REFUSED = Pattern.compile("[.,;'`:/\\\\*|?\"&%$!+=()\\[\\]{}<>]");

    /**
     * What AMO would refuse while reading the document: a Name or ID below the
     * root with a refused character or over 100 characters, and a Name or ID
     * twice in one collection. Attributes and hierarchies of a dimension count as
     * one collection.
     */
    private static List<String> amoRefusals(String document) throws Exception {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(true);
        Element root = factory.newDocumentBuilder().parse(new InputSource(new StringReader(document)))
                .getDocumentElement();
        List<String> refusals = new ArrayList<>();
        check(root, true, refusals);
        return refusals;
    }

    private static void check(Element element, boolean root, List<String> refusals) {
        if (!root) {
            for (String field : List.of("Name", "ID")) {
                String value = childText(element, field);
                if (value != null && (AMO_REFUSED.matcher(value).find() || value.length() > 100)) {
                    refusals.add(element.getLocalName() + " " + field + " '" + value + "'");
                }
            }
        }
        Set<String> names = new HashSet<>();
        Set<String> ids = new HashSet<>();
        for (Element child : children(element)) {
            unique(child, "Name", names, element, refusals);
            unique(child, "ID", ids, element, refusals);
            check(child, false, refusals);
        }
        if ("Dimension".equals(element.getLocalName())) {
            Set<String> shared = new HashSet<>();
            for (Element collection : children(element)) {
                if ("Attributes".equals(collection.getLocalName()) || "Hierarchies".equals(collection.getLocalName())) {
                    for (Element member : children(collection)) {
                        unique(member, "Name", shared, element, refusals);
                    }
                }
            }
        }
    }

    private static void unique(Element object, String field, Set<String> seen, Element collection,
            List<String> refusals) {
        String value = childText(object, field);
        if (value != null && !seen.add(value.toLowerCase(Locale.ROOT))) {
            refusals.add(field + " twice in " + collection.getLocalName() + ": '" + value + "'");
        }
    }

    private static String childText(Element element, String localName) {
        for (Element child : children(element)) {
            if (localName.equals(child.getLocalName())) {
                return child.getTextContent();
            }
        }
        return null;
    }

    private static List<Element> children(Element element) {
        List<Element> children = new ArrayList<>();
        NodeList nodes = element.getChildNodes();
        for (int i = 0; i < nodes.getLength(); i++) {
            if (nodes.item(i) instanceof Element child) {
                children.add(child);
            }
        }
        return children;
    }

    @Test
    void theSelfDescriptionNamesExactlyTheRegisteredRowsets() {
        List<EObject> rows = discover("DISCOVER_SCHEMA_ROWSETS", Map.of());

        // Generated from the whiteboard's registrations, not from the model's full
        // list:
        // what the server announces is what it can be asked.
        assertThat(rows).hasSize(Providers.served().size());
        assertThat(rows).extracting(row -> row.eGet(row.eClass().getEStructuralFeature("schemaName")))
                .containsExactlyInAnyOrderElementsOf(Providers.served());
    }

    @Test
    void theSelfDescriptionCarriesTheModelsRestrictionsAndMask() {
        List<EObject> rows = discover("DISCOVER_SCHEMA_ROWSETS", Map.of("SchemaName", "MDSCHEMA_MEMBERS"));

        assertThat(rows).hasSize(1);
        EObject row = rows.get(0);
        assertThat(row.eGet(row.eClass().getEStructuralFeature("restrictionsMask")))
                .isEqualTo(RowsetCatalog
                        .restrictionsMaskOf(RowsetCatalog
                                .forRequestType("MDSCHEMA_MEMBERS").orElseThrow()));
        @SuppressWarnings("unchecked")
        List<EObject> restrictions = (List<EObject>) row.eGet(row.eClass().getEStructuralFeature("restrictions"));
        assertThat(restrictions).isNotEmpty();
        assertThat(restrictions).extracting(one -> one.eGet(one.eClass().getEStructuralFeature("name")))
                .contains("CATALOG_NAME", "TREE_OP");
    }

    /**
     * The VERSION restriction was read by nobody and the answer was always 2.0 —
     * the one failure a version negotiation must not have, because the client
     * cannot tell it happened.
     */
    @Test
    void anUnsupportedCsdlVersionIsRefusedRatherThanSilentlySubstituted() {
        assertThatThrownBy(() -> discover("DISCOVER_CSDL_METADATA", Map.of("CATALOG_NAME", "foo", "VERSION", "9.9")))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("9.9");
    }

    /** [MS-SSAS] 3.1.4.2.2.1.3.61.2: the value MUST be <integer>.<integer>. */
    @Test
    void aMalformedCsdlVersionIsRefused() {
        assertThatThrownBy(() -> discover("DISCOVER_CSDL_METADATA", Map.of("CATALOG_NAME", "foo", "VERSION", "zwei")))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("<integer>.<integer>");
    }

    /**
     * Every registered rowset is advertised, and advertised completely. A client
     * reads this list to decide what it may ask for and with which restrictions; a
     * row without a mask or without its restrictions is worse than no row.
     */
    @Test
    void everyServedRowsetIsAdvertisedWithGuidAndMask() {
        List<EObject> rows = discover("DISCOVER_SCHEMA_ROWSETS", Map.of());

        assertThat(rows).hasSize(Providers.served().size());
        for (EObject row : rows) {
            String name = (String) row.eGet(row.eClass().getEStructuralFeature("schemaName"));
            assertThat(row.eGet(row.eClass().getEStructuralFeature("schemaGuid"))).as("%s guid", name).isNotNull();
            assertThat(row.eGet(row.eClass().getEStructuralFeature("restrictionsMask"))).as("%s mask", name)
                    .isNotNull();
        }
        assertThat(rows).extracting(row -> row.eGet(row.eClass().getEStructuralFeature("schemaName")))
                .contains("DBSCHEMA_PRIMARY_KEYS", "DBSCHEMA_FOREIGN_KEYS", "DBSCHEMA_INDEXES", "DBSCHEMA_VIEWS");
    }

    /**
     * Where a rowset comes from, said in the column the rowset has for saying it.
     * Only four of the relational rowsets are named by [MS-SSAS]; a client that
     * lists them should be able to see which is which without guessing from the
     * name.
     */
    @Test
    void theDescriptionNamesWhereARowsetComesFrom() {
        List<EObject> rows = discover("DISCOVER_SCHEMA_ROWSETS", Map.of("SchemaName", "DBSCHEMA_PRIMARY_KEYS"));

        assertThat(rows).hasSize(1);
        String description = (String) rows.get(0).eGet(rows.get(0).eClass().getEStructuralFeature("description"));
        assertThat(description).contains("OLE DB").contains("Appendix B");
    }

    @Test
    void csdlMetadataIsEmittedThroughTheCallersReader() {
        when(contexts.tryGetFirstByName(eq("FoodMart"), any())).thenReturn(Optional.of(catalog));
        when(catalog.getName()).thenReturn("FoodMart");
        when(contexts.getConnection(any(), eq("FoodMart"))).thenReturn(connection);
        when(connection.getCatalogReader()).thenReturn(callerReader);
        // the context of the connection is set to the view its tables are shown in, here the default
        Mockito.doReturn(context1).when(connection).getContext();
        when(context1.getConfig()).thenReturn(new MapContextConfig(() -> null));
        when(callerReader.getCatalog()).thenReturn(catalog);
        when(cube.getName()).thenReturn("Sales");
        when(callerReader.getCubes()).thenReturn(List.of(cube));
        when(callerReader.getCubeDimensions(cube)).thenAnswer(i -> List.of()); // no dimensions to walk

        XmlaRequest caller = named("tester", Set.of("roleNone"));
        List<EObject> rows = discover("DISCOVER_CSDL_METADATA",
                Map.of("CATALOG_NAME", "FoodMart", "PERSPECTIVE_NAME", "Sales"), caller);

        assertThat(rows).hasSize(1);
        verify(contexts).getConnection(caller, "FoodMart");
        verify(catalog, never()).getCatalogReaderWithDefaultRole();
    }
}
