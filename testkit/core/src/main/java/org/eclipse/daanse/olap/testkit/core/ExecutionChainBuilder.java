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

import java.util.LinkedHashMap;
import java.util.Map;

import org.eclipse.daanse.olap.api.ContextConfig;
import org.eclipse.daanse.olap.api.catalog.CatalogReader;
import org.eclipse.daanse.olap.api.element.Cube;
import org.eclipse.daanse.olap.api.element.Hierarchy;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.result.CellReader;

/**
 * Describes a {@link FakeExecutionChain} from the settings and elements a test needs, for example
 * {@code Fake.evaluator().config("iterationLimit", 10).cube(cube).build()}.
 */
public final class ExecutionChainBuilder {

    private final Map<String, Object> settings = new LinkedHashMap<>();
    private final Map<Hierarchy, Member> context = new LinkedHashMap<>();
    private ContextConfig defaults;
    private Cube cube;
    private CatalogReader catalogReader;
    private CellReader cellReader;
    private int cancelAfterChecks = -1;
    private final Map<String, Object> properties = new LinkedHashMap<>();

    ExecutionChainBuilder() {
    }

    /**
     * Sets one configuration value; the key is the name of the {@link ContextConfig} getter.
     */
    public ExecutionChainBuilder config(String key, Object value) {
        settings.put(key, FakeExecutionChain.ConfigValues.checked(key, value));
        return this;
    }

    /**
     * Answers every configuration value not set with {@link #config(String, Object)} from the given config.
     */
    public ExecutionChainBuilder defaults(ContextConfig config) {
        this.defaults = config;
        return this;
    }

    /**
     * Sets the cube; its hierarchies start on their default members, and a {@link FakeCube} also
     * lends its {@link FakeCube#catalogReader() catalog reader} unless another one is given.
     */
    public ExecutionChainBuilder cube(Cube value) {
        this.cube = value;
        for (Hierarchy hierarchy : value.getHierarchies()) {
            context.putIfAbsent(hierarchy, hierarchy.getDefaultMember());
        }
        return this;
    }

    /**
     * Sets the catalog reader of evaluator, query, statement and connection; a
     * {@link RecordingCatalogReader} also answers the context of the chain.
     */
    public ExecutionChainBuilder catalogReader(CatalogReader value) {
        this.catalogReader = value;
        return this;
    }

    /**
     * Sets the cell reader behind {@code evaluateCurrent}.
     */
    public ExecutionChainBuilder cellReader(CellReader value) {
        this.cellReader = value;
        return this;
    }

    /**
     * Puts the given members into the starting context of the evaluator.
     */
    public ExecutionChainBuilder context(Member... members) {
        for (Member member : members) {
            context.put(member.getHierarchy(), member);
        }
        return this;
    }

    /**
     * Lets the given number of cancel checks pass; every further check throws.
     */
    /**
     * A property the evaluator answers {@code getProperty} with. Only what is declared here is answered;
     * asking for anything else is still refused, so a test that forgot to say what the context carries
     * hears it rather than reading a default.
     */
    public ExecutionChainBuilder property(String name, Object value) {
        properties.put(name, value);
        return this;
    }

    public ExecutionChainBuilder cancelAfterChecks(int checks) {
        this.cancelAfterChecks = checks;
        return this;
    }

    /**
     * Makes the very first cancel check throw.
     */
    public ExecutionChainBuilder cancelled() {
        return cancelAfterChecks(0);
    }

    /**
     * @return the evaluator at the head of a new chain
     */
    public FakeEvaluator build() {
        return buildChain().evaluator();
    }

    /**
     * @return a new chain, to reach any of its links
     */
    public FakeExecutionChain buildChain() {
        CatalogReader reader = catalogReader;
        if (reader == null && cube instanceof FakeCube fake) {
            reader = fake.catalogReader();
        }
        return new FakeExecutionChain(settings, defaults, cube, reader, cellReader, cancelAfterChecks, context, properties);
    }
}
