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

import org.eclipse.daanse.olap.runtime.RuntimeBinder;
import org.eclipse.daanse.olap.runtime.RuntimeCatalog;
import org.eclipse.daanse.olap.runtime.RuntimeCellCache;
import org.eclipse.daanse.olap.runtime.RuntimeCube;

import java.util.Objects;

import org.eclipse.daanse.mdx.parser.api.MdxParserProvider;
import org.eclipse.daanse.olap.api.function.FunctionService;
import org.eclipse.daanse.olap.metadata.model.CatalogDef;
import org.eclipse.daanse.olap.provider.api.spi.CellSource;
import org.eclipse.daanse.olap.provider.api.spi.MemberSource;
import org.eclipse.daanse.olap.provider.api.spi.QueryContext;

/**
 * Starts a context over a catalog description and the sources of its data.
 *
 * <pre>{@code
 * ProviderContext context = OlapProvider.context(catalogDef)
 *     .members(memberSource)
 *     .cells(cellSource)
 *     .functions(functionService)
 *     .parser(parserProvider)
 *     .start();
 * Connection connection = context.getConnectionWithDefaultRole();
 * }</pre>
 */
public final class OlapProvider {

    private OlapProvider() {
    }

    public static Starter context(CatalogDef catalog) {
        return new Starter(catalog);
    }

    public static final class Starter {

        private final CatalogDef catalog;
        private MemberSource members;
        private CellSource cells;
        private FunctionService functions;
        private MdxParserProvider parser;
        private org.eclipse.daanse.dmv.parser.api.DmvParserProvider dmvParser;
        private org.eclipse.daanse.olap.provider.api.spi.AccessSource access;
        private org.eclipse.daanse.olap.provider.api.spi.ProviderCapabilities capabilities;
        private long maxCachedCells;
        private final java.util.Map<String, org.eclipse.daanse.olap.api.aggregator.Aggregator> aggregators =
                new java.util.LinkedHashMap<>();
        private org.eclipse.daanse.olap.provider.api.spi.DrillThroughSource drillThrough;
        private org.eclipse.daanse.olap.provider.api.spi.WritebackSink writeback;
        private org.eclipse.daanse.olap.evaluator.NativeEvaluatorFactory nativeEvaluator;
        private final java.util.Map<String, Object> config = new java.util.LinkedHashMap<>();
        private org.eclipse.daanse.olap.api.monitor.EventBus events;
        private java.time.Clock clock;

        Starter(CatalogDef catalog) {
            this.catalog = Objects.requireNonNull(catalog, "catalog");
        }

        public Starter members(MemberSource source) {
            this.members = source;
            return this;
        }

        public Starter cells(CellSource source) {
            this.cells = source;
            return this;
        }

        public Starter functions(FunctionService functionService) {
            this.functions = functionService;
            return this;
        }

        /** What the sources do themselves; by default a source that implements the interface is asked. */
        public Starter capabilities(org.eclipse.daanse.olap.provider.api.spi.ProviderCapabilities value) {
            this.capabilities = value;
            return this;
        }

        /** The upper bound of cells kept across queries; {@code 0} for the default. */
        public Starter maxCachedCells(long cells) {
            this.maxCachedCells = cells;
            return this;
        }

        /**
         * An aggregator of your own, for measures that name it. The engine uses it to aggregate over sets
         * and to roll cells up; the cell source still delivers the aggregated cells.
         */
        public Starter aggregator(String name, org.eclipse.daanse.olap.api.aggregator.Aggregator aggregator) {
            aggregators.put(name, aggregator);
            return this;
        }

        /** The source of the rows behind a cell; by default the cell source, when it offers them. */
        public Starter drillThrough(org.eclipse.daanse.olap.provider.api.spi.DrillThroughSource source) {
            this.drillThrough = source;
            return this;
        }

        /** The sink of written cell values; by default the cell source, when it takes them. */
        public Starter writeback(org.eclipse.daanse.olap.provider.api.spi.WritebackSink sink) {
            this.writeback = sink;
            return this;
        }

        /**
         * A setting of the engine under the key its configuration reads, such as {@code "resultLimit"};
         * the context has it from the start, the MDX of the description is checked with it.
         */
        public Starter config(String key, Object value) {
            config.put(Objects.requireNonNull(key, "key"), Objects.requireNonNull(value, "value"));
            return this;
        }

        /**
         * Where the events of connections, statements and executions go; without one they are
         * written to the log, as they were before anybody asked for them.
         */
        public Starter events(org.eclipse.daanse.olap.api.monitor.EventBus bus) {
            this.events = bus;
            return this;
        }

        /**
         * The clock the context reads the moment off when it tells a source how long the running
         * query still has; without one it reads the machine's clock.
         */
        public Starter clock(java.time.Clock value) {
            this.clock = value;
            return this;
        }

        /** Where roles come from that the description does not have, such as one per tenant. */
        public Starter access(org.eclipse.daanse.olap.provider.api.spi.AccessSource source) {
            this.access = source;
            return this;
        }

        /**
         * Who computes a set natively, instead of the engine: a factory the set functions of the engine ask
         * before they compute. Without one they compute every set themselves, which is what a provider over
         * plain rows wants.
         */
        public Starter nativeEvaluator(org.eclipse.daanse.olap.evaluator.NativeEvaluatorFactory factory) {
            this.nativeEvaluator = factory;
            return this;
        }

