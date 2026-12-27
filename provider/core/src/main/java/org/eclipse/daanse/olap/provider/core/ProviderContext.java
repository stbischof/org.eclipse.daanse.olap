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
package org.eclipse.daanse.olap.provider.core;
import org.eclipse.daanse.olap.api.action.Action;
import org.eclipse.daanse.olap.evaluator.NativeEvaluatorFactory;
import org.eclipse.daanse.olap.execution.ExecutionImpl;
import org.eclipse.daanse.olap.metadata.model.VirtualCubeDef;
import org.eclipse.daanse.olap.provider.api.spi.CellFilter;
import org.eclipse.daanse.olap.provider.api.spi.CellSource;
import org.eclipse.daanse.olap.provider.api.spi.CubeRef;
import org.eclipse.daanse.olap.provider.api.spi.DrillThroughSource;
import org.eclipse.daanse.olap.provider.api.spi.HierarchyRef;
import org.eclipse.daanse.olap.provider.api.spi.Invalidation;
import org.eclipse.daanse.olap.provider.api.spi.ProviderCapabilities;
import org.eclipse.daanse.olap.provider.api.spi.QueryContext;
import org.eclipse.daanse.olap.provider.api.spi.WritebackSink;

import org.eclipse.daanse.olap.runtime.QueryContexts;
import org.eclipse.daanse.olap.runtime.RuntimeCatalog;
import org.eclipse.daanse.olap.runtime.RuntimeCatalogReader;
import org.eclipse.daanse.olap.runtime.RuntimeCellCache;
import org.eclipse.daanse.olap.runtime.RuntimeContext;
import org.eclipse.daanse.olap.runtime.RuntimeCube;
import org.eclipse.daanse.olap.runtime.RuntimeEvaluatorRoot;
import org.eclipse.daanse.olap.runtime.RuntimeHierarchy;
import org.eclipse.daanse.olap.runtime.SourceCellReader;

import java.time.Clock;
import java.util.*;
import java.util.concurrent.Semaphore;


import org.eclipse.daanse.mdx.parser.api.MdxParserProvider;
import org.eclipse.daanse.olap.access.RoleImpl;
import org.eclipse.daanse.olap.api.access.Role;
import org.eclipse.daanse.olap.api.cache.CatalogCache;
import org.eclipse.daanse.olap.api.connection.ConnectionProps;
import org.eclipse.daanse.olap.api.element.Catalog;
import org.eclipse.daanse.olap.api.element.Cube;
import org.eclipse.daanse.olap.api.element.Hierarchy;
import org.eclipse.daanse.dmv.parser.api.DmvParserProvider;
import org.eclipse.daanse.olap.api.aggregator.CustomAggregatorFactory;
import org.eclipse.daanse.olap.api.calc.compiler.ExpressionCompilerFactory;
import org.eclipse.daanse.olap.api.catalog.CatalogReader;
import org.eclipse.daanse.olap.api.connection.Connection;
import org.eclipse.daanse.olap.api.evaluator.Evaluator;
import org.eclipse.daanse.olap.api.exception.OlapRuntimeException;
import org.eclipse.daanse.olap.api.execution.Execution;
import org.eclipse.daanse.olap.api.execution.Statement;
import org.eclipse.daanse.olap.api.function.FunctionService;
import org.eclipse.daanse.olap.api.monitor.EventBus;
import org.eclipse.daanse.olap.calc.base.compiler.BaseExpressionCompilerFactory;
import org.eclipse.daanse.olap.api.result.CellReader;
import org.eclipse.daanse.olap.api.result.CellValue;
import org.eclipse.daanse.olap.api.result.NotLoaded;
import org.eclipse.daanse.olap.api.result.NullValue;
import org.eclipse.daanse.olap.core.AbstractBasicContext;
import org.eclipse.daanse.olap.evaluator.EvaluatorImpl;
import org.eclipse.daanse.olap.core.LoggingEventBus;

/**
 * A context over a catalog the provider holds. It answers from the values its sources deliver, so it has no
 * data source and no dialect.
 */
public class ProviderContext extends AbstractBasicContext<Connection> implements AutoCloseable, RuntimeContext {

    /** A cube whose every cell is empty, used when nobody supplied a reader. */
    private static final CellReader EMPTY_CELLS = new CellReader() {
        @Override
        public CellValue get(Evaluator evaluator) {
            return NullValue.INSTANCE;
        }

        @Override
        public int getMissCount() {
            return 0;
        }

        @Override
        public boolean isDirty() {
            return false;
        }
    };

