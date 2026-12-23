/*
 *
 * This software is subject to the terms of the Eclipse Public License v1.0
 * Agreement, available at the following URL:
 * http://www.eclipse.org/legal/epl-v10.html.
 * You must accept the terms of that agreement to use this software.
 *
 * Copyright (C) 2001-2005 Julian Hyde
 * Copyright (C) 2005-2020 Hitachi Vantara and others
 * All Rights Reserved.
 *
 *
 * ---- All changes after Fork in 2023 ------------------------
 *
 * Project: Eclipse daanse
 *
 * Copyright (c) 2023 Contributors to the Eclipse Foundation.
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 *
 * Contributors after Fork in 2023:
 *   SmartCity Jena - initial
 */

package org.eclipse.daanse.olap.fun.sort;

import java.util.List;
import java.util.Objects;

import org.eclipse.daanse.olap.api.calc.Calc;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.evaluator.Evaluator;
import org.eclipse.daanse.olap.calc.base.NullSemantics;

class HierarchicalTupleKeyComparator extends TupleExpMemoComparator {

  /** Whether siblings are in descending order; an ancestor stays before its descendants either way. */
  private final boolean desc;

  HierarchicalTupleKeyComparator( Evaluator e, Calc calc, int arity ) {
    this( e, calc, arity, false );
  }

  /**
   * DESC turns the order of siblings around and nothing else: the whole comparison turned would put every
   * descendant before its ancestor.
   */
  HierarchicalTupleKeyComparator( Evaluator e, Calc calc, int arity, boolean desc ) {
    super( e, calc, arity );
    this.desc = desc;
  }

  @Override protected int nonEqualCompare( List<Member> a1, List<Member> a2 ) {
    OrderKey k1 = (OrderKey) eval( a1 );
    OrderKey k2 = (OrderKey) eval( a2 );
    return compareMemberOrderKeysHierarchically( k1, k2 );
  }

  private int compareMemberOrderKeysHierarchically(
    OrderKey k1, OrderKey k2 ) {
    // null is less than anything else; a null key is a sibling's, so DESC turns it too
    if ( NullSemantics.isNull(k1) ) {
      return desc ? 1 : -1;
    }
    if ( NullSemantics.isNull(k2) ) {
      return desc ? -1 : 1;
    }
    Member m1 = k1.member;
    Member m2 = k2.member;
    if ( Objects.equals( m1, m2 ) ) {
      return 0;
    }
    while ( true ) {
      int depth1 = m1.getDepth();
      int depth2 = m2.getDepth();
      if ( depth1 < depth2 ) {
        m2 = m2.getParentMember();
        if ( Objects.equals( m1, m2 ) ) {
          return -1;
        }
      } else if ( depth1 > depth2 ) {
        m1 = m1.getParentMember();
        if ( Objects.equals( m1, m2 ) ) {
          return 1;
        }
      } else {
        Member prev1 = m1;
        Member prev2 = m2;
        m1 = m1.getParentMember();
        m2 = m2.getParentMember();
        if ( Objects.equals( m1, m2 ) ) {
          OrderKey pk1 = new OrderKey( prev1 );
          OrderKey pk2 = new OrderKey( prev2 );
          int c = Sorter.compareValues( pk1, pk2 );
          return desc ? -c : c;
        }
      }
    }
  }
}
