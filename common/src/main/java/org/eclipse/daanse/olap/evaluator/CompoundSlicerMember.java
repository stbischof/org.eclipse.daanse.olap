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
package org.eclipse.daanse.olap.evaluator;

import java.util.List;

import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.element.MemberBase;

/**
 * Marks the synthetic member that stands for a compound slicer.
 *
 * <p>A {@code WHERE} clause over a set rather than a single tuple is represented by one
 * member that carries the whole set. The evaluator has to recognise it, because a cell
 * below such a member is aggregated rather than looked up, and because it must not be
 * expanded again while it is already being expanded.
 *
 * <p>Implementing this interface is the whole contract; the one method it offers is the set
 * arithmetic that every art needs, so that the answer does not depend on the art.
 */
public interface CompoundSlicerMember {

    /**
     * Whether one of the slicer's tuples lies on the hierarchy chain of {@code other}.
     *
     * <p>The question is asked per hierarchy: a member of another hierarchy than the one this slicer
     * member stands for never shares a chain with it. Within that hierarchy the tuples are read at the
     * position the hierarchy holds, and it is enough that one tuple is an ancestor, a descendant or the
     * member itself.
     *
     * @param tuples the tuples the slicer carries
     * @param stands the member this slicer member stands for, which names the hierarchy asked about
     * @param other  the member to compare against
     * @return true when a tuple of the slicer shares the chain
     */
    static boolean onSameChain( List<List<Member>> tuples, Member stands, MemberBase other ) {
        if ( !other.getHierarchy().equals( stands.getHierarchy() ) ) {
            return false;
        }
        for ( List<Member> tuple : tuples ) {
            int position = -1;
            for ( int i = 0; i < tuple.size(); i++ ) {
                if ( tuple.get( i ).getHierarchy().equals( stands.getHierarchy() ) ) {
                    position = i;
                    break;
                }
            }
            if ( position < 0 ) {
                // The slicer says nothing about this hierarchy.
                return false;
            }
            if ( other.isOnSameHierarchyChainInternal( (MemberBase) tuple.get( position ) ) ) {
                return true;
            }
        }
        return false;
    }
}
