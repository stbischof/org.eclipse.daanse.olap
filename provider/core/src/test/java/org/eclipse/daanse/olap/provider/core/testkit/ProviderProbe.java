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
package org.eclipse.daanse.olap.provider.core.testkit;

import org.eclipse.daanse.olap.runtime.CellReading;
import java.io.PrintWriter;
import java.io.Writer;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;

import org.eclipse.daanse.olap.api.DataType;
import org.eclipse.daanse.olap.api.cache.CacheControl;
import org.eclipse.daanse.olap.api.catalog.CatalogReader;
import org.eclipse.daanse.olap.api.connection.Connection;
import org.eclipse.daanse.olap.api.connection.ConnectionProps;
import org.eclipse.daanse.olap.api.element.Cube;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.element.OlapElement;
import org.eclipse.daanse.olap.common.Util;
import org.eclipse.daanse.olap.metadata.model.CatalogDef;
import org.eclipse.daanse.olap.provider.api.spi.CellSource;
import org.eclipse.daanse.olap.provider.api.spi.ProviderCapabilities;
import org.eclipse.daanse.olap.provider.api.spi.QueryContext;
import org.eclipse.daanse.olap.provider.core.OlapProvider;
import org.eclipse.daanse.olap.runtime.RuntimeCellCache;
import org.eclipse.daanse.olap.provider.core.ProviderContext;
import org.eclipse.daanse.olap.runtime.RuntimeCube;
import org.eclipse.daanse.olap.provider.memory.MemoryStore;

/**
 * A started context over a described catalog and a store of facts, with both its sources writing down
 * what the runtime asks them, as in
 * {@code ProviderProbe.of(catalog).filledWith(store -> store.fact("Sales")...).cells()}.
 *
 * <p>This is what a test of the runtime works on where {@code provider/junit} cannot be used: there is
 * no MDX here, because the function library lies above this module. Cells are read through
 * {@link #reading(String)}, metadata through {@link #reader()}.
 */
public final class ProviderProbe implements AutoCloseable {

    private final CatalogDef catalog;
    private final Map<String, Object> config = new LinkedHashMap<>();
    private Consumer<MemoryStore> filling = store -> {
    };
    private CellSource cellsInstead;
    private ProviderCapabilities capabilities;
    private boolean namePathsToTheRuntime;
    private List<String> namePathLevels = List.of();
    private long maxCachedCells;
    private MemoryStore store;
    private RecordingCellSource cells;
    private RecordingMemberSource members;
    private ProviderContext context;

    private ProviderProbe(CatalogDef catalog) {
        this.catalog = Objects.requireNonNull(catalog, "catalog");
    }

    public static ProviderProbe of(CatalogDef catalog) {
        return new ProviderProbe(catalog);
    }

    // ---- options, before the start -------------------------------------------------------------

    /** The facts the store holds; they are put in when the probe starts. */
    public ProviderProbe filledWith(Consumer<MemoryStore> facts) {
        return beforeStart(() -> filling = Objects.requireNonNull(facts, "facts"));
    }

    /** The cells come from here instead of from the store; they are written down all the same. */
    public ProviderProbe cellsFrom(CellSource source) {
        return beforeStart(() -> cellsInstead = Objects.requireNonNull(source, "source"));
    }

    /** What the sources do themselves, instead of what the store says. */
    public ProviderProbe capabilities(ProviderCapabilities value) {
        return beforeStart(() -> capabilities = value);
    }

    /** The member source answers no name path itself, so that the runtime walks the names down. */
    public ProviderProbe membersLeavingNamePathsToTheRuntime() {
        return beforeStart(() -> namePathsToTheRuntime = true);
    }

    /** The member source answers a name path itself, walking these levels from the top. */
    public ProviderProbe membersAnsweringNamePathsAlong(String... levels) {
        return beforeStart(() -> namePathLevels = List.of(levels));
    }

    /** The upper bound of cells kept across queries. */
    public ProviderProbe maxCachedCells(long value) {
        return beforeStart(() -> maxCachedCells = value);
    }

    /** A setting of the engine under the key its configuration reads, such as {@code "resultLimit"}. */
    public ProviderProbe config(String key, Object value) {
        return beforeStart(() -> config.put(key, value));
    }

