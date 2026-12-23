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
package org.eclipse.daanse.olap.function.def.member.relation;

import java.util.Objects;

import org.eclipse.daanse.olap.api.catalog.CatalogReader;
import org.eclipse.daanse.olap.api.element.Member;

/**
 * The relations IsLeaf, IsAncestor and IsSibling ask, as Analysis Services answers them: a leaf has no children,
 * and a measure counts as one; an ancestor stands strictly above the member in the same hierarchy, never the member
 * itself; siblings share their parent in the same hierarchy, a member is its own sibling and the All member the All
 * member's. A null member stands in no relation.
 */
public enum MemberRelation {

    LEAF {
        @Override
        boolean holds(Member member, Member other, CatalogReader reader) {
            return member.isMeasure() || !reader.isDrillable(member);
        }
    },

    ANCESTOR {
        @Override
        boolean holds(Member member, Member other, CatalogReader reader) {
            return !member.equals(other) && member.getHierarchy().equals(other.getHierarchy())
                    && other.isChildOrEqualTo(member);
        }
    },

    SIBLING {
        @Override
        boolean holds(Member member, Member other, CatalogReader reader) {
            return member.getHierarchy().equals(other.getHierarchy())
                    && Objects.equals(member.getParentMember(), other.getParentMember());
        }
    };

    /** Whether {@code member} (and {@code other}, for the relations of two) stand in this relation. */
    abstract boolean holds(Member member, Member other, CatalogReader reader);
}
