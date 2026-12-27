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
package org.eclipse.daanse.olap.core;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.withSettings;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.Consumer;
import java.util.stream.Stream;

import org.assertj.core.api.Assertions;
import org.eclipse.daanse.olap.api.agg.OlapAggregationManager;
import org.eclipse.daanse.olap.api.cache.CatalogCache;
import org.eclipse.daanse.olap.api.result.ResultShepherd;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.InOrder;

/**
 * What a context does when it shuts down, and what it refuses afterwards. The context is the base class with
 * its real methods and nothing behind them but the three parts it tears down.
 */
class AShutDownContextTest {

    @SuppressWarnings("unchecked")
    private static AbstractBasicContext<?> context() {
        return mock(AbstractBasicContext.class, withSettings().defaultAnswer(CALLS_REAL_METHODS));
    }

    @Test
    void theCatalogCacheGoesFirstThenTheAggregationManagerThenTheShepherd() {
        AbstractBasicContext<?> context = context();
        context.catalogCache = mock(CatalogCache.class);
        context.aggMgr = mock(OlapAggregationManager.class);
        context.shepherd = mock(ResultShepherd.class);

        context.shutdown();

        InOrder order = inOrder(context.catalogCache, context.aggMgr, context.shepherd);
        order.verify(context.catalogCache).clear();
        order.verify(context.aggMgr).shutdown();
        order.verify(context.shepherd).shutdown();
    }

    @Test
    void aPartTheContextDoesNotHaveIsSkipped() {
        AbstractBasicContext<?> context = context();
        context.shepherd = mock(ResultShepherd.class);

        assertThatCode(context::shutdown).doesNotThrowAnyException();
        inOrder(context.shepherd).verify(context.shepherd).shutdown();
    }

    static Stream<Arguments> refusals() {
        return Stream.of(
                Arguments.of("addConnection", (Consumer<AbstractBasicContext<?>>) c -> ((AbstractBasicContext) c).addConnection(null)),
                Arguments.of("addStatement", (Consumer<AbstractBasicContext<?>>) c -> c.addStatement(null)),
                Arguments.of("getResultShepherd", (Consumer<AbstractBasicContext<?>>) AbstractBasicContext::getResultShepherd),
                Arguments.of("getAggregationManager", (Consumer<AbstractBasicContext<?>>) AbstractBasicContext::getAggregationManager),
                Arguments.of("getMonitor", (Consumer<AbstractBasicContext<?>>) AbstractBasicContext::getMonitor),
                Arguments.of("a second shutdown", (Consumer<AbstractBasicContext<?>>) AbstractBasicContext::shutdown));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("refusals")
    @SuppressWarnings("rawtypes")
    void afterTheShutdownEachCallSaysTheServerIsShutDown(String call, Consumer<AbstractBasicContext<?>> calling) {
        AbstractBasicContext<?> context = context();
        context.shutdown();

        assertThatThrownBy(() -> calling.accept(context)).hasMessage(AbstractBasicContext.SERVER_ALREADY_SHUTDOWN);
    }

    /**
     * Forgetting a connection or a statement after the shutdown is no new work and passes quietly: the catalogs' own
     * connections close while the context shuts down, and refusing them left their clean-up undone.
     */
    @Test
    @SuppressWarnings({ "rawtypes", "unchecked" })
    void afterTheShutdownForgettingAConnectionOrAStatementPassesQuietly() {
        AbstractBasicContext<?> context = context();
        context.shutdown();

        assertThatCode(() -> ((AbstractBasicContext) context).removeConnection(null)).doesNotThrowAnyException();
        assertThatCode(() -> context.removeStatement(null)).doesNotThrowAnyException();
        Assertions.assertThat(context.isShutdown()).isTrue();
    }

    /** Every context gets an id of its own in the JVM, also when many are made at once. */
    @Test
    void everyContextHasAnIdOfItsOwn() throws Exception {
        Set<Long> ids = ConcurrentHashMap.newKeySet();
        ExecutorService pool = Executors.newFixedThreadPool(8);
        try {
            List<Future<?>> made = new ArrayList<>();
            for (int i = 0; i < 200; i++) {
                made.add(pool.submit(() -> ids.add(madeContext().getId())));
            }
            for (Future<?> one : made) {
                one.get();
            }
        } finally {
            pool.shutdownNow();
        }
        Assertions.assertThat(ids).hasSize(200);
    }

    @SuppressWarnings("unchecked")
    private static AbstractBasicContext<?> madeContext() {
        return mock(AbstractBasicContext.class, withSettings().useConstructor().defaultAnswer(CALLS_REAL_METHODS));
    }
}
