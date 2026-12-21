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
package org.eclipse.daanse.olap.itests.common.evaluator;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.util.LinkedHashMap;
import java.util.Map;

import org.eclipse.daanse.olap.api.calc.Calc;
import org.eclipse.daanse.olap.api.catalog.CatalogReader;
import org.eclipse.daanse.olap.api.element.Hierarchy;
import org.eclipse.daanse.olap.api.element.Level;
import org.eclipse.daanse.olap.api.evaluator.Evaluator;
import org.eclipse.daanse.olap.evaluator.EvaluatorImpl;
import org.eclipse.daanse.olap.evaluator.EvaluatorRoot;
import org.eclipse.daanse.olap.testkit.core.Fake;
import org.eclipse.daanse.olap.testkit.core.FakeCube;
import org.eclipse.daanse.olap.testkit.core.FakeExecutionChain;
import org.eclipse.daanse.olap.testkit.core.RecordingCatalogReader;

/**
 * A real evaluator over a fake cube whose hierarchies each carry an All member and two leaves, for example
 * {@code ContextStack over = ContextStack.of("Geo", "Time"); over.evaluator().setContext(over.leaf("Geo", 0));}.
 */
final class ContextStack {

    private final FakeCube cube;
    private final FakeExecutionChain chain;
    private final Map<Hierarchy, ContextMember> defaults = new LinkedHashMap<>();
    private final Map<String, ContextMember[]> leaves = new LinkedHashMap<>();
    private final Root root;
    private final EvaluatorImpl evaluator;

    private ContextStack(int cancelAfterChecks, String... hierarchyNames) {
        var builder = Fake.cube("Sales").measures("Amount");
        for (String hierarchyName : hierarchyNames) {
            builder.hierarchy(Fake.hierarchy(hierarchyName).withAll().level("Leaf").members("x", "y"));
        }
        this.cube = builder.build();
        for (Hierarchy hierarchy : cube.getHierarchies()) {
            Level level = hierarchy.getLevels().get(hierarchy.getLevels().size() - 1);
            boolean measures = hierarchy.getDimension().isMeasures();
            ContextMember head = measures ? ContextMember.leaf(level, null, "Amount") : ContextMember.all(level);
            defaults.put(hierarchy, head);
            leaves.put(hierarchy.getName(), new ContextMember[] {
                    ContextMember.leaf(level, measures ? null : head, hierarchy.getName() + " x"),
                    ContextMember.leaf(level, measures ? null : head, hierarchy.getName() + " y") });
        }
        this.chain = Fake.evaluator().cube(cube).catalogReader(defaultingReader(RecordingCatalogReader.of(cube)))
                .config("enableNativeNonEmpty", false).config("enableNativeCrossJoin", false)
                .config("solveOrderMode", "ABSOLUTE").config("iterationLimit", 100)
                .cancelAfterChecks(cancelAfterChecks).buildChain();
        this.root = new Root(chain);
        this.evaluator = new EvaluatorImpl(root);
        root.slicer(evaluator);
    }

    /** A stack over hierarchies of these names, beside the measures hierarchy. */
    static ContextStack of(String... hierarchyNames) {
        return new ContextStack(-1, hierarchyNames);
    }

    /** The same, but the given number of cancel checks pass and every further one throws. */
    static ContextStack cancellingAfter(int checks, String... hierarchyNames) {
        return new ContextStack(checks, hierarchyNames);
    }

    EvaluatorImpl evaluator() {
        return evaluator;
    }

    EvaluatorRoot root() {
        return root;
    }

    FakeExecutionChain chain() {
        return chain;
    }

    Hierarchy hierarchy(String name) {
        return cube.hierarchy(name);
    }

    ContextMember all(String hierarchyName) {
        return defaults.get(cube.hierarchy(hierarchyName));
    }

    ContextMember leaf(String hierarchyName, int index) {
        return leaves.get(hierarchyName)[index];
    }

    private CatalogReader defaultingReader(RecordingCatalogReader recording) {
        return (CatalogReader) Proxy.newProxyInstance(CatalogReader.class.getClassLoader(),
                new Class<?>[] { CatalogReader.class }, (proxy, method, args) -> {
                    if (method.getName().equals("getHierarchyDefaultMember")) {
                        return defaults.get(args[0]);
                    }
                    try {
                        return method.invoke(recording, args);
                    } catch (InvocationTargetException e) {
                        throw e.getCause();
                    }
                });
    }

    /** The root a result would own, reduced to what an evaluator asks of it. */
    private static final class Root extends EvaluatorRoot {

        private EvaluatorImpl slicer;

        private Root(FakeExecutionChain chain) {
            super(chain.execution());
        }

        private void slicer(EvaluatorImpl value) {
            this.slicer = value;
        }

        @Override
        public EvaluatorImpl slicerEvaluator() {
            return slicer;
        }

        @Override
        public Object evaluateExpression(Calc<?> calc, EvaluatorImpl slicerEvaluator, Evaluator contextEvaluator) {
            return calc.evaluate(contextEvaluator == null ? slicerEvaluator : contextEvaluator);
        }
    }
}
