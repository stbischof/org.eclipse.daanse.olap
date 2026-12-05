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
 * Checks on the slicer (filter axis) of a result, for example
 * {@code assertThatMdx(run).slicer().hasMembers("[Time].[Time].[2024]")}.
 */
public final class SlicerAssert extends AxisAssert {

    SlicerAssert(Checks checks, AxisView slicer) {
        super(checks, slicer);
    }

    /**
     * Fails unless the slicer holds exactly these members over all its positions, each named by unique name or
     * name.
     */
    public SlicerAssert hasMembers(String... expected) {
        if (axis == null) {
            return this;
        }
        List<MemberView> members = axis.members();
        boolean same = members.size() == expected.length;
        for (int i = 0; same && i < expected.length; i++) {
            same = expected[i].equals(members.get(i).uniqueName()) || expected[i].equals(members.get(i).name());
        }
        if (!same) {
            List<String> actual = members.stream().map(MemberView::uniqueName).toList();
            checks.other("SLICER: expected members " + List.of(expected) + " but was " + actual, List.of(expected),
                    actual);
        }
        return this;
    }

    /**
     * Fails unless the slicer has this many positions; more than one is a slicer of a set.
     */
    public SlicerAssert hasPositions(int expected) {
        hasSize(expected);
        return this;
    }

    /**
     * Fails unless the slicer holds no member other than the default member of its hierarchy.
     */
    public SlicerAssert isDefault() {
        if (axis != null && !axis.members().stream().allMatch(MemberView::isDefaultMember)) {
            List<String> actual = axis.members().stream().filter(m -> !m.isDefaultMember())
                    .map(MemberView::uniqueName).toList();
            checks.other("SLICER: expected only default members but has " + actual, List.of(), actual);
        }
        return this;
    }
}
