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
package org.eclipse.daanse.olap.testkit.conformance;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.function.Supplier;

import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;

/**
 * Every promise of the contracts against one world, as a test of its own. Where a binding inherits a
 * contract to ask about one catalog, a sweep asks about many: a caller hands over a world per catalog
 * and gets one test per promise and catalog.
 *
 * <p>
 * The promises are gathered from the contracts themselves, so one written tomorrow is swept without
 * anyone adding it here. A promise that cannot be broken in a world still says so: it comes back
 * aborted, not passed.
 */
public final class ConformanceSweep {

    private ConformanceSweep() {
    }

    /** One test per promise of the element and query contracts, asked of this world. */
    public static List<DynamicTest> promises(String what, Supplier<ConformanceWorld> world) {
        List<DynamicTest> tests = new ArrayList<>();
        tests.addAll(of(what, CatalogContract.class, () -> new Elements(world.get())));
        tests.addAll(of(what, QueryContract.class, () -> new Queries(world.get())));
        return tests;
    }

    /** One test per promise about the way the data is asked for, of a world that counts. */
    public static List<DynamicTest> asking(String what, Supplier<CountingWorld> world) {
        return of(what, SourceContract.class, () -> new Asking(world.get()));
    }

    private static List<DynamicTest> of(String what, Class<?> contract, Supplier<Object> subject) {
        return Arrays.stream(contract.getDeclaredMethods())
                .filter(method -> method.isAnnotationPresent(Test.class))
                .sorted(Comparator.comparing(Method::getName))
                .map(method -> DynamicTest.dynamicTest(what + " · " + method.getName(), () -> {
                    method.setAccessible(true);
                    try {
                        method.invoke(subject.get());
                    } catch (InvocationTargetException wrapped) {
                        // an assertion, or an assumption that could not be met, is the answer itself
                        throw wrapped.getTargetException() instanceof Exception cause ? cause
                                : new IllegalStateException(wrapped.getTargetException());
                    }
                }))
                .toList();
    }

    private static final class Elements extends CatalogContract {
        private final ConformanceWorld world;

        Elements(ConformanceWorld world) {
            this.world = world;
        }

        @Override
        protected ConformanceWorld world() {
            return world;
        }
    }

    private static final class Queries extends QueryContract {
        private final ConformanceWorld world;

        Queries(ConformanceWorld world) {
            this.world = world;
        }

        @Override
        protected ConformanceWorld world() {
            return world;
        }
    }

    private static final class Asking extends SourceContract {
        private final CountingWorld world;

        Asking(CountingWorld world) {
            this.world = world;
        }

        @Override
        protected CountingWorld world() {
            return world;
        }
    }
}