        /** Without a parser the context serves metadata only and the MDX of the description stays unchecked. */
        public Starter parser(MdxParserProvider parserProvider) {
            this.parser = parserProvider;
            return this;
        }

        /** Without a DMV parser a SELECT against a $SYSTEM table is refused as unparsable. */
        public Starter dmvParser(org.eclipse.daanse.dmv.parser.api.DmvParserProvider dmvParserProvider) {
            this.dmvParser = dmvParserProvider;
            return this;
        }

        /**
         * Binds the description and checks its MDX.
         *
         * @throws IllegalStateException when a source is missing or some MDX of the description does
         *                               not resolve
         */
        public ProviderContext start() {
            if (members == null || cells == null) {
                throw new IllegalStateException("A provider context needs a member source and a cell source");
            }
            // the member source sees the running query as the cell source does - its cancel and its deadline;
            // it got UNBOUNDED, so a query cancelled while its members were read waited for the source.
            // Bound after the context exists; outside an execution nothing runs out.
            java.util.concurrent.atomic.AtomicReference<ProviderContext> started =
                    new java.util.concurrent.atomic.AtomicReference<>();
            RuntimeBinder binder = new RuntimeBinder(catalog, members, () -> {
                org.eclipse.daanse.olap.api.execution.ExecutionContext running =
                        org.eclipse.daanse.olap.api.execution.ExecutionContext.currentOrNull();
                org.eclipse.daanse.olap.api.execution.Execution execution =
                        running == null ? null : running.getExecution();
                ProviderContext owner = started.get();
                return owner == null || execution == null ? QueryContext.UNBOUNDED : owner.queryContext(execution);
            });
            aggregators.forEach(binder::aggregator);
            RuntimeCatalog bound = binder.bind();
            ProviderContext context = ProviderContext.over(bound, binder.functions(functions), parser, null,
                    events);
            started.set(context);
            context.clock(clock);
            config.forEach(context::putConfigValue);
            context.cellSource(cells);
            context.dmvParser(dmvParser);
            org.eclipse.daanse.olap.provider.api.spi.ProviderCapabilities does = capabilities != null ? capabilities
                    : cells instanceof org.eclipse.daanse.olap.provider.api.spi.ProviderCapabilities own ? own
                            // a member source that says what it can is heard as well
                            : members instanceof org.eclipse.daanse.olap.provider.api.spi.ProviderCapabilities fromMembers ? fromMembers
                            : org.eclipse.daanse.olap.provider.api.spi.ProviderCapabilities.DEFAULT;
            context.capabilities(does);
            context.drillThroughSource(drillThrough != null ? drillThrough
                    : cells instanceof org.eclipse.daanse.olap.provider.api.spi.DrillThroughSource own2 ? own2 : null);
            context.nativeEvaluatorFactory(nativeEvaluator);
            context.writebackSink(writeback != null ? writeback
                    : cells instanceof org.eclipse.daanse.olap.provider.api.spi.WritebackSink own3 ? own3 : null);
            if (!does.managesOwnCellCache()) {
                context.cellCache(new RuntimeCellCache(maxCachedCells));
            }
            // one object that is member and cell source at once is bound once
            for (Object source : members == cells ? new Object[] { members } : new Object[] { members, cells }) {
                if (source instanceof org.eclipse.daanse.olap.provider.api.spi.Invalidation.Aware aware) {
                    aware.bind(context.invalidation());
                }
            }
            if (parser != null && functions != null) {
                binder.compile(bound, context.getConnectionWithDefaultRole());
            }
            binder.bindRoles(bound, context.getConfig().ignoreInvalidMembers());
            for (org.eclipse.daanse.olap.api.element.Cube cube : bound.getCubes()) {
                if (cube instanceof RuntimeCube own) {
                    own.loaded();
                }
            }
            resolveCachePolicies(bound, context);
            if (access != null) {
                org.eclipse.daanse.olap.provider.api.spi.AccessSource source = access;
                bound.roleSource(name -> source.role(name).map(def -> binder.role(bound, def)).orElse(null));
            }
            return context;
        }

        /**
         * What a cube keeps: the description says it at the cube, the catalog may say it again as a tag,
         * and whoever says off wins - the same direction the kill switch of the configuration takes.
         */
        private static void resolveCachePolicies(RuntimeCatalog catalog, ProviderContext context) {
            for (org.eclipse.daanse.olap.api.element.Cube cube : catalog.getCubes()) {
                if (!(cube instanceof RuntimeCube own)) {
                    continue;
                }
                org.eclipse.daanse.olap.cache.CachePolicy tagged = org.eclipse.daanse.olap.cache.CachePolicy
                        .resolve(catalog.getMetaData(), own.getMetaData(), context.getConfig());
                org.eclipse.daanse.olap.metadata.model.CachePolicyDef declared =
                        own.binding() instanceof org.eclipse.daanse.olap.metadata.model.PhysicalCubeDef def
                                ? def.cachePolicy()
                                : org.eclipse.daanse.olap.metadata.model.CachePolicyDef.DEFAULT;
                own.cachePolicy(new org.eclipse.daanse.olap.cache.CachePolicy(
                        tagged.members() && declared.members(), tagged.cells() && declared.cells(),
                        tagged.nativeSets(), tagged.levelPreCacheThreshold()));
            }
        }
    }
}