    private final RuntimeCatalog catalog;
    private final FunctionService functionService;
    private final MdxParserProvider parserProvider;
    private final ExpressionCompilerFactory compilerFactory = new BaseExpressionCompilerFactory();
    private final Semaphore queryLimit = new Semaphore(Integer.MAX_VALUE);
    private final CellReader cellReader;
    private Clock clock = Clock.systemDefaultZone();
    private CellSource cellSource;

    private NativeEvaluatorFactory nativeEvaluatorFactory;

    void nativeEvaluatorFactory(NativeEvaluatorFactory factory) {
        this.nativeEvaluatorFactory = factory;
    }

    /** Who computes a set natively here, or null when nobody does. */
    @Override
    public NativeEvaluatorFactory nativeEvaluatorFactory() {
        return nativeEvaluatorFactory;
    }

    ProviderContext(RuntimeCatalog catalog, FunctionService functionService,
            MdxParserProvider parserProvider, CellReader cellReader,
            EventBus events) {
        this.catalog = catalog;
        this.cellReader = cellReader == null ? EMPTY_CELLS : cellReader;
        this.functionService = functionService;
        this.parserProvider = parserProvider;
        this.eventBus = events == null ? new LoggingEventBus() : events;
        // The engine looks things up through the catalog while it resolves a query,
        // and for that the catalog needs a connection back into this context.
        catalog.internalConnection(new ProviderConnection(this));
        catalog.context(this);
        this.catalogCache = new HeldCatalog();
    }

    /**
     * The catalog this context holds, as a cache a caller may always ask.
     *
     * <p>A catalog of this art is given in code and is not read from anywhere, so there is nothing to evict
     * and nothing to read again: it stays named for as long as the context lives. Clearing forgets what is
     * cached about it -- its members and its cells -- which is what a caller asking for a clear is after.
     */
    private final class HeldCatalog implements CatalogCache {

        @Override
        public void clear() {
            invalidation().everything();
        }

        @Override
        public List<Catalog> getCachedCatalogs() {
            return List.of(catalog);
        }

        @Override
        public String toString() {
            return "the catalog " + catalog.getName() + ", held in code";
        }
    }

    /**
     * A context over {@code catalog}.
     *
     * @param functionService the registry the MDX functions come from
     * @param parserProvider  the MDX parser, or {@code null} while only metadata is read
     */
    static ProviderContext over(RuntimeCatalog catalog, FunctionService functionService,
            MdxParserProvider parserProvider) {
        return over(catalog, functionService, parserProvider, null);
    }

    /**
     * A context over {@code catalog} whose cells come from {@code cellReader}.
     *
     * @param cellReader where cell values come from, or {@code null} for a cube of empty
     *                   cells
     */
    static ProviderContext over(RuntimeCatalog catalog, FunctionService functionService,
            MdxParserProvider parserProvider, CellReader cellReader) {
        return over(catalog, functionService, parserProvider, cellReader, null);
    }

    /**
     * A context over {@code catalog} whose cells come from {@code cellReader} and whose events go
     * to {@code events}.
     *
     * @param events where connection, statement and execution events go, or {@code null} for the
     *               bus that writes them to the log
     */
    static ProviderContext over(RuntimeCatalog catalog, FunctionService functionService,
            MdxParserProvider parserProvider, CellReader cellReader,
            EventBus events) {
        return new ProviderContext(catalog, functionService, parserProvider, cellReader, events);
    }

    /** A catalog reader over this context, with the catalog's default role. */
    public CatalogReader getCatalogReader() {
        return new RuntimeCatalogReader(catalog, catalog.getDefaultRole(), this);
    }

    /** The catalog this context serves. */
    public RuntimeCatalog getCatalog() {
        return catalog;
    }

    // ---- metadata -------------------------------------------------------------

    @Override
    public String getName() {
        return catalog.getName();
    }

    @Override
    public Optional<String> getDescription() {
        // what the catalog's description says the catalog is, as a client reads it in the catalog's row
        return Optional.ofNullable(catalog.getDescription());
    }

    @Override
    public Optional<String> getDescription(Locale language) {
        return Optional.ofNullable(catalog.getDescription(language));
    }

    /**
     * The roles a caller may name on a connection: the ones the catalog declares. A role that a
     * role source hands out per caller is not among them, because nothing can list those.
     */
    @Override
    public List<String> getAccessRoles() {
        return catalog.roleNames();
    }

    /** The catalog's default role is another than the root role, which a catalog without one serves with. */
    @Override
    public boolean hasDefaultAccessRole() {
        return catalog.getDefaultRole() != catalog.rootRole();
    }

    @Override
    public FunctionService getFunctionService() {
        return functionService;
    }

