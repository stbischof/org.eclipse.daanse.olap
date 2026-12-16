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

import java.util.Arrays;
import java.util.List;

import org.eclipse.daanse.olap.api.catalog.CatalogReader;
import org.eclipse.daanse.olap.api.element.Member;

/**
 * Assertions on one member or measure, found by its MDX name the way a query finds it.
 *
 * <pre>{@code
 * MemberAssert.thatMember(world, "[Store].[DE]").hasDepth(1).hasChildren("Berlin", "Jena");
 * }</pre>
 */
public final class MemberAssert extends ElementAssert<MemberAssert, Member> {

    MemberAssert(CatalogReader reader, Member member) {
        super(reader, member);
    }

    /** The member of this MDX name in the only cube of the world. */
    public static MemberAssert thatMember(World world, String mdxName) {
        return new MemberAssert(world.reader(), world.member(mdxName));
    }

    /** The measure of this name in the only cube of the world. */
    public static MemberAssert thatMeasure(World world, String measureName) {
        return thatMember(world, "[Measures].[" + measureName.replace("]", "]]") + "]");
    }

    public MemberAssert hasDepth(int depth) {
        return check("depth", depth, element.getDepth());
    }

    /** The unique name of the level the member is on. */
    public MemberAssert hasLevel(String levelUniqueName) {
        return check("level", levelUniqueName, element.getLevel().getUniqueName());
    }

    /** The unique name of the parent, {@code null} for a member at the top. */
    public MemberAssert hasParent(String parentUniqueName) {
        Member parent = element.getParentMember();
        return check("parent", parentUniqueName, parent == null ? null : parent.getUniqueName());
    }

    /** The names of the children the reader of the member sees, in their order. */
    public MemberAssert hasChildren(String... names) {
        return checkNames("children", List.of(names),
                reader.getMemberChildren(element).stream().map(Member::getName).toList());
    }

    public MemberAssert isAll() {
        return check("all member", true, element.isAll());
    }

    public MemberAssert isCalculated() {
        return check("calculated", true, element.isCalculated());
    }

    public MemberAssert isNotCalculated() {
        return check("calculated", false, element.isCalculated());
    }

    /** The value of a property, such as {@code "FORMAT_STRING"} or a member property of the level. */
    public MemberAssert hasProperty(String name, Object value) {
        return check("property " + name, value, element.getPropertyValue(name));
    }

    /**
     * The value of a property is one of these, as {@code VISIBLE} is {@code TRUE} or unset for a member that
     * is visible.
     */
    public MemberAssert hasPropertyIn(String name, Object... values) {
        return checkIn("property " + name, Arrays.asList(values), element.getPropertyValue(name));
    }
}
