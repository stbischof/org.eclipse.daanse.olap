/*
 * Copyright (c) 2026 Contributors to the Eclipse Foundation.
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 *
 * Contributors:
 *   Stefan Bischof (bipolis.org) - initial
 */
package org.eclipse.daanse.olap.fun;

import java.util.ArrayList;
import java.util.List;

import org.eclipse.daanse.olap.api.calc.Calc;
import org.eclipse.daanse.olap.api.calc.ResultStyle;
import org.eclipse.daanse.olap.api.calc.tuple.TupleIterable;
import org.eclipse.daanse.olap.api.calc.tuple.TupleIteratorCalc;
import org.eclipse.daanse.olap.api.calc.tuple.TupleList;
import org.eclipse.daanse.olap.api.calc.tuple.TupleListCalc;
import org.eclipse.daanse.olap.api.element.Dimension;
import org.eclipse.daanse.olap.api.element.Hierarchy;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.evaluator.Evaluator;
import org.eclipse.daanse.olap.api.type.SetType;
import org.eclipse.daanse.olap.api.type.TupleType;
import org.eclipse.daanse.olap.api.type.Type;
import org.eclipse.daanse.olap.calc.base.type.tuplebase.AbstractNestedTupleIteratorCalc;
import org.eclipse.daanse.olap.calc.base.type.tuplebase.AbstractNestedTupleListCalc;

/**
 * Tuple existence for the sets that form tuples: a crossjoin and a set of tuples written out. A tuple of
 * members of two hierarchies of one dimension exists only when a row of the dimension carries them together
 * -- in a formula as on an axis (in Analysis Services
 * {@code Count(CrossJoin([Category].Members, [Subcategory].Members))} counts the pairs a row carries;
 * {@code Count({(Boats, Rakes), (Boats, Motor Boats)})} is 1). The slicer takes no part in a formula
 * ({@code Count({Sail Boats, Rakes})} under Boats stays 2); the axes add it afterwards. Decided from the
 * type when the set is compiled: a set whose tuples cannot hold two hierarchies of one dimension keeps its
 * calc, and costs nothing.
 */
public final class TupleExistence {

    private TupleExistence() {
    }

    /** The calc, or one that keeps of its tuples those that stand in rows, when its tuples may hold sisters. */
    public static Calc<?> standingTogether(Calc<?> calc, Type type) {
        if (!mayHoldSisters(type)) {
            return calc;
        }
        if (calc instanceof TupleListCalc list) {
            return new StandingList(type, list);
        }
        if (calc instanceof TupleIteratorCalc<?> iterator) {
            return new StandingIterable(type, iterator);
        }
        return calc;
    }

    /**
     * The calc without the existence filter on top: the slicer keeps a tuple no row carries, which then narrows the
     * axes of its dimension to nothing (q13: {@code WHERE ([Category].[Boats], [Subcategory].[Rakes])} leaves the
     * Product axis empty, without an error); dropped from the slicer it would narrow nothing.
     */
    public static Calc<?> underlying(Calc<?> calc) {
        if (calc instanceof StandingList standing) {
            return standing.list;
        }
        if (calc instanceof StandingIterable standing) {
            return standing.iterator;
        }
        return calc;
    }

