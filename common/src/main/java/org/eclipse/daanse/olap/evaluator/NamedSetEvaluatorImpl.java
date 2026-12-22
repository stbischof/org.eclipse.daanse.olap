/*
 * This software is subject to the terms of the Eclipse Public License v1.0
 * Agreement, available at the following URL:
 * http://www.eclipse.org/legal/epl-v10.html.
 * You must accept the terms of that agreement to use this software.
 *
 * Copyright (c) 2002-2021 Hitachi Vantara..  All rights reserved.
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


package org.eclipse.daanse.olap.evaluator;

import org.eclipse.daanse.olap.fun.RowNarrowing;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.eclipse.daanse.olap.api.element.Member;
import java.util.List;

import org.eclipse.daanse.olap.api.calc.Calc;
import org.eclipse.daanse.olap.api.calc.ResultStyle;
import org.eclipse.daanse.olap.api.calc.tuple.TupleCursor;
import org.eclipse.daanse.olap.api.calc.tuple.TupleIterable;
import org.eclipse.daanse.olap.api.calc.tuple.TupleList;
import org.eclipse.daanse.olap.api.element.NamedSet;
import org.eclipse.daanse.olap.api.evaluator.Evaluator;
import org.eclipse.daanse.olap.calc.base.type.tuplebase.TupleCollections;
import org.eclipse.daanse.olap.common.Util;

/**
 * Evaluation context for a particular named set.
 *
 * @author jhyde
 * @since November 11, 2008
 */
public class NamedSetEvaluatorImpl implements Evaluator.NamedSetEvaluator, TupleList.PositionCallback {

    private static final Logger LOGGER = LoggerFactory.getLogger(NamedSetEvaluatorImpl.class);
  private final EvaluatorRoot rrer;
  private final NamedSet namedSet;

  private int recursionCount;

  /** Value of this named set; set on first use. */
  private TupleList list;

  /**
   * Dummy list used as a marker to detect re-entrant calls to {@link #ensureList}.
   */
  private static final TupleList DUMMY_LIST = TupleCollections.createList( 1 );

  /**
   * Ordinal of current iteration through the named set. Used to implement the &lt;Named Set&gt;.CurrentOrdinal and
   * &lt;Named Set&gt;.Current functions.
   */
  private int currentOrdinal;

  /**
   * Creates a NamedSetEvaluatorImpl.
   *
   * @param rrer
   *          Evaluation root context
   * @param namedSet
   *          Named set
   */
  public NamedSetEvaluatorImpl( EvaluatorRoot rrer, NamedSet namedSet ) {
    this.rrer = rrer;
    this.namedSet = namedSet;
  }

  @Override
public TupleIterable evaluateTupleIterable( Evaluator evaluator ) {
    ensureList( evaluator );
    return list;
  }

  /**
   * Evaluates and saves the value of this named set, if it has not been evaluated already.
   */
  private void ensureList( Evaluator evaluator ) {
    if ( list != null ) {
      if ( list == DUMMY_LIST ) {
        // the reader gets the empty stand-in; what it computes must not be kept as valid
        rrer.namedSetReadWhileEvaluated();
        recursionCount++;
        Integer iterationLimit = evaluator.getQuery().getConnection().getContext()
                .getConfig().iterationLimit();
        if ( iterationLimit > 0 && recursionCount > iterationLimit ) {
          throw rrer.slicerEvaluator().newEvalException( null,
              new StringBuilder("Illegal attempt to reference value of named set '")
              .append(namedSet.getName()).append("' while evaluating itself").toString() );
        }
      }
      return;
    }
    if ( LOGGER.isDebugEnabled() ) {
      LOGGER.debug( new StringBuilder("Named set ")
          .append(namedSet.getName()).append(": starting evaluation").toString() );
    }
    list = DUMMY_LIST; // recursion detection
    try {
      final Calc calc = rrer.getCompiled( namedSet.getExp(), false, ResultStyle.ITERABLE );
      // a named set is narrowed by the row context like an axis, also when a formula counts it (Analysis
      // Services: Count(S) under WHERE Boats counts Boats' subcategories)
      Evaluator narrowing = evaluator.push();
      narrowing.setNarrowsByRows( true );
      // its tuples stand in rows too: an explicit member or tuple no row carries with the context falls
      TupleIterable iterable = RowNarrowing.standingInRows(
          (TupleIterable) rrer.evaluateExpression( calc, rrer.slicerEvaluator(), narrowing ), narrowing );

      // Axes can be in two forms: list or iterable. If iterable, we
      // need to materialize it, to ensure that all cell values are in
      // cache.
      final TupleList rawList;
      if ( iterable instanceof TupleList tupleList ) {
        rawList = tupleList;
      } else {
        rawList = TupleCollections.createList( iterable.getArity() );
        TupleCursor cursor = iterable.tupleCursor();
        while ( cursor.forward() ) {
          rawList.addCurrent( cursor );
        }
      }
      if ( LOGGER.isDebugEnabled() ) {
        LOGGER.debug( generateDebugMessage( calc, rawList ) );
      }

      // NamedSets are not supposed to depend on the current evaluation context but the
      // way NamedSet evaluation was implemented in Mondrian, they could...
      // So as a result, the nameset calc has to be profiled at the time of use instead
      // of on close of the statement.
      Util.explain( rrer.statement.getProfileHandler(),
          new StringBuilder("NamedSet (").append(namedSet.getName()).append("):").toString(),
          calc, evaluator
          .getTiming() );

      // Wrap list so that currentOrdinal is updated whenever the list
      // is accessed. The list is immutable, because we don't override
      // AbstractList.set(int, Object).
      this.list = rawList.withPositionCallback( this );
    } finally {
      if ( this.list == DUMMY_LIST ) {
        this.list = null;
      }
      recursionCount = 0;
    }
  }

  private String generateDebugMessage( Calc calc, TupleList rawList ) {
    final StringBuilder buf = new StringBuilder();
    buf.append( this );
    buf.append( ": " );
    buf.append( "Named set " );
    buf.append( namedSet.getName() );
    buf.append( " evaluated to:" );
    buf.append( Util.NL);
    int arity = calc.getType().getArity();
    int rowCount = 0;
    final int maxRowCount = 100;
    if ( arity == 1 ) {
      for ( Member t : rawList.slice( 0 ) ) {
        if ( rowCount++ > maxRowCount ) {
          buf.append( "..." );
          buf.append( Util.NL);
          break;
        }
        buf.append( t );
        buf.append( Util.NL);
      }
    } else {
      for ( List<Member> t : rawList ) {
        if ( rowCount++ > maxRowCount ) {
          buf.append( "..." );
          buf.append( Util.NL);
          break;
        }
        int k = 0;
        for ( Member member : t ) {
          if ( k++ > 0 ) {
            buf.append( ", " );
          }
          buf.append( member );
        }
        buf.append( Util.NL);
      }
    }
    return buf.toString();
  }

  @Override
public int currentOrdinal() {
    return currentOrdinal;
  }

  @Override
public void onPosition( int index ) {
    this.currentOrdinal = index;
  }

  @Override
public Member[] currentTuple() {
    final List<Member> tuple = list.get( currentOrdinal );
    return tuple.toArray( new Member[tuple.size()] );
  }

  @Override
public Member currentMember() {
    return list.get( 0, currentOrdinal );
  }
}
