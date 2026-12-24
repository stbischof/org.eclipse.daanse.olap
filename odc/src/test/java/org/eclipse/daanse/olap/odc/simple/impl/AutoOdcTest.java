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
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.RejectedExecutionException;

import org.assertj.core.api.Assertions;
import org.eclipse.daanse.olap.api.Context;
import org.eclipse.daanse.olap.api.connection.Connection;
import org.eclipse.daanse.olap.api.element.Catalog;
import org.eclipse.daanse.olap.api.element.Cube;
import org.eclipse.daanse.olap.odc.api.OdcCreator;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Binding a context writes its ODC files in the background, inside the base directory, in UTF-8, over a
 * connection that is closed afterwards; a failing cube does not stop the others.
 */
class AutoOdcTest {

    static AutOdcConfig under(Path base) {
        return (AutOdcConfig) Proxy.newProxyInstance(AutOdcConfig.class.getClassLoader(),
                new Class<?>[] { AutOdcConfig.class }, (proxy, method, args) -> switch (method.getName()) {
                case "outputBasePath" -> base.toString();
                case "toString" -> "AutOdcConfig";
                case "hashCode" -> 1;
                case "equals" -> proxy == args[0];
                default -> method.getDefaultValue();
                });
    }

    /** A creator whose texts name what they stand for; a cube called Broken makes it throw. */
    static final OdcCreator CREATOR = new OdcCreator() {
        @Override
        public String createCatalogOdc(Catalog catalog) {
            return "catalog " + catalog.getName() + " \u00dcbersicht";
        }

        @Override
        public String createCubeOdc(Cube cube) {
            if ("Broken".equals(cube.getName())) {
                throw new IllegalStateException("no ODC for " + cube.getName());
            }
            return "cube " + cube.getName();
        }

        @Override
        public String createMdxOdcWithAllMeasures(Cube cube) {
            return "measures " + cube.getName();
        }

        @Override
        public String createMdxOdc(Cube cube, String mdxQuery, String title, String description) {
            return mdxQuery;
        }
    };

    static Connection connection;

    @SuppressWarnings({ "unchecked", "rawtypes" })
    static Context<?> context(String name, String... cubeNames) {
        Context context = mock(Context.class);
        when(context.getName()).thenReturn(name);
        connection = mock(Connection.class);
        Catalog catalog = mock(Catalog.class);
        when(catalog.getName()).thenReturn(name);
        List<Cube> cubes = new ArrayList<>();
        for (String cubeName : cubeNames) {
            Cube cube = mock(Cube.class);
            when(cube.getName()).thenReturn(cubeName);
            cubes.add(cube);
        }
        when(catalog.getCubes()).thenReturn(cubes);
        when(connection.getCatalog()).thenReturn(catalog);
        when(context.getConnectionWithDefaultRole()).thenReturn(connection);
        return context;
    }

    static void awaitFile(Path file) throws Exception {
        Instant until = Instant.now().plus(Duration.ofSeconds(10));
        while (!Files.exists(file)) {
            if (Instant.now().isAfter(until)) {
                throw new AssertionError("no file " + file + " within 10 s");
            }
            Thread.sleep(20);
        }
    }

    @Test
    void bindingAContextWritesItsFilesInTheBackgroundAndClosesTheConnection(@TempDir Path base) throws Exception {
        AutoOdc auto = new AutoOdc(under(base), CREATOR);
        Context<?> shop = context("Shop", "Sales", "Stock");

        auto.bindContext(shop);
        assertThat(base.resolve("Shop")).isDirectory();
        for (String name : List.of("catalog.odc", "cube_plain_Sales.odc", "cube_measures_Sales.odc",
                "cube_plain_Stock.odc", "cube_measures_Stock.odc")) {
            awaitFile(base.resolve("Shop").resolve(name));
        }
        assertThat(Files.readString(base.resolve("Shop/cube_plain_Stock.odc"))).isEqualTo("cube Stock");
        verify(connection).close();

        auto.unbindContext(shop, Map.of());
        assertThat(base.resolve("Shop/catalog.odc")).exists();
    }

    @Test
    void namesStayInsideTheBaseAFailingCubeIsLoggedTheTextIsUtf8AndDeactivateEndsTheWriter(@TempDir Path base)
            throws Exception {
        AutoOdc auto = new AutoOdc(under(base), CREATOR);
        Context<?> evil = context("../evil", "a/b", "Broken", "Good");

        auto.bindContext(evil);
        // ".." and "/" each become "_"
        Path inside = base.resolve("__evil");
        assertThat(inside).isDirectory();
        assertThat(base.getParent().resolve("evil")).doesNotExist();
        awaitFile(inside.resolve("cube_plain_a_b.odc"));
        awaitFile(inside.resolve("cube_plain_Good.odc"));
        // the failing cube is skipped with both its files; the cubes after it are still written
        awaitFile(inside.resolve("cube_measures_Good.odc"));
        assertThat(inside.resolve("cube_plain_Broken.odc")).doesNotExist();
        assertThat(inside.resolve("cube_measures_Broken.odc")).doesNotExist();
        assertThat(new String(Files.readAllBytes(inside.resolve("catalog.odc")), StandardCharsets.UTF_8))
                .isEqualTo("catalog ../evil \u00dcbersicht");

        auto.deactivate();
        Assertions.assertThatThrownBy(() -> auto.bindContext(context("Late", "C")))
                .isInstanceOf(RejectedExecutionException.class);
    }
}