    /**
     * Whether a tuple of this type may hold members of two hierarchies of one dimension: two of its member types
     * name one dimension and not one hierarchy, or a member type does not know its dimension.
     */
    static boolean mayHoldSisters(Type type) {
        Type element = type instanceof SetType set ? set.getElementType() : type;
        if (!(element instanceof TupleType tuple)) {
            return false;
        }
        Type[] types = tuple.elementTypes();
        for (int i = 0; i < types.length; i++) {
            Dimension dimension = types[i].getDimension();
            if (dimension == null) {
                return true;
            }
            for (int j = i + 1; j < types.length; j++) {
                if (dimension.equals(types[j].getDimension())) {
                    Hierarchy a = types[i].getHierarchy();
                    Hierarchy b = types[j].getHierarchy();
                    if (a == null || b == null || !a.equals(b)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private static final class StandingList extends AbstractNestedTupleListCalc {

        private final TupleListCalc list;

        StandingList(Type type, TupleListCalc list) {
            super(type, new Calc<?>[] { list }, list.getResultStyle() == ResultStyle.MUTABLE_LIST);
            this.list = list;
        }

        @Override
        public TupleList evaluateInternal(Evaluator evaluator) {
            // a list in is a list out: standing materializes only what is not a list yet
            return (TupleList) RowNarrowing.standingTogether(list.evaluate(evaluator), evaluator);
        }
    }

    private static final class StandingIterable extends AbstractNestedTupleIteratorCalc {

        private final TupleIteratorCalc<?> iterator;

        StandingIterable(Type type, TupleIteratorCalc<?> iterator) {
            super(type, iterator);
            this.iterator = iterator;
        }

        @Override
        public TupleIterable evaluateInternal(Evaluator evaluator) {
            return RowNarrowing.standingTogether(iterator.evaluate(evaluator), evaluator);
        }
    }

  /**
   * Returns true if leftTuple Exists w/in rightTuple
   *
   * @param leftTuple        tuple from arg one of EXISTS()
   * @param rightTuple       tuple from arg two of EXISTS()
   * @param leftHierarchies  list of hierarchies from leftTuple, in the same order
   * @param rightHierarchies list of the hiearchies from rightTuple, in the same order
   * @return true if each member from leftTuple is somewhere in the hierarchy chain of the corresponding member from
   * rightTuple, false otherwise. If there is no explicit corresponding member from either right or left, then the
   * default member is used. Members of different hierarchies of one dimension have to stand in rows of the
   * dimension together as well ({@code rows}).
 */
  public static boolean existsInTuple(
    final List<Member> leftTuple, final List<Member> rightTuple,
    final List<Hierarchy> leftHierarchies,
    final List<Hierarchy> rightHierarchies,
    final Evaluator eval, final SharedRows rows ) {
    List<Member> checkedMembers = new ArrayList<>();

    for ( Member leftMember : leftTuple ) {
      Member rightMember = getCorrespondingMember(
        leftMember, rightTuple, rightHierarchies, eval );
      checkedMembers.add( rightMember );
      if ( !leftMember.isOnSameHierarchyChain( rightMember ) ) {
        return false;
      }
    }
    // this loop handles members in the right tuple not present in left
    // Such a member could only impact the resulting tuple list if the
    // default member of the hierarchy is not the all member.
    for ( Member rightMember : rightTuple ) {
      if ( checkedMembers.contains( rightMember ) ) {
        // already checked in the previous loop
        continue;
      }
      Member leftMember = getCorrespondingMember(
        rightMember, leftTuple, leftHierarchies, eval );
      if ( !leftMember.isOnSameHierarchyChain( rightMember ) ) {
        return false;
      }
    }
    return rows.standTogether( leftTuple, rightTuple );
  }

  private static boolean isOnSameHierarchyChain( Member mA, Member mB ) {
    return ( MemberNavigation.isAncestorOf( mA, mB, false ) )
      || ( MemberNavigation.isAncestorOf( mB, mA, false ) );
  }

  /**
   * Returns the corresponding member from tuple, or the default member for the hierarchy if member is not explicitly
   * contained in the tuple.
   *
   * @param member           source member
   * @param tuple            tuple containing the target member
   * @param tupleHierarchies list of the hierarchies explicitly contained in the tuple, in the same order.
   * @return target member
 */
  private static Member getCorrespondingMember(
    final Member member, final List<Member> tuple,
    final List<Hierarchy> tupleHierarchies,
    final Evaluator eval ) {
    assert tuple.size() == tupleHierarchies.size();
    int dimPos = tupleHierarchies.indexOf( member.getHierarchy() );
    if ( dimPos >= 0 ) {
      return tuple.get( dimPos );
    } else if ( eval != null ) {
      return eval.getContext( member.getHierarchy() );
    } else {
      return member.getHierarchy().getDefaultMember();
    }
  }
}
