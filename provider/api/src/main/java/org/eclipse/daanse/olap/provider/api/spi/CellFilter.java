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
package org.eclipse.daanse.olap.provider.api.spi;

import java.util.List;

/**
 * Which facts count. What a filter does not mention is unrestricted. A member of an upper level
 * stands for all facts below it.
 */
public sealed interface CellFilter {

    /** No restriction. */
    record All() implements CellFilter {
    }

    /** The facts below any of the members, all of one hierarchy. */
    record In(HierarchyRef hierarchy, List<MemberRef> members) implements CellFilter {

        public In {
            members = List.copyOf(members);
        }
    }

    /** The facts below none of the members, all of one hierarchy. */
    record NotIn(HierarchyRef hierarchy, List<MemberRef> members) implements CellFilter {

        public NotIn {
            members = List.copyOf(members);
        }
    }

    /**
     * The facts below any of the tuples, as a slicer over several hierarchies asks for:
     * {@code WHERE {(2023, Berlin), (2024, Paris)}} is not the product of its members.
     */
    record AnyTuple(List<List<MemberRef>> tuples) implements CellFilter {

        public AnyTuple {
            tuples = tuples.stream().map(List::copyOf).toList();
        }
    }

    /** All of the parts hold. */
    record And(List<CellFilter> parts) implements CellFilter {

        public And {
            parts = List.copyOf(parts);
        }
    }
}
