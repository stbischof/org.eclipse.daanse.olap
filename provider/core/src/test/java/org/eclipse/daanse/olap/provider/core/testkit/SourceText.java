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
package org.eclipse.daanse.olap.provider.core.testkit;

import java.util.List;

import org.eclipse.daanse.olap.provider.api.spi.CellFilter;
import org.eclipse.daanse.olap.provider.api.spi.HierarchyRef;
import org.eclipse.daanse.olap.provider.api.spi.LevelRef;
import org.eclipse.daanse.olap.provider.api.spi.MemberRef;

/**
 * Names what a source was asked about in the short form a test writes down, for example
 * {@code SourceText.of(new CellFilter.NotIn(store, List.of(berlin)))} for
 * {@code "[Store].[Geo] not in [DE.Berlin]"}.
 */
public final class SourceText {

    private SourceText() {
    }

    /** The hierarchy, as {@code "[Store].[Geo]"}. */
    public static String of(HierarchyRef hierarchy) {
        return "[" + hierarchy.dimension() + "].[" + hierarchy.hierarchy() + "]";
    }

    /** The level, as {@code "[Store].[Geo].[City]"}. */
    public static String of(LevelRef level) {
        return of(level.hierarchy()) + ".[" + level.level() + "]";
    }

    /** The member by its key path, as {@code "DE.Berlin"}. */
    public static String of(MemberRef member) {
        return String.join(".", member.keyPath().stream().map(String::valueOf).toList());
    }

    /** The members, as {@code "[DE.Berlin, FR.Paris]"}. */
    public static String of(List<MemberRef> members) {
        return members.stream().map(SourceText::of).toList().toString();
    }

    /** Every form a filter takes, as {@code "all"}, {@code "[Store].[Geo] in [DE]"} or {@code "any of [[DE.Berlin]]"}. */
    public static String of(CellFilter filter) {
        return switch (filter) {
        case CellFilter.All all -> "all";
        case CellFilter.In in -> of(in.hierarchy()) + " in " + of(in.members());
        case CellFilter.NotIn notIn -> of(notIn.hierarchy()) + " not in " + of(notIn.members());
        case CellFilter.AnyTuple any -> "any of " + any.tuples().stream().map(SourceText::of).toList();
        case CellFilter.And and -> String.join(" and ", and.parts().stream().map(SourceText::of).toList());
        };
    }
}
