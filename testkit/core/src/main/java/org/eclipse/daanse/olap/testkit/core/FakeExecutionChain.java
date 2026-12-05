/*
 * Copyright (c) 2026 Contributors to the Eclipse Foundation.
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 */
package org.eclipse.daanse.olap.testkit.core;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;

import org.eclipse.daanse.olap.api.Context;
import org.eclipse.daanse.olap.api.ContextConfig;
import org.eclipse.daanse.olap.api.catalog.CatalogReader;
import org.eclipse.daanse.olap.api.connection.Connection;
import org.eclipse.daanse.olap.api.element.Cube;
import org.eclipse.daanse.olap.api.element.Hierarchy;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.execution.Execution;
import org.eclipse.daanse.olap.api.execution.QueryCanceledException;
import org.eclipse.daanse.olap.api.execution.Statement;
import org.eclipse.daanse.olap.api.query.component.Query;
import org.eclipse.daanse.olap.api.result.CellReader;

/**
 * The chain Evaluator, Query, Statement, Execution, Connection, Context and ContextConfig as linked
 * fakes, each link answering only the way to the next one, for example
 * {@code Fake.evaluator().config("checkCancelOrTimeoutInterval", 3).buildChain().execution()}.
 */
public final class FakeExecutionChain {

    private final Map<String, Object> settings;
    private final ContextConfig defaults;
    private final Cube cube;
    private final CatalogReader catalogReader;
    private final CellReader cellReader;
    private final int cancelAfterChecks;
    private final Map<String, Object> properties;
    /** The properties the evaluator was told to carry, by name. */
    Map<String, Object> properties() {
        return properties;
    }

    private final AtomicInteger checks = new AtomicInteger();
    private final ContextConfig config;
    private final Context<?> context;
    private final Connection connection;
    private final Statement statement;
    private final Execution execution;
    private final Query query;
    private final FakeEvaluator evaluator;

    FakeExecutionChain(Map<String, Object> settings, ContextConfig defaults, Cube cube, CatalogReader catalogReader,
            CellReader cellReader, int cancelAfterChecks, Map<Hierarchy, Member> initialContext,
            Map<String, Object> properties) {
        this.settings = Collections.synchronizedMap(new LinkedHashMap<>(settings));
        this.defaults = defaults;
        this.cube = cube;
        this.catalogReader = catalogReader;
        this.cellReader = cellReader;
        this.cancelAfterChecks = cancelAfterChecks;
        // not Map.copyOf: a property may be declared as null, and null is an answer too
        this.properties = Collections.unmodifiableMap(new LinkedHashMap<>(properties));
        this.config = configProxy();
        this.context = Refusing.proxy(Context.class, "the fake context", Map.of(
                "getConfig", args -> config,
                "getConfigValue", args -> this.settings.getOrDefault((String) args[0], args[1]),
                "getName", args -> "fake context"));
        this.connection = Refusing.proxy(Connection.class, "the fake connection", Map.of(
                "getContext", args -> context,
                "getCatalogReader", args -> requiredCatalogReader(),
                "getId", args -> 1L));
        this.statement = Refusing.proxy(Statement.class, "the fake statement", Map.of(
                "getQuery", args -> query(),
                "getCurrentExecution", args -> execution(),
                "getDaanseConnection", args -> connection,
                "getConnection", args -> connection,
                "getCatalogReader", args -> requiredCatalogReader(),
                "getId", args -> 1L));
        this.execution = Refusing.proxy(Execution.class, "the fake execution", Map.of(
                "getDaanseStatement", args -> statement,
                "checkCancelOrTimeout", args -> checkCancelOrTimeout(),
                "isCancelOrTimeout", args -> isCancelled(),
                "getId", args -> 1L));
        this.query = Refusing.proxy(Query.class, "the fake query", Map.of(
                "getStatement", args -> statement,
                "getConnection", args -> connection,
                "getCube", args -> cube().orElseThrow(() -> missing("cube")),
                "getCatalogReader", args -> requiredCatalogReader()));
        if (catalogReader instanceof RecordingCatalogReader recording) {
            recording.withContext(context);
        }
        this.evaluator = new FakeEvaluator(this, new CallLog(), initialContext);
    }

