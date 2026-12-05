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
package org.eclipse.daanse.olap.testkit.world;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;

import org.eclipse.daanse.olap.api.connection.Connection;
import org.eclipse.daanse.olap.metadata.model.CatalogDef;
import org.eclipse.daanse.olap.provider.core.ProviderContext;
import org.eclipse.daanse.olap.provider.memory.MemoryStore;
import org.junit.jupiter.api.extension.AfterAllCallback;
import org.junit.jupiter.api.extension.AfterEachCallback;
import org.junit.jupiter.api.extension.BeforeAllCallback;
import org.junit.jupiter.api.extension.BeforeEachCallback;
import org.junit.jupiter.api.extension.ExtensionContext;
import org.junit.jupiter.api.extension.ParameterContext;
import org.junit.jupiter.api.extension.ParameterResolver;

/**
 * Starts a {@link World} for a test class, or a fresh one for every test, and hands the tests a
 * {@link Connection}, one with {@link Roles}, the {@link World}, its {@link ProviderContext} or its
 * {@link MemoryStore}.
 *
 * <pre>{@code
 * @RegisterExtension
 * static OlapExtension olap = OlapExtension.of(World.of(catalog, store -> store
 *     .fact("Sales").at("Store", "Berlin").value("Amount", 10).add()));
 *
 * @Test
 * void total(Connection connection) {
 *     MdxAssert.that(connection, "SELECT {[Measures].[Amount]} ON 0 FROM [Sales]").returnsCells(10);
 * }
 * }</pre>
 *
 * <p>The world of a class belongs to the class that registers the extension: its {@code @Nested} classes
 * share it, and only the end of that class closes it. A {@code @Nested} class that registers an extension of
 * its own has its own world, and its tests get their parameters from it.
 *
 * <p>The world handed to the extension only describes what it starts: the extension starts a world of its own
 * from it, so a test reads its world as a parameter or from {@link #world()}, and the description itself
 * refuses to start.
 */
public final class OlapExtension
        implements BeforeAllCallback, AfterAllCallback, BeforeEachCallback, AfterEachCallback, ParameterResolver {

    private static final ExtensionContext.Namespace NAMESPACE = ExtensionContext.Namespace
            .create(OlapExtension.class);

    private final World template;
    private final boolean eachTest;
    private World classWorld;
    private String owner;

    private OlapExtension(World template, boolean eachTest) {
        this.template = template.describesAnExtension();
        this.eachTest = eachTest;
    }

    /** One world for the class, over the catalog and a store that declares the members its facts name. */
    public static OlapExtension of(CatalogDef catalog, Consumer<MemoryStore> filling) {
        return of(World.of(catalog, filling));
    }

    /** One world for the class and its {@code @Nested} classes, started anew from the description. */
    public static OlapExtension of(World world) {
        return new OlapExtension(world, false);
    }

    /** A fresh world for every test, for tests that write, flush or count what the store is asked. */
    public static OlapExtension eachTest(World world) {
        return new OlapExtension(world, true);
    }

    @Override
    public synchronized void beforeAll(ExtensionContext extension) {
        if (!eachTest && classWorld == null) {
            classWorld = template.fresh();
            owner = extension.getUniqueId();
        }
    }

    @Override
    public synchronized void afterAll(ExtensionContext extension) {
        if (extension.getUniqueId().equals(owner)) {
            classWorld.close();
            classWorld = null;
            owner = null;
        }
    }

    @Override
    public void beforeEach(ExtensionContext extension) {
        if (eachTest || classWorld == null) {
            extension.getStore(NAMESPACE).put(this, template.fresh());
        }
    }

    @Override
    public void afterEach(ExtensionContext extension) {
        World world = extension.getStore(NAMESPACE).remove(this, World.class);
        if (world != null) {
            world.close();
        }
    }

    /** The world of the class; a test of an extension with a world for each test takes a {@link World}. */
    public World world() {
        if (classWorld == null) {
            throw new IllegalStateException("There is a world for each test; take it as a parameter of the test");
        }
        return classWorld;
    }

    /** A connection with the default role to the world of the class. */
    public Connection connection() {
        return world().connection();
    }

    private World world(ExtensionContext extension) {
        World world = extension.getStore(NAMESPACE).get(this, World.class);
        return world != null ? world : world();
    }

    @Override
    public boolean supportsParameter(ParameterContext parameter, ExtensionContext extension) {
        Class<?> type = parameter.getParameter().getType();
        boolean known = type == Connection.class || type == World.class || type == ProviderContext.class
                || type == MemoryStore.class;
        return known && isNearest(extension);
    }

    @Override
    public Object resolveParameter(ParameterContext parameter, ExtensionContext extension) {
        World world = world(extension);
        Class<?> type = parameter.getParameter().getType();
        if (type == Connection.class) {
            Optional<Roles> roles = parameter.findAnnotation(Roles.class);
            return roles.isPresent() ? world.connection(roles.get().value()) : world.connection();
        }
        return type == World.class ? world : type == ProviderContext.class ? world.context() : world.store();
    }

    /** Whether this extension is the one the innermost class of the test registers. */
    private boolean isNearest(ExtensionContext extension) {
        for (Class<?> type = extension.getTestClass().orElse(null); type != null; type = type.getEnclosingClass()) {
            List<Object> registered = registeredIn(type, extension);
            if (!registered.isEmpty()) {
                return registered.stream().anyMatch(candidate -> candidate == this);
            }
        }
        return true;
    }

    private static List<Object> registeredIn(Class<?> testClass, ExtensionContext extension) {
        List<Object> found = new ArrayList<>();
        for (Class<?> type = testClass; type != null && type != Object.class; type = type.getSuperclass()) {
            for (Field field : type.getDeclaredFields()) {
                if (OlapExtension.class.isAssignableFrom(field.getType())) {
                    value(field, testClass, extension).ifPresent(found::add);
                }
            }
        }
        return found;
    }

    private static Optional<Object> value(Field field, Class<?> testClass, ExtensionContext extension) {
        try {
            field.setAccessible(true);
            if (Modifier.isStatic(field.getModifiers())) {
                return Optional.ofNullable(field.get(null));
            }
            Optional<?> instance = extension.getTestInstances().flatMap(all -> all.findInstance(testClass));
            return instance.isPresent() ? Optional.ofNullable(field.get(instance.get())) : Optional.empty();
        } catch (IllegalAccessException | RuntimeException e) {
            throw new IllegalStateException("Cannot read the extension in " + field, e);
        }
    }
}
