/*
* Copyright (c) 2025 Contributors to the Eclipse Foundation.
*
* This program and the accompanying materials are made
* available under the terms of the Eclipse Public License 2.0
* which is available at https://www.eclipse.org/legal/epl-2.0/
*
* SPDX-License-Identifier: EPL-2.0
*
* Contributors:
*   SmartCity Jena - initial
*/
package org.eclipse.daanse.olap.odc.simple.impl;

import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

import org.eclipse.daanse.odc.simple.model.CommandType;
import org.eclipse.daanse.odc.simple.model.Connection;
import org.eclipse.daanse.odc.simple.model.ConnectionType;
import org.eclipse.daanse.odc.simple.model.DocumentProperties;
import org.eclipse.daanse.odc.simple.model.OdcFile;
import org.eclipse.daanse.odc.simple.model.OfficeDataConnection;
import org.eclipse.daanse.odc.writer.simple.OdcWriter;
import org.eclipse.daanse.olap.api.element.Catalog;
import org.eclipse.daanse.olap.api.element.Cube;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.odc.api.OdcCreator;
import org.eclipse.daanse.olap.odc.simple.api.Constants;
import org.osgi.service.component.annotations.Activate;
import org.osgi.service.component.annotations.Component;
import org.osgi.service.component.annotations.ServiceScope;
import org.osgi.service.metatype.annotations.Designate;

/**
 * Simple implementation of OdcCreator that creates Office Data Connection files
 * for OLAP connections. This implementation supports creating ODC files for: -
 * Catalog-level connections (browse all cubes in a catalog) - Cube-specific
 * connections (connect to a specific cube) - MDX query connections with all
 * measures (useful for reporting scenarios)
 */
@Designate(ocd = CreatorConfig.class, factory = true)
@Component(configurationPid = Constants.CREATOR_PID, scope = ServiceScope.SINGLETON)
public class SimpleOdcCreator implements OdcCreator {

    private final OdcWriter odcWriter = new OdcWriter();

    private CreatorConfig config;

    @Activate
    public SimpleOdcCreator(CreatorConfig config) {
        this.config = config;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public String createCatalogOdc(Catalog catalog) {
        required(catalog, "catalog");
        String connectionString = buildPseudoOleDbConnectionString(catalog);
        String catalogName = catalog.getName();
        String description = Optional.ofNullable(catalog.getDescription()).filter(d -> !d.trim().isEmpty())
                .orElse("OLAP Catalog Connection for " + catalogName);

        Connection odcConnection = new Connection(
                ConnectionType.OLEDB, connectionString, Optional.of(CommandType.Cube), List.of(), Optional.empty(),
                Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty());

        DocumentProperties props = new DocumentProperties(Optional.of(description), Optional.of(catalogName),
                Optional.of("OLAP,Catalog,Browse"));

        OfficeDataConnection odc = OfficeDataConnection.of(odcConnection);
        OdcFile odcFile = new OdcFile(Optional.of(catalogName), props, odc, Optional.of(catalogName), Optional.empty(),
                Optional.empty());

        return odcWriter.write(odcFile);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public String createCubeOdc(Cube cube) {
        required(cube, "cube");
        Catalog catalog = cube.getCatalog();

        String cubeName = cube.getName();
        String connectionString = buildPseudoOleDbConnectionString(catalog);
        String title = cubeName + " - " + catalog.getName();
        String description = "OLAP Cube Connection for " + cubeName;

        Connection odcConnection = new Connection(
                ConnectionType.OLEDB, connectionString, Optional.of(CommandType.Cube), List.of(), Optional.of(cubeName),
                Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty());

        DocumentProperties props = new DocumentProperties(Optional.of(description), Optional.of(title),
                Optional.of("OLAP,Cube," + cubeName));

        OfficeDataConnection odc = OfficeDataConnection.of(odcConnection);
        OdcFile odcFile = new OdcFile(Optional.of(title), props, odc, Optional.of(catalog.getName()), Optional.empty(),
                Optional.of(cubeName));

        return odcWriter.write(odcFile);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public String createMdxOdcWithAllMeasures(Cube cube) {
        required(cube, "cube");
        String cubeName = cube.getName();

        // Generate MDX to select all measures: a unique name is bracketed already, bracketing it again made
        // [[Measures].[A]]; a ] in the cube's name is doubled, as MDX writes it
        List<Member> measures = cube.getMeasures();
        if (measures == null || measures.isEmpty()) {
            throw new IllegalArgumentException("the cube " + cubeName + " has no measures to select");
        }
        String measuresSet = measures.stream().map(Member::getUniqueName).collect(Collectors.joining(", "));

        String mdxQuery = "SELECT {" + measuresSet + "} ON COLUMNS FROM [" + cubeName.replace("]", "]]") + "]";

        return createMdxOdc(cube, mdxQuery, cubeName + " - All Measures",
                "MDX Query showing all measures from " + cubeName);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public String createMdxOdc(Cube cube, String query, String title, String description) {
        required(cube, "cube");
        requiredText(query, "mdxQuery");
        requiredText(title, "title");
        requiredText(description, "description");
        Catalog catalog = cube.getCatalog();
        String cubeName = cube.getName();
        String connectionString = buildPseudoOleDbConnectionString(catalog);

        // TODO: check sql type here
        Connection odcConnection = new Connection(
                ConnectionType.OLEDB, connectionString, Optional.of(CommandType.SQL), List.of(), Optional.of(query),
                Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty());

        DocumentProperties props = new DocumentProperties(Optional.of(description), Optional.of(title),
                Optional.of("OLAP,MDX," + cubeName));

        OfficeDataConnection odc = OfficeDataConnection.of(odcConnection);
        OdcFile odcFile = new OdcFile(Optional.of(title), props, odc, Optional.of(catalog.getName()), Optional.empty(),
                Optional.of(cubeName));

        return odcWriter.write(odcFile);
    }

    /**
     * Builds an OLEDB connection string from the OLAP connection. This extracts
     * necessary information from the DataSource and connection context.
     */
    private String buildPseudoOleDbConnectionString(Catalog catalog) {
        // the provider, Integrated Security and Persist Security Info come from the configuration, which
        // was only read for the data source; Integrated Security is SSPI or absent, as OLE DB
        // spells it, Persist Security Info True or False
        StringBuilder connectionString = new StringBuilder("Provider=").append(config.msOlapProvider()).append(";");
        connectionString.append("Data Source=").append(quoted(config.datasource())).append(";");
        connectionString.append("Initial Catalog=").append(quoted(catalog.getName())).append(";");
        if (config.integratedSecurity()) {
            connectionString.append("Integrated Security=SSPI;");
        }
        connectionString.append("Persist Security Info=").append(config.persistSecurityInfo() ? "True" : "False")
                .append(";");
        return connectionString.toString();
    }

    /**
     * A value of the connection string as OLE DB reads it back: one holding ; or = or a quote stands in
     * double quotes, with a quote inside doubled, so the string stays splittable.
     */
    static String quoted(String value) {
        if (value == null) {
            return "";
        }
        if (value.indexOf(';') < 0 && value.indexOf('=') < 0 && value.indexOf('"') < 0) {
            return value;
        }
        return "\"" + value.replace("\"", "\"\"") + "\"";
    }

    /** The contract promises an IllegalArgumentException naming the missing parameter. */
    private static void required(Object value, String parameter) {
        if (value == null) {
            throw new IllegalArgumentException("the " + parameter + " is required and was null");
        }
    }

    private static void requiredText(String value, String parameter) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("the " + parameter + " is required and was "
                    + (value == null ? "null" : "empty"));
        }
    }

}
