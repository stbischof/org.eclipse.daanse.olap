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
package org.eclipse.daanse.olap.core;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.withSettings;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;

import org.eclipse.daanse.olap.api.connection.Connection;
import org.eclipse.daanse.olap.api.execution.Statement;
import org.junit.jupiter.api.Test;

/**
 * A connection that closes asks its context for its statements while statements of other connections start and
 * end on other threads. The context answers with statements of that connection only, never with a hole and never
 * with a failure.
 */
class AConnectionIsAskedForItsStatementsWhileOthersComeAndGoTest {

    private static final int WRITERS = 4;
    private static final int READERS = 4;
    private static final int STATEMENTS = 8;
    private static final int ROUNDS = 2_000;

    @Test
    void theAnswerHoldsOnlyWholeStatementsOfTheConnectionAsked() throws Exception {
        AbstractBasicContext<Connection> context = context();
        Connection asked = connection(1);
        Connection other = connection(2);

        ExecutorService threads = Executors.newFixedThreadPool(WRITERS + READERS);
        try {
            CountDownLatch start = new CountDownLatch(1);
            List<Callable<String>> work = new ArrayList<>();
            for (int w = 0; w < WRITERS; w++) {
                Connection connection = w % 2 == 0 ? asked : other;
                List<Statement> own = IntStream.range(0, STATEMENTS).mapToObj(i -> statement(connection)).toList();
                work.add(() -> {
                    start.await();
                    for (int round = 0; round < ROUNDS; round++) {
                        own.forEach(context::addStatement);
                        own.forEach(context::removeStatement);
                    }
                    return null;
                });
            }
            for (int r = 0; r < READERS; r++) {
                work.add(() -> {
                    start.await();
                    for (int round = 0; round < ROUNDS; round++) {
                        for (Statement statement : context.getStatements(asked)) {
                            if (statement == null || statement.getDaanseConnection() != asked) {
                                return "round " + round + " answered " + statement;
                            }
                        }
                    }
                    return null;
                });
            }

            List<Future<String>> running = work.stream().map(threads::submit).toList();
            start.countDown();
            for (int t = 0; t < running.size(); t++) {
                String thread = t < WRITERS ? "writer " + t : "reader " + (t - WRITERS);
                assertThat(outcome(running.get(t))).as("%s while statements started and ended", thread)
                        .isEqualTo("done");
            }
        } finally {
            threads.shutdownNow();
        }
    }

    private static String outcome(Future<String> thread) throws Exception {
        try {
            String found = thread.get(60, TimeUnit.SECONDS);
            return found == null ? "done" : found;
        } catch (ExecutionException e) {
            return e.getCause().toString();
        }
    }

    @SuppressWarnings("unchecked")
    private static AbstractBasicContext<Connection> context() {
        AbstractBasicContext<Connection> context = mock(AbstractBasicContext.class,
                withSettings().useConstructor().defaultAnswer(CALLS_REAL_METHODS).stubOnly());
        context.eventBus = event -> {
        };
        return context;
    }

    // plain proxies, not mocks: a mock answers under a lock of its own, which would put the threads in a row

    private static Connection connection(long id) {
        return proxy(Connection.class, id, null);
    }

    private static Statement statement(Connection connection) {
        return proxy(Statement.class, 0L, connection);
    }

    private static <T> T proxy(Class<T> type, long id, Connection connection) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] { type },
                (proxy, method, args) -> switch (method.getName()) {
                case "getId" -> id;
                case "getDaanseConnection" -> connection;
                case "equals" -> proxy == args[0];
                case "hashCode" -> System.identityHashCode(proxy);
                case "toString" -> type.getSimpleName() + " " + id;
                default -> throw new UnsupportedOperationException(method.getName());
                }));
    }
}
