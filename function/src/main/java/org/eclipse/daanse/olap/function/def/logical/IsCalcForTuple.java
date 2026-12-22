/*
 * Copyright (c) 2024 Contributors to the Eclipse Foundation.
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 *
 * Contributors:
 *   SmartCity Jena - initial
 *   Stefan Bischof (bipolis.org) - initial
 */
package org.eclipse.daanse.olap.function.def.logical;

import org.eclipse.daanse.olap.api.evaluator.Evaluator;
import org.eclipse.daanse.olap.api.calc.TupleCalc;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.type.Type;
import org.eclipse.daanse.olap.calc.base.nested.AbstractNestedBooleanCalc;

public class IsCalcForTuple extends AbstractNestedBooleanCalc{

    protected IsCalcForTuple(Type type, final TupleCalc tupleCalc0, final TupleCalc tupleCalc1) {
        super(type, tupleCalc0, tupleCalc1);
    }
    
    @Override
    public Boolean evaluateInternal(Evaluator evaluator) {
        Member[] o0 = getChildCalc(0, TupleCalc.class).evaluate(evaluator);
        Member[] o1 = getChildCalc(1, TupleCalc.class).evaluate(evaluator);
        return equalTuple(o0, o1);
    }

  /**
   * Returns whether two tuples are equal.
   *
   * The members are allowed to be in different positions. For example,
   * ([Gender].[M], [Store].[USA]) IS ([Store].[USA],
   * [Gender].[M]) returns {@code true}.
 */
  public static boolean equalTuple( Member[] members0, Member[] members1 ) {
    final int count = members0.length;
    if ( count != members1.length ) {
      return false;
    }
    outer:
    for ( int i = 0; i < count; i++ ) {
      // First check the member at the corresponding ordinal. It is more
      // likely to be there.
      final Member member0 = members0[ i ];
      if ( member0.equals( members1[ i ] ) ) {
        continue;
      }
      // Look for this member in other positions.
      // We can assume that the members in members0 are distinct (because
      // they belong to different dimensions), so this test is valid.
      for ( int j = 0; j < count; j++ ) {
        if ( i != j && member0.equals( members1[ j ] ) ) {
          continue outer;
        }
      }
      // This member of members0 does not occur in any position of
      // members1. The tuples are not equal.
      return false;
    }
    return true;
  }
}
