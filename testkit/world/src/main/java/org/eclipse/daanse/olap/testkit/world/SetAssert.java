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

import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;

import java.util.List;

import org.eclipse.daanse.olap.api.connection.Connection;
import org.eclipse.daanse.olap.common.Util;
import org.eclipse.daanse.olap.testkit.result.AxisView;
import org.eclipse.daanse.olap.testkit.result.FailureAssert;
import org.eclipse.daanse.olap.testkit.result.MdxRun;
import org.eclipse.daanse.olap.testkit.result.QueryOutcome;
import org.opentest4j.AssertionFailedError;

/**
 * Assertions on the members of an MDX set, read as the columns of a query over the only cube of a world.
 *
 * <pre>{@code
 * SetAssert.thatSet(world, "[Store].[DE].Children").isNamed("Berlin", "Jena");
 * }</pre>
 */
public final class SetAssert {

    private final World world;
    private final Connection connection;
    private final String set;
    private String cube;
    private String slicer;

    private SetAssert(World world, Connection connection, String set) {
        this.world = world;
        this.connection = connection;
        this.set = set;
    }

    public static SetAssert thatSet(World world, String set) {
        return new SetAssert(world, world.connection(), set);
    }

    /** The set as a connection with these roles sees it. */
    public static SetAssert thatSet(World world, String set, String... roles) {
        return new SetAssert(world, world.connection(roles), set);
    }

    /** The cube the set is read in, when the world has more than one. */
    public SetAssert inCube(String cubeName) {
        this.cube = cubeName;
        return this;
    }

    /** A slicer the set is read under, such as {@code "[Store].[DE]"}. */
    public SetAssert where(String tuple) {
        this.slicer = tuple;
        return this;
    }

    private String mdx() {
        String from = cube != null ? cube : world.cube(null).getName();
        return "SELECT " + set + " ON 0 FROM " + Util.quoteMdxIdentifier(from)
                + (slicer == null ? "" : " WHERE " + slicer);
    }

    private QueryOutcome run() {
        return MdxRun.on(connection).mdx(mdx()).execute();
    }

    private AxisView positions() {
        QueryOutcome outcome = run();
        assertThatMdx(outcome).succeeded().columns();
        return outcome.view().orElseThrow().axis(0).orElseThrow();
    }

    /** The positions of the set, each written as the unique names of its members joined by a comma. */
    public SetAssert is(String... uniqueNames) {
        List<String> actual = Texts.uniqueNames(positions());
        if (!actual.equals(List.of(uniqueNames))) {
            throw Texts.mismatch("the set " + set, List.of(uniqueNames), actual);
        }
        return this;
    }

    /** The positions of the set by name; a tuple is written with its names joined by {@code " / "}. */
    public SetAssert isNamed(String... names) {
        List<String> actual = positions().names();
        if (!actual.equals(List.of(names))) {
            throw Texts.mismatch("the set " + set, List.of(names), actual);
        }
        return this;
    }

    public SetAssert isEmpty() {
        return is();
    }

    public SetAssert hasSize(int size) {
        List<String> actual = Texts.uniqueNames(positions());
        if (actual.size() != size) {
            throw new AssertionFailedError("the set " + set + " has " + actual.size() + " positions, not " + size
                    + ":\n  " + String.join("\n  ", actual), size, actual.size());
        }
        return this;
    }

    /** The set cannot be read. */
    public FailureAssert fails() {
        QueryOutcome outcome = run();
        if (outcome.succeeded()) {
            throw new AssertionFailedError("expected the set " + set + " to fail, it is\n  "
                    + String.join("\n  ", Texts.uniqueNames(outcome.view().orElseThrow().axis(0).orElseThrow())));
        }
        return assertThatMdx(outcome).failed();
    }
}
