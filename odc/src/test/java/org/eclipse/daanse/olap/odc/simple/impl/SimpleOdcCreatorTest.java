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
 *   Stefan Bischof (bipolis.org) - initial
 */
package org.eclipse.daanse.olap.odc.simple.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;

import org.eclipse.daanse.olap.api.element.Catalog;
import org.eclipse.daanse.olap.api.element.Cube;
import org.eclipse.daanse.olap.api.element.Member;
import org.junit.jupiter.api.Test;

/**
 * The ODC files a catalog and its cubes get: their connection string from the configuration, their command, title,
 * description and keywords; missing parameters are refused by name.
 */
class SimpleOdcCreatorTest {

    static CreatorConfig config(String datasource, String provider, boolean integrated, boolean persist) {
        return (CreatorConfig) Proxy.newProxyInstance(CreatorConfig.class.getClassLoader(),
                new Class<?>[] { CreatorConfig.class }, (proxy, method, args) -> switch (method.getName()) {
                case "datasource" -> datasource;
                case "msOlapProvider" -> provider;
                case "integratedSecurity" -> integrated;
                case "persistSecurityInfo" -> persist;
                case "toString" -> "CreatorConfig";
                case "hashCode" -> 1;
                case "equals" -> proxy == args[0];
                default -> method.getDefaultValue();
                });
    }

    static Catalog catalog(String name, String description) {
        Catalog catalog = mock(Catalog.class);
        when(catalog.getName()).thenReturn(name);
        when(catalog.getDescription()).thenReturn(description);
        return catalog;
    }

    static Cube cube(Catalog catalog, String name, String... measureUniqueNames) {
        Cube cube = mock(Cube.class);
        when(cube.getName()).thenReturn(name);
        when(cube.getCatalog()).thenReturn(catalog);
        List<Member> measures = new ArrayList<>();
        for (String uniqueName : measureUniqueNames) {
            Member measure = mock(Member.class);
            when(measure.getUniqueName()).thenReturn(uniqueName);
            measures.add(measure);
        }
        when(cube.getMeasures()).thenReturn(measures);
        return cube;
    }

    final SimpleOdcCreator creator = new SimpleOdcCreator(config("http://localhost", "MSOLAP", true, true));

    @Test
    void aCatalogOdcConnectsToTheCatalogAndBrowsesItsCubes() {
        String odc = creator.createCatalogOdc(catalog("Shop", "Everything we sell"));

        assertThat(odc).contains("<odc:ConnectionString>Provider=MSOLAP;Data Source=http://localhost;"
                + "Initial Catalog=Shop;Integrated Security=SSPI;Persist Security Info=True;</odc:ConnectionString>")
                .contains("<odc:CommandType>Cube</odc:CommandType>").doesNotContain("<odc:CommandText>")
                .contains("<title>Shop</title>").contains("<o:Description>Everything we sell</o:Description>")
                .contains("<o:Keywords>OLAP,Catalog,Browse</o:Keywords>");
    }

    @Test
    void aCatalogWithoutADescriptionGetsTheStandInText() {
        assertThat(creator.createCatalogOdc(catalog("Shop", null)))
                .contains("<o:Description>OLAP Catalog Connection for Shop</o:Description>");
        assertThat(creator.createCatalogOdc(catalog("Shop", "   ")))
                .contains("<o:Description>OLAP Catalog Connection for Shop</o:Description>");
    }

    @Test
    void aCubeOdcNamesTheCubeAndTheAllMeasuresOdcSelectsEveryMeasure() {
        Catalog shop = catalog("Shop", "d");
        Cube sales = cube(shop, "Sales", "[Measures].[A]", "[Measures].[B]");

        assertThat(creator.createCubeOdc(sales)).contains("<odc:CommandType>Cube</odc:CommandType>")
                .contains("<odc:CommandText>Sales</odc:CommandText>").contains("<title>Sales - Shop</title>");

        assertThat(creator.createMdxOdcWithAllMeasures(sales))
                .contains("SELECT {[Measures].[A], [Measures].[B]} ON COLUMNS FROM [Sales]");
        assertThat(creator.createMdxOdcWithAllMeasures(cube(shop, "Sa]les", "[Measures].[A]")))
                .contains("FROM [Sa]]les]");
    }

    @Test
    void theConfigurationShapesTheConnectionStringAndSpecialCharactersAreQuoted() {
        SimpleOdcCreator configured = new SimpleOdcCreator(config("srv;x=1", "MSOLAP.8", false, false));

        assertThat(configured.createCatalogOdc(catalog("Cat;a=b", null))).contains(
                // the quotes stand in the XML of the file as &quot;
                "Provider=MSOLAP.8;Data Source=&quot;srv;x=1&quot;;Initial Catalog=&quot;Cat;a=b&quot;;Persist Security Info=False;")
                .doesNotContain("Integrated Security");
        assertThat(SimpleOdcCreator.quoted("say \"hi\";")).isEqualTo("\"say \"\"hi\"\";\"");
        assertThat(SimpleOdcCreator.quoted("plain")).isEqualTo("plain");
    }

    @Test
    void aMissingParameterIsRefusedByNameAndAnMdxOdcKeepsWhatItIsGiven() {
        Cube sales = cube(catalog("Shop", "d"), "Sales", "[Measures].[A]");
        assertThatThrownBy(() -> creator.createCatalogOdc(null)).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("catalog");
        assertThatThrownBy(() -> creator.createCubeOdc(null)).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("cube");
        assertThatThrownBy(() -> creator.createMdxOdcWithAllMeasures(null))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("cube");
        assertThatThrownBy(() -> creator.createMdxOdc(sales, " ", "t", "d")).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("mdxQuery");
        assertThatThrownBy(() -> creator.createMdxOdc(sales, "SELECT FROM [Sales]", null, "d"))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("title");

        assertThat(creator.createMdxOdc(sales, "SELECT FROM [Sales]", "Own title", "Own description"))
                .contains("<odc:CommandText>SELECT FROM [Sales]</odc:CommandText>").contains("<title>Own title</title>")
                .contains("<o:Description>Own description</o:Description>");
    }
}
