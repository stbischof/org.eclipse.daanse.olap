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
package org.eclipse.daanse.olap.function.def.topbottomcount;

import java.util.List;

import org.eclipse.daanse.olap.api.calc.Calc;
import org.eclipse.daanse.olap.api.calc.IntegerCalc;
import org.eclipse.daanse.olap.api.calc.ResultStyle;
import org.eclipse.daanse.olap.api.calc.tuple.TupleIterable;
import org.eclipse.daanse.olap.api.calc.tuple.TupleList;
import org.eclipse.daanse.olap.api.calc.tuple.TupleListCalc;
import org.eclipse.daanse.olap.api.catalog.CatalogReader;
import org.eclipse.daanse.olap.api.element.Hierarchy;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.evaluator.Evaluator;
import org.eclipse.daanse.olap.api.evaluator.NativeEvaluator;
import org.eclipse.daanse.olap.api.query.component.ResolvedFunCall;
import org.eclipse.daanse.olap.api.type.Type;
import org.eclipse.daanse.olap.calc.base.type.tuplebase.AbstractNestedTupleListCalc;
import org.eclipse.daanse.olap.calc.base.type.tuplebase.DelegatingTupleList;
import org.eclipse.daanse.olap.calc.base.type.tuplebase.TupleCollections;
import org.eclipse.daanse.olap.calc.base.type.tuplebase.UnaryTupleList;
import org.eclipse.daanse.olap.calc.base.util.HierarchyDependsChecker;
import org.eclipse.daanse.olap.fun.sort.Sorter;

public class TopBottomCountCalc extends AbstractNestedTupleListCalc {

    private ResolvedFunCall call;
    private boolean top;
    
    public TopBottomCountCalc(Type type, TupleListCalc tupleListCalc, IntegerCalc integerCalc, Calc<?> orderCalc,
            ResolvedFunCall call, boolean top) {
        super(type, tupleListCalc, integerCalc, orderCalc);
        this.call = call;
        this.top = top;
    }

    @Override
  public TupleList evaluateInternal( Evaluator evaluator ) {
      // Use a native evaluator, if more efficient.
      // TODO: Figure this out at compile time.
      TupleListCalc tupleListCalc = getChildCalc(0, TupleListCalc.class);
      IntegerCalc integerCalc = getChildCalc(1, IntegerCalc.class);
      Calc<?> orderCalc = getChildCalc(2, Calc.class);
      final int arity = call.getType().getArity();
      CatalogReader schemaReader = evaluator.getCatalogReader();
      NativeEvaluator nativeEvaluator =
        schemaReader.getNativeSetEvaluator(
          call.getFunDef(), call.getArgs(), evaluator, this );
      // a native answer that can only be walked is gathered into a list, not cast
      Object answer = nativeEvaluator != null ? nativeEvaluator.execute( ResultStyle.LIST ) : null;
      if ( answer != null ) {
        return TupleCollections.materialize(
            (TupleIterable) answer, false );
      }

      // The axis's NON EMPTY applies to what this function gives, not to the set it counts in: asked under it, a
      // native set inside drops its empty members before this one picks (NON EMPTY BottomCount(TopCount(...), 1, x)
      // gave a member with facts where SSAS gives the empty one and removes it). The native ask above keeps the
      // flag, as NON EMPTY removes its empty answers afterwards anyway.
      final int savepoint = evaluator.savepoint();
      try {
        evaluator.setNonEmpty( false );
        Integer n = integerCalc.evaluate( evaluator );
        // NULL, zero and a negative count all ask for no tuple
        if ( n == null || n <= 0 ) {
          return TupleCollections.emptyList( arity );
        }

        TupleList list = tupleListCalc.evaluate( evaluator );
        assert list.getArity() == arity;
        if ( list.isEmpty() ) {
          return list;
        }

        if ( orderCalc == null ) {
          if ( list.size() <= n ) {
            return list;
          } else if ( top ) {
            return list.subList( 0, n );
          } else {
            return list.subList( list.size() - n, list.size() );
          }
        }

        return partiallySortList(
          evaluator, list,
          Math.min( n, list.size() ), orderCalc );
      } finally {
        evaluator.restore( savepoint );
      }
    }

    private TupleList partiallySortList(
      Evaluator evaluator,
      TupleList list,
      int n,
      Calc<?> orderCalc) {
      assert list.size() > 0;
      assert n <= list.size();

      final int savepoint = evaluator.savepoint();
      try {
        switch ( list.getArity() ) {
          case 1:
            final List<Member> members =
              Sorter.partiallySortMembers(
                evaluator.push(),
                list.slice( 0 ),
                orderCalc, n, top );
            return new UnaryTupleList( members );
          default:
            final List<List<Member>> tuples =
              Sorter.partiallySortTuples(
                evaluator.push(),
                list,
                orderCalc, n, top );
            return new DelegatingTupleList(
              list.getArity(),
              tuples );
        }
      } finally {
        evaluator.restore( savepoint );
      }
    }

    @Override
  public boolean dependsOn( Hierarchy hierarchy ) {
      return HierarchyDependsChecker.checkAnyDependsButFirst( getChildCalcs(), hierarchy );
    }

}
