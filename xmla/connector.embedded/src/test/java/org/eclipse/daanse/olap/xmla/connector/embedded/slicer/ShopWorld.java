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
package org.eclipse.daanse.olap.xmla.connector.embedded.slicer;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.UnaryOperator;

import org.eclipse.daanse.mdx.parser.ccc.CCCMdxParserProvider;
import org.eclipse.daanse.olap.api.ContextGroup;
import org.eclipse.daanse.olap.function.services.standard.StandardFunctions;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.model.Access;
import org.eclipse.daanse.olap.metadata.model.CatalogDef;
import org.eclipse.daanse.olap.provider.api.spi.MemberSource;
import org.eclipse.daanse.olap.provider.core.OlapProvider;
import org.eclipse.daanse.olap.provider.core.ProviderContext;
import org.eclipse.daanse.olap.provider.memory.MemoryStore;
import org.eclipse.daanse.olap.xmla.connector.OlapXmlaConnector;
import org.eclipse.daanse.olap.xmla.connector.embedded.EmbeddedXmla;
import org.eclipse.daanse.xmla.api.XmlaRequest;
import org.eclipse.daanse.xmla.model.mddataset.MdDataset;
import org.eclipse.daanse.xmla.model.xmla.Discover;
import org.eclipse.daanse.xmla.model.xmla.Execute;
import org.eclipse.daanse.xmla.model.xmla.PropertyList;
import org.eclipse.daanse.xmla.model.xmla.RequestTypeEnum;
import org.eclipse.daanse.xmla.model.xmla.RestrictionEntry;
import org.eclipse.daanse.xmla.model.xmla.Statement;
import org.eclipse.daanse.xmla.model.xmla.XmlaFactory;
import org.eclipse.emf.ecore.EObject;

/**
 * A shop with stores in Berlin, Jena and Lyon, asked through the embedded connector as a client asks.
 * <p>
 * The world has what the slicer of an answer has to tell apart: a dimension of time used twice (ordered and paid),
 * each with a user hierarchy and an attribute hierarchy of the same year; a product dimension whose range runs
 * from category over subcategory to a hidden code, each also on its own; a store dimension with a geography and a
 * format that is not part of it; a version without an All member and a currency whose default is not the All
 * member. Four measure groups reach different dimensions: sales, goals by year, stock that ignores no unrelated
 * dimension, and a budget per version and currency. Two calculated measures: a margin that says it belongs to the
 * sales, and the revenue per goal, which says nothing.
 */
public final class ShopWorld implements AutoCloseable {

    public static final String CATALOG = "Shop";
    public static final String CUBE = "Shop";

    /**
     * The kiosk staff see the store in Jena only, plan against the forecast and do not see the formats of the
     * stores.
     */
    public static final String KIOSK_ROLE = "Kiosk";

    private final ProviderContext context;
    private final OlapXmlaConnector connector;

    private ShopWorld(ProviderContext context) {
        this.context = context;
        ContextGroup group = () -> List.of(context);
        this.connector = EmbeddedXmla.connector(group);
    }

    /** The connector the world is asked through, which also holds the sessions callers open. */
    public OlapXmlaConnector connector() {
        return connector;
    }

    public static ShopWorld open() {
        return open(UnaryOperator.identity());
    }

    /** The shop, its members read through the wrapper of the store. */
    public static ShopWorld open(UnaryOperator<MemberSource> members) {
        CatalogDef catalog = catalog();
        MemoryStore store = MemoryStore.of(catalog);
        fill(store);
        return new ShopWorld(OlapProvider.context(catalog).members(members.apply(store)).cells(store)
                .functions(StandardFunctions.standard()).parser(new CCCMdxParserProvider()).start());
    }