    private CatalogReader requiredCatalogReader() {
        return catalogReader().orElseThrow(() -> missing("catalogReader"));
    }

    private static UnsupportedOperationException missing(String option) {
        return new UnsupportedOperationException("the fake execution chain was built without a " + option
                + "; use Fake.evaluator()." + option + "(..)");
    }

    private Object checkCancelOrTimeout() {
        int count = checks.incrementAndGet();
        if (cancelAfterChecks >= 0 && count > cancelAfterChecks) {
            throw new QueryCanceledException("canceled by the fake execution at check " + count);
        }
        return null;
    }

    private boolean isCancelled() {
        return cancelAfterChecks >= 0 && checks.get() >= cancelAfterChecks;
    }

    private ContextConfig configProxy() {
        InvocationHandler handler = (proxy, method, args) -> {
            if (method.getDeclaringClass() == Object.class) {
                return switch (method.getName()) {
                case "equals" -> proxy == args[0];
                case "hashCode" -> System.identityHashCode(proxy);
                default -> "fake config " + settings;
                };
            }
            if (settings.containsKey(method.getName())) {
                return ConfigValues.convert(method, settings.get(method.getName()));
            }
            if (defaults != null) {
                return method.invoke(defaults, args);
            }
            if (method.isDefault()) {
                return InvocationHandler.invokeDefault(proxy, method, args);
            }
            throw new UnsupportedOperationException("ContextConfig." + method.getName()
                    + " is not configured; use config(\"" + method.getName() + "\", value) or defaults(..)");
        };
        return (ContextConfig) Proxy.newProxyInstance(ContextConfig.class.getClassLoader(),
                new Class<?>[] { ContextConfig.class }, handler);
    }

    /**
     * Changes a setting while the chain is in use; the next read of the config sees the new value.
     */
    public FakeExecutionChain configure(String key, Object value) {
        settings.put(key, ConfigValues.checked(key, value));
        return this;
    }

    /**
     * @return how often {@link Execution#checkCancelOrTimeout()} was called
     */
    public int checkCount() {
        return checks.get();
    }

    /**
     * @return the evaluator at the head of the chain
     */
    public FakeEvaluator evaluator() {
        return evaluator;
    }

    /**
     * @return the query the evaluator answers
     */
    public Query query() {
        return query;
    }

    /**
     * @return the statement of the query
     */
    public Statement statement() {
        return statement;
    }

    /**
     * @return the current execution of the statement
     */
    public Execution execution() {
        return execution;
    }

    /**
     * @return the connection of the statement
     */
    public Connection connection() {
        return connection;
    }

    /**
     * @return the context of the connection
     */
    public Context<?> context() {
        return context;
    }

    /**
     * @return the configuration of the context
     */
    public ContextConfig config() {
        return config;
    }

    Optional<Cube> cube() {
        return Optional.ofNullable(cube);
    }

    Optional<CatalogReader> catalogReader() {
        return Optional.ofNullable(catalogReader);
    }

    Optional<CellReader> cellReader() {
        return Optional.ofNullable(cellReader);
    }

    static final class ConfigValues {

        private ConfigValues() {
        }

        static Object checked(String key, Object value) {
            Method method;
            try {
                method = ContextConfig.class.getMethod(key);
            } catch (NoSuchMethodException e) {
                throw new IllegalArgumentException("ContextConfig has no setting named " + key, e);
            }
            convert(method, value);
            return value;
        }

        static Object convert(Method method, Object value) {
            Class<?> target = boxed(method.getReturnType());
            if (target.isInstance(value)) {
                return value;
            }
            if (value instanceof Number number) {
                if (target == Integer.class) {
                    return number.intValue();
                }
                if (target == Long.class) {
                    return number.longValue();
                }
                if (target == Double.class) {
                    return number.doubleValue();
                }
            }
            throw new IllegalArgumentException("ContextConfig." + method.getName() + " needs a "
                    + target.getSimpleName() + ", not " + value + " (" + value.getClass().getSimpleName() + ")");
        }

        private static Class<?> boxed(Class<?> type) {
            if (type == int.class) {
                return Integer.class;
            }
            if (type == long.class) {
                return Long.class;
            }
            if (type == double.class) {
                return Double.class;
            }
            if (type == boolean.class) {
                return Boolean.class;
            }
            return type;
        }
    }
}