    @Override
    public MdxParserProvider getMdxParserProvider() {
        if (parserProvider == null) {
            throw new UnsupportedOperationException(
                    "ProviderContext has no MDX parser: pass one to the builder to parse queries");
        }
        return parserProvider;
    }

    private volatile DmvParserProvider dmvParserProvider;

    void dmvParser(DmvParserProvider provider) {
        this.dmvParserProvider = provider;
    }

    @Override
    public Optional<DmvParserProvider> getDmvParserProvider() {
        return Optional.ofNullable(dmvParserProvider);
    }

    @Override
    public ExpressionCompilerFactory getExpressionCompilerFactory() {
        return compilerFactory;
    }

    @Override
    protected void addAction(Action action) {
        super.addAction(action);
    }
    @Override
    public Semaphore getQueryLimitSemaphore() {
        return queryLimit;
    }

    // ---- no database ----------------------------------------------------------


    @Override
    public List<CustomAggregatorFactory> getCustomAggregators() {
        return List.of();
    }

    // ---- evaluation, stage two ------------------------------------------------

    @Override
    public Connection getConnectionWithDefaultRole() {
        ProviderConnection connection = new ProviderConnection(this);
        addConnection(connection);
        return connection;
    }

    /** The connection formats in the locale of the properties; without properties, in the machine's. */
    @Override
    public Connection getConnection(ConnectionProps props) {
        // the roles are looked up before the connection is made: an unknown one leaves no connection behind
        // and names the roles there are
        List<Role> roles = new ArrayList<>();
        if (props != null && props.roles() != null) {
            for (String name : props.roles()) {
                Role role = catalog.lookupRole(name);
                if (role == null) {
                    throw new OlapRuntimeException("The catalog "
                            + catalog.getName() + " has no role " + name + "; its roles are " + getAccessRoles());
                }
                roles.add(role);
            }
        }
        ProviderConnection connection = new ProviderConnection(this, props == null ? null : props.locale());
        addConnection(connection);
        if (!roles.isEmpty()) {
            connection.setRole(roles.size() == 1 ? roles.get(0)
                    : RoleImpl.union(roles));
        }
        return connection;
    }

    @Override
    public Evaluator createEvaluator(Statement statement) {
        // An evaluator asked for outside a running query still gets an execution to belong
        // to. Functions read query timing and check for cancellation through it, and a root
        // without one turns an ordinary expression into a null pointer.
        return createEvaluator(new ExecutionImpl(
                statement, Optional.empty()));
    }

    /**
     * An evaluator for a running execution.
     *
     * <p>The interface only offers the statement, but a function that asks for query
     * timing needs the execution behind it, so the provider takes this way in when it has
     * one.
     */
    public Evaluator createEvaluator(Execution execution) {
        return evaluatorOver(new RuntimeEvaluatorRoot(execution));
    }

    /**
     * Ends this context; connections and evaluators made from it are refused afterwards. There
     * is nothing else to release: the catalog and its cells are plain objects.
     */
    @Override
    public void close() {
        shutdown();
    }

    /** Where the cell values of this context come from, unless a {@link #cellSource} is set. */
    CellReader cellReader() {
        return cellReader;
    }

    void cellSource(CellSource value) {
        this.cellSource = value;
    }

    private RuntimeCellCache cellCache;
    private DrillThroughSource drillThroughSource;
    private WritebackSink writebackSink;

    @Override
    public CellSource cellSource() {
        return cellSource;
    }

    @Override
    public DrillThroughSource drillThroughSource() {
        return drillThroughSource;
    }

    void drillThroughSource(DrillThroughSource value) {
        this.drillThroughSource = value;
    }

    @Override
    public WritebackSink writebackSink() {
        return writebackSink;
    }

    void writebackSink(WritebackSink value) {
        this.writebackSink = value;
    }
    private ProviderCapabilities capabilities =
            ProviderCapabilities.DEFAULT;

    void capabilities(ProviderCapabilities value) {
        this.capabilities = value;
    }

    /** The cells kept across queries, or {@code null} when every query fetches its own. */
    public RuntimeCellCache cellCache() {
        return cellCache;
    }

    void cellCache(RuntimeCellCache cache) {
        this.cellCache = cache;
    }

