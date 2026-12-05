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

import java.util.Objects;

/**
 * Checks on one member of a position, for example
 * {@code member("[Time].[Time]").hasName("2024").hasLevel("Year").hasDepth(1).hasProperty("Population", 3_600_000)}.
 */
public final class MemberAssert {

    private final Checks checks;
    private final String label;
    private final MemberView member;

    MemberAssert(Checks checks, String label, MemberView member) {
        this.checks = checks;
        this.label = label;
        this.member = member;
    }

    public MemberAssert hasName(String expected) {
        return expect("name", expected, member == null ? null : member.name());
    }

    public MemberAssert hasUniqueName(String expected) {
        return expect("unique name", expected, member == null ? null : member.uniqueName());
    }

    public MemberAssert hasCaption(String expected) {
        return expect("caption", expected, member == null ? null : member.caption());
    }

    public MemberAssert hasLevel(String expected) {
        return expect("level", expected, member == null ? null : member.levelName());
    }

    public MemberAssert hasDimension(String expected) {
        return expect("dimension", expected, member == null ? null : member.dimensionName());
    }

    public MemberAssert hasDepth(int expected) {
        return expect("depth", expected, member == null ? null : member.depth());
    }

    /**
     * Fails unless the member says it is visible, as a member the query declares with {@code VISIBLE = 0} does not.
     */
    public MemberAssert isVisible() {
        return expect("visible", true, member == null ? null : member.isVisible());
    }

    /**
     * Fails unless the member says it is not visible.
     */
    public MemberAssert isNotVisible() {
        return expect("visible", false, member == null ? null : member.isVisible());
    }

    /**
     * Fails unless the member property has this value; numbers compare by their value.
     */
    public MemberAssert hasProperty(String name, Object expected) {
        if (member != null && !Values.same(expected, member.property(name))) {
            fail("property " + name, expected, member.property(name));
        }
        return this;
    }

    private MemberAssert expect(String what, Object expected, Object actual) {
        if (member != null && !Objects.equals(expected, actual)) {
            fail(what, expected, actual);
        }
        return this;
    }

    private void fail(String what, Object expected, Object actual) {
        checks.other(label + " (" + member.uniqueName() + "): expected " + what + " " + Values.show(expected)
                + " but was " + Values.show(actual), expected, actual);
    }
}