    static CatalogDef catalog() {
        return Olap.catalog(CATALOG)
                .dimension("Time", d -> d
                        .hierarchy("Calendar", h -> h.allMember("All Periods").level("Year").level("Month"))
                        .hierarchy("Year", h -> h.allMember("All Years").level("Year")))
                .cube(CUBE, c -> c
                        .dimension("Ordered", "Time")
                        .dimension("Paid", "Time")
                        .dimension("Product", d -> d
                                .hierarchy("Range", h -> h.allMember("All Products").level("Category")
                                        .level("Subcategory").level("Code"))
                                .hierarchy("Category", h -> h.allMember("All Categories").level("Category"))
                                .hierarchy("Subcategory", h -> h.allMember("All Subcategories").level("Subcategory"))
                                .hierarchy("Code", h -> h.allMember("All Codes").level("Code").hidden()))
                        .dimension("Store", d -> d
                                .hierarchy("Geography", h -> h.allMember("All Stores").level("Country").level("City"))
                                .hierarchy("Country", h -> h.allMember("All Countries").level("Country"))
                                .hierarchy("City", h -> h.allMember("All Cities").level("City"))
                                .hierarchy("Format", h -> h.allMember("All Formats").level("Format")))
                        .dimension("Version", d -> d
                                .hierarchy("Version", h -> h.noAllMember().level("Version")
                                        .defaultMember("[Version].[Version].[Actual]")))
                        .dimension("Currency", d -> d
                                .hierarchy("Currency", h -> h.allMember("All Currencies").level("Currency")
                                        .defaultMember("[Currency].[Currency].[EUR]")))
                        .measure("Sales", "Revenue", m -> {
                        })
                        .measure("Goal", "Goal", m -> {
                        })
                        .measure("Stock", "Units", m -> {
                        })
                        .measure("Budget", "Budget", m -> {
                        })
                        .calculatedMember("Margin", "[Measures].[Revenue] * 0.2",
                                m -> m.property("ASSOCIATED_MEASURE_GROUP", "'Sales'"))
                        .calculatedMember("Revenue per Goal", "[Measures].[Revenue] / [Measures].[Goal]")
                        .measureGroup("Sales", g -> g.dimension("Ordered").dimension("Paid").dimension("Product")
                                .dimension("Store"))
                        .measureGroup("Goal", g -> g.dimension("Ordered", "Year").dimension("Store"))
                        .measureGroup("Stock", g -> g.dimension("Product").dimension("Store")
                                .ignoreUnrelatedDimensions(false))
                        .measureGroup("Budget", g -> g.dimension("Ordered").dimension("Store").dimension("Version")
                                .dimension("Currency")))
                .role(KIOSK_ROLE, r -> r.cube(CUBE, Access.Cube.ALL, g -> g
                        .hierarchy("[Store].[Geography]", Access.Hierarchy.CUSTOM, h -> h.rollup(Access.Rollup.PARTIAL)
                                .member("[Store].[Geography].[Germany].[Jena]", Access.Member.ALL))
                        .hierarchy("[Store].[Country]", Access.Hierarchy.CUSTOM, h -> h.rollup(Access.Rollup.PARTIAL)
                                .member("[Store].[Country].[Germany]", Access.Member.ALL))
                        .hierarchy("[Store].[City]", Access.Hierarchy.CUSTOM, h -> h.rollup(Access.Rollup.PARTIAL)
                                .member("[Store].[City].[Jena]", Access.Member.ALL))
                        .hierarchy("[Store].[Format]", Access.Hierarchy.NONE)
                        .hierarchy("[Version].[Version]", Access.Hierarchy.CUSTOM, h -> h
                                .member("[Version].[Version].[Forecast]", Access.Member.ALL))))
                .build();
    }

    private static final String[][] PRODUCTS = { { "Bikes", "Road", "R-100" }, { "Bikes", "Road", "R-200" },
            { "Bikes", "Gravel", "G-300" }, { "Tools", "Pumps", "P-10" }, { "Tools", "Locks", "L-20" } };

    private static final String[][] STORES = { { "Germany", "Berlin", "Market" }, { "Germany", "Jena", "Kiosk" },
            { "France", "Lyon", "Market" } };

    static void fill(MemoryStore store) {
        store.declareMembersFromFacts();
        int n = 0;
        for (String year : List.of("2024", "2025")) {
            for (String month : List.of("01", "07")) {
                String paidYear = month.equals("07") && year.equals("2024") ? "2025" : year;
                String paidMonth = month.equals("07") && year.equals("2024") ? "01" : "07";
                for (String[] product : PRODUCTS) {
                    for (String[] shop : STORES) {
                        n++;
                        store.fact(CUBE)
                                .atHierarchy("Ordered", "Calendar", year, year + "-" + month)
                                .atHierarchy("Ordered", "Year", year)
                                .atHierarchy("Paid", "Calendar", paidYear, paidYear + "-" + paidMonth)
                                .atHierarchy("Paid", "Year", paidYear)
                                .atHierarchy("Product", "Range", product[0], product[1], product[2])
                                .atHierarchy("Product", "Category", product[0])
                                .atHierarchy("Product", "Subcategory", product[1])
                                .atHierarchy("Product", "Code", product[2])
                                .atHierarchy("Store", "Geography", shop[0], shop[1])
                                .atHierarchy("Store", "Country", shop[0])
                                .atHierarchy("Store", "City", shop[1])
                                .atHierarchy("Store", "Format", shop[2])
                                .value("Revenue", 10 * n).add();
                    }
                }
            }
            for (String[] shop : STORES) {
                atStore(store.fact(CUBE).atHierarchy("Ordered", "Year", year).atHierarchy("Ordered", "Calendar", year),
                        shop).value("Goal", 1000).add();
                for (String version : List.of("Actual", "Forecast")) {
                    for (String currency : List.of("EUR", "CHF")) {
                        atStore(store.fact(CUBE).atHierarchy("Ordered", "Year", year)
                                .atHierarchy("Ordered", "Calendar", year, year + "-01"), shop)
                                .atHierarchy("Version", "Version", version)
                                .atHierarchy("Currency", "Currency", currency)
                                .value("Budget", version.equals("Forecast") ? 500 : 400).add();
                    }
                }
            }
        }
        for (String[] product : PRODUCTS) {
            for (String[] shop : STORES) {
                atStore(store.fact(CUBE).atHierarchy("Product", "Range", product[0], product[1], product[2])
                        .atHierarchy("Product", "Category", product[0])
                        .atHierarchy("Product", "Subcategory", product[1])
                        .atHierarchy("Product", "Code", product[2]), shop).value("Units", 7).add();
            }
        }
    }