    /**
     * What a source calls when what it delivered no longer holds. Members that were read stay the
     * objects they are for the results that hold them; what is read afterwards is read anew.
     */
    @Override
    public Invalidation invalidation() {
        return new Invalidation() {
            @Override
            public void membersChanged(HierarchyRef hierarchy) {
                catalog.forgetDimensionRows();
                // A shared dimension gives every cube that uses it the same hierarchy description, while the
                // reference names one cube: what changed there changed in each of them.
                Set<Object> described = Collections.newSetFromMap(new IdentityHashMap<>());
                for (Cube cube : catalog.getCubes()) {
                    for (Hierarchy h : cube.getHierarchies()) {
                        if (h instanceof RuntimeHierarchy ph && ph.loader() != null && ph.binding() != null
                                && ph.loader().ref().equals(hierarchy)) {
                            described.add(ph.binding());
                        }
                    }
                }
                for (Cube cube : catalog.getCubes()) {
                    for (Hierarchy h : cube.getHierarchies()) {
                        if (h instanceof RuntimeHierarchy ph && ph.loader() != null
                                && (ph.loader().ref().equals(hierarchy) || described.contains(ph.binding()))) {
                            ph.loader().forget();
                            if (cellCache != null) {
                                cellCache.invalidate((RuntimeCube) cube);
                            }
                        }
                    }
                }
            }

            @Override
            public void cellsChanged(CubeRef cube,
                    CellFilter filter) {
                // the rows of a dimension read from the facts changed with them
                catalog.forgetDimensionRows();
                // the filter narrows what changed; forgetting the whole cube is the safe superset
                if (cellCache != null) {
                    catalog.lookupCube(cube.cube()).ifPresent(c -> cellCache.invalidate((RuntimeCube) c));
                    // a virtual cube keeps the cells of its base cubes under its own key: they changed too
                    for (Cube other : catalog.getCubes()) {
                        if (other instanceof RuntimeCube virtual
                                && virtual.binding() instanceof VirtualCubeDef def
                                && def.cubes().stream().anyMatch(u -> u.cube().name().equals(cube.cube()))) {
                            cellCache.invalidate(virtual);
                        }
                    }
                }
            }

            @Override
            public void everything() {
                catalog.forgetDimensionRows();
                for (Cube cube : catalog.getCubes()) {
                    for (Hierarchy h : cube.getHierarchies()) {
                        if (h instanceof RuntimeHierarchy ph && ph.loader() != null) {
                            ph.loader().forget();
                        }
                    }
                }
                if (cellCache != null) {
                    cellCache.clear();
                }
            }
        };
    }

    /**
     * The reader of one execution. Over a cell source every execution gets a reader of its own,
     * which collects the cells the engine asks for and fetches them in blocks.
     */
    @Override
    public CellReader cellReaderFor(Cube cube,
            Execution execution) {
        if (cellSource == null || !(cube instanceof RuntimeCube providerCube)) {
            return cellReader;
        }
        boolean keep = cellCache != null && providerCube.cachePolicy().cells();
        SourceCellReader reader = new SourceCellReader(providerCube, cellSource, queryContext(execution),
                keep ? cellCache : null);
        reader.capabilities(capabilities);
        reader.batchSize(getConfig().cellBatchSize());
        return reader;
    }

    /**
     * The reader of an evaluator that belongs to no result, so that nobody evaluates twice for it: a
     * cell that is not known is fetched on the spot.
     */
    private CellReader immediateReader(RuntimeEvaluatorRoot root) {
        Cube cube = root.cube();
        if (!(cube instanceof RuntimeCube providerCube)) {
            return cellReader;
        }
        // the cube's policy holds here as in an execution: a cube that keeps no cells reads them anew
        SourceCellReader reader = new SourceCellReader(providerCube, cellSource,
                QueryContext.UNBOUNDED,
                providerCube.cachePolicy().cells() ? cellCache : null);
        reader.capabilities(capabilities);
        return new CellReader() {
            @Override
            public CellValue get(Evaluator evaluator) {
                CellValue value = reader.get(evaluator);
                if (value == NotLoaded.INSTANCE) {
                    reader.loadPending();
                    value = reader.get(evaluator);
                }
                return value;
            }

            @Override
            public int getMissCount() {
                return reader.getMissCount();
            }

            @Override
            public boolean isDirty() {
                return false;
            }
        };
    }

    /** The running query as a source sees it (see {@link QueryContexts#of}). */
    QueryContext queryContext(
            Execution execution) {
        return QueryContexts.of(execution);
    }

    /** The clock every moment of this context is read off; the machine's, unless the start named one. */
    public Clock clock() {
        return clock;
    }

    void clock(Clock value) {
        this.clock = value == null ? Clock.systemDefaultZone() : value;
    }

    private Evaluator evaluatorOver(RuntimeEvaluatorRoot root) {
        EvaluatorImpl evaluator = (EvaluatorImpl) EvaluatorImpl.create(root);
        root.slicerEvaluator(evaluator);
        evaluator.setCellReader(cellSource == null ? cellReader : immediateReader(root));
        return evaluator;
    }

    @Override
    public Evaluator createDummyEvaluator(Statement statement) {
        return createEvaluator(statement);
    }
}
