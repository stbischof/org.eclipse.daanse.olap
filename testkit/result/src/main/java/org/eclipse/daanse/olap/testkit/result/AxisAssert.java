/*
 * Copyright (c) 2026 Contributors to the Eclipse Foundation.
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 */
package org.eclipse.daanse.olap.testkit.result;

import java.util.List;

/**
 * Checks on one axis of a result: size, position names, unique names, hierarchies and single positions, for
 * example {@code assertThatMdx(run).rows().hasNames("Berlin", "Jena").hierarchies().are("[Store].[Store]")}.
 */
public class AxisAssert {

    final Checks checks;
    final AxisView axis;

    AxisAssert(Checks checks, AxisView axis) {
        this.checks = checks;
        this.axis = axis;
    }

    public AxisAssert hasSize(int expected) {
        if (axis != null && axis.size() != expected) {
            checks.other(axis.name() + ": expected " + expected + " positions but has " + axis.size() + " "
                    + axis.names(), expected, axis.size());
        }
        return this;
    }

    public AxisAssert isEmpty() {
        return hasSize(0);
    }

    /**
     * Fails unless the positions have exactly these names, in order; a tuple is named {@code "Berlin / 2024"}.
     */
    public AxisAssert hasNames(String... expected) {
        if (axis != null && !axis.names().equals(List.of(expected))) {
            checks.other(axis.name() + ": expected names " + List.of(expected) + " but was " + axis.names(),
                    List.of(expected), axis.names());
        }
        return this;
    }

    /**
     * Fails unless the positions have exactly these unique names, in order; a tuple joins them by {@code " / "}.
     */
    public AxisAssert hasUniqueNames(String... expected) {
        if (axis != null && !axis.uniqueNames().equals(List.of(expected))) {
            checks.other(axis.name() + ": expected unique names " + List.of(expected) + " but was "
                    + axis.uniqueNames(), List.of(expected), axis.uniqueNames());
        }
        return this;
    }

    /**
     * @return the checks on the hierarchies of the axis
     */
    public Hierarchies hierarchies() {
        return new Hierarchies();
    }

    /**
     * @return the checks on the position of this index, counted from 0
     */
    public PositionAssert position(int index) {
        if (axis == null) {
            return new PositionAssert(checks, null, null);
        }
        if (index < 0 || index >= axis.size()) {
            checks.other(axis.name() + ": no position " + index + ", the axis has " + axis.size() + " "
                    + axis.names(), null, null);
            return new PositionAssert(checks, null, null);
        }
        return new PositionAssert(checks, axis.name() + " position " + index, axis.position(index));
    }

    /**
     * The hierarchies of an axis, for example {@code rows().hierarchies().are("[Store].[Store]", "Time")}.
     */
    public final class Hierarchies {

        private Hierarchies() {
        }

        /**
         * Fails unless the axis has exactly these hierarchies, each named by unique name or name.
         */
        public AxisAssert are(String... expected) {
            if (axis == null) {
                return AxisAssert.this;
            }
            List<MemberView> first = axis.positions().isEmpty() ? List.of() : axis.position(0).members();
            boolean same = first.size() == expected.length;
            for (int i = 0; same && i < expected.length; i++) {
                same = expected[i].equals(first.get(i).hierarchyUniqueName())
                        || expected[i].equals(first.get(i).hierarchyName());
            }
            if (!same) {
                checks.other(axis.name() + ": expected hierarchies " + List.of(expected) + " but was "
                        + axis.hierarchies(), List.of(expected), axis.hierarchies());
            }
            return AxisAssert.this;
        }
    }
}