    private ProviderProbe beforeStart(Runnable option) {
        if (context != null) {
            throw new IllegalStateException("The probe has started; make another one for other options");
        }
        option.run();
        return this;
    }

    // ---- the started probe ---------------------------------------------------------------------

    /** The facts behind the cells and the members they name. */
    public synchronized MemoryStore store() {
        if (store == null) {
            store = MemoryStore.of(catalog).declareMembersFromFacts();
            filling.accept(store);
        }
        return store;
    }

    public synchronized ProviderContext context() {
        if (context == null) {
            MemoryStore data = store();
            cells = RecordingCellSource.around(cellsInstead != null ? cellsInstead : data);
            members = RecordingMemberSource.around(data);
            if (namePathsToTheRuntime) {
                members.leavingNamePathsToTheRuntime();
            }
            if (!namePathLevels.isEmpty()) {
                members.answeringNamePathsAlong(namePathLevels.toArray(new String[0]));
            }
            OlapProvider.Starter starter = OlapProvider.context(catalog).members(members).cells(cells)
                    .capabilities(capabilities != null ? capabilities : data).maxCachedCells(maxCachedCells);
            config.forEach(starter::config);
            context = starter.start();
        }
        return context;
    }

    /** What the runtime asked the cell source for since the start. */
    public RecordingCellSource cells() {
        context();
        return cells;
    }

    /** What the runtime asked the member source for since the start. */
    public RecordingMemberSource members() {
        context();
        return members;
    }

    /** The cells the context keeps across queries. */
    public RuntimeCellCache cellCache() {
        return context().cellCache();
    }

    /** Flushing as a client asks for it, over a connection with the default role. */
    public CacheControl cacheControl() {
        return connection().getCacheControl(new PrintWriter(Writer.nullWriter()));
    }

    public Connection connection() {
        return context().getConnectionWithDefaultRole();
    }

    /** A connection that sees what these roles see together. */
    public Connection connection(String... roles) {
        return context().getConnection(new ConnectionProps(List.of(roles)));
    }

    /** The metadata as a connection with the default role sees it. */
    public CatalogReader reader() {
        return context().getCatalogReader();
    }

    /** The metadata as a connection with these roles sees it. */
    public CatalogReader reader(String... roles) {
        return connection(roles).getCatalogReader();
    }

    /** The cube of this name, or the only cube of the catalog when the name is {@code null}. */
    public RuntimeCube cube(String name) {
        List<Cube> cubes = reader().getCubes();
        if (name == null && cubes.size() == 1) {
            return (RuntimeCube) cubes.get(0);
        }
        return (RuntimeCube) cubes.stream().filter(cube -> cube.getName().equals(name)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("No cube " + name + " among "
                        + cubes.stream().map(Cube::getName).toList()));
    }

    /** The member of this MDX name in this cube, resolved the way a query resolves it. */
    public Member member(String cubeName, String mdxName) {
        CatalogReader reader = reader();
        OlapElement element = reader.lookupCompound(cube(cubeName), Util.parseIdentifier(mdxName), true,
                DataType.MEMBER);
        if (!(element instanceof Member member)) {
            throw new IllegalArgumentException(mdxName + " is no member of " + cubeName + " but " + element);
        }
        return member;
    }

    /** The member of this MDX name in the only cube of the catalog. */
    public Member member(String mdxName) {
        return member(null, mdxName);
    }

    /** Reads cells of this cube the way a query reads them, keeping what it read in the context. */
    public CellReading reading(String cubeName) {
        return CellReading.of(cube(cubeName), cells(), QueryContext.UNBOUNDED, cellCache());
    }

    /** Reads cells of this cube while a query is running, so that cancelling it can be told apart. */
    public CellReading reading(String cubeName, QueryContext running) {
        return CellReading.of(cube(cubeName), cells(), running, cellCache());
    }

    /** Reads cells of this cube and keeps nothing beyond this reading. */
    public CellReading readingWithoutCache(String cubeName) {
        return CellReading.of(cube(cubeName), cells(), QueryContext.UNBOUNDED, null);
    }

    /** Reads cells of this cube while a query is running and keeps nothing beyond this reading. */
    public CellReading readingWithoutCache(String cubeName, QueryContext running) {
        return CellReading.of(cube(cubeName), cells(), running, null);
    }

    @Override
    public synchronized void close() {
        if (context != null) {
            context.close();
        }
    }
}
