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

/**
 * Checks on one position of an axis, for example
 * {@code assertThatMdx(run).rows().position(1).member("[Time].[Time]").hasName("2024")}.
 */
public final class PositionAssert {

    private final Checks checks;
    private final String label;
    private final PositionView position;

    PositionAssert(Checks checks, String label, PositionView position) {
        this.checks = checks;
        this.label = label;
        this.position = position;
    }

    /**
     * Fails unless the position is named so; a tuple is named {@code "Berlin / 2024"}.
     */
    public PositionAssert hasNames(String expected) {
        if (position != null && !expected.equals(position.names())) {
            checks.other(label + ": expected " + expected + " but was " + position.names(), expected,
                    position.names());
        }
        return this;
    }

    /**
     * @return the checks on the member of the hierarchy of this unique name, name or dimension name
     */
    public MemberAssert member(String hierarchy) {
        if (position == null) {
            return new MemberAssert(checks, null, null);
        }
        return position.member(hierarchy).map(m -> new MemberAssert(checks, label + " " + hierarchy, m))
                .orElseGet(() -> {
                    checks.other(label + ": no member of hierarchy \"" + hierarchy + "\" in " + position.uniqueNames(),
                            null, null);
                    return new MemberAssert(checks, null, null);
                });
    }
}