    private static MemoryStore.FactBuilder atStore(MemoryStore.FactBuilder fact, String[] shop) {
        return fact.atHierarchy("Store", "Geography", shop[0], shop[1]).atHierarchy("Store", "Country", shop[0])
                .atHierarchy("Store", "City", shop[1]).atHierarchy("Store", "Format", shop[2]);
    }

    /** The answer to an MDX statement, with the properties a client sends by default. */
    public MdDataset dataset(String mdx) {
        return dataset(mdx, properties -> {
        });
    }

    /** The answer to an MDX statement, with these properties on top of the defaults. */
    public MdDataset dataset(String mdx, Consumer<PropertyList> properties) {
        EObject answer = answer(mdx, properties);
        if (answer instanceof MdDataset dataset) {
            return dataset;
        }
        throw new AssertionError("the connector answered " + (answer == null ? "nothing" : answer.eClass().getName())
                + " to " + mdx + " instead of a dataset");
    }

    /** The answer to an MDX statement, as a caller who holds this role asks. */
    public MdDataset datasetAs(String role, String mdx) {
        EObject answer = answer(mdx, properties -> {
        }, new XmlaRequest(() -> role.toLowerCase(), Set.of(role), Map.of(), "http://localhost/xmla", "127.0.0.1"));
        if (answer instanceof MdDataset dataset) {
            return dataset;
        }
        throw new AssertionError("the connector answered " + (answer == null ? "nothing" : answer.eClass().getName())
                + " to " + mdx + " as " + role + " instead of a dataset");
    }

    /** Whatever the connector answers, as an anonymous caller asks. */
    EObject answer(String mdx, Consumer<PropertyList> properties) {
        return answer(mdx, properties, XmlaRequest.anonymous());
    }

    /** Whatever the connector answers this caller. */
    public EObject answer(String mdx, Consumer<PropertyList> properties, XmlaRequest caller) {
        XmlaFactory factory = XmlaFactory.eINSTANCE;
        Execute request = factory.createExecute();
        Statement statement = factory.createStatement();
        statement.setStatement(mdx);
        request.setCommand(statement);
        request.setProperties(factory.createProperties());
        PropertyList list = factory.createPropertyList();
        list.setCatalog(CATALOG);
        list.setFormat("Multidimensional");
        list.setAxisFormat("TupleFormat");
        list.setContent("SchemaData");
        properties.accept(list);
        request.getProperties().setPropertyList(list);
        return connector.execute(request, caller);
    }

    /** The rows of one schema rowset of the catalog. */
    public List<EObject> discover(String requestType, Map<String, String> restrictions) {
        return discover(requestType, restrictions, XmlaRequest.anonymous());
    }

    /** The rows of one schema rowset of the catalog, as a caller who holds this role asks. */
    public List<EObject> discoverAs(String role, String requestType, Map<String, String> restrictions) {
        return discover(requestType, restrictions,
                new XmlaRequest(() -> role.toLowerCase(), Set.of(role), Map.of(), "http://localhost/xmla", "127.0.0.1"));
    }

    /** The rows of one schema rowset of the catalog, as this caller asks. */
    public List<EObject> discover(String requestType, Map<String, String> restrictions, XmlaRequest caller) {
        XmlaFactory factory = XmlaFactory.eINSTANCE;
        Discover request = factory.createDiscover();
        request.setRequestType(RequestTypeEnum.get(requestType));
        request.setRestrictions(factory.createRestrictions());
        restrictions.forEach((name, value) -> {
            RestrictionEntry entry = factory.createRestrictionEntry();
            entry.setName(name);
            entry.setValue(value);
            request.getRestrictions().getRestrictionList().add(entry);
        });
        request.setProperties(factory.createProperties());
        request.getProperties().setPropertyList(factory.createPropertyList());
        request.getProperties().getPropertyList().setCatalog(CATALOG);
        return connector.discover(request, caller);
    }

    @Override
    public void close() {
        context.close();
    }
}
