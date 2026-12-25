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
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

import org.eclipse.daanse.olap.api.calc.Calc;
import org.eclipse.daanse.olap.api.calc.DoubleCalc;
import org.eclipse.daanse.olap.api.calc.tuple.TupleCursor;
import org.eclipse.daanse.olap.api.calc.tuple.TupleIterable;
import org.eclipse.daanse.olap.api.calc.tuple.TupleList;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.evaluator.Evaluator;
import org.eclipse.daanse.olap.api.execution.Execution;
import org.eclipse.daanse.olap.api.result.NotLoaded;
import org.eclipse.daanse.olap.api.type.ScalarType;
import org.eclipse.daanse.olap.calc.base.CompensatedSum;
import org.eclipse.daanse.olap.calc.base.NullSemantics;
import org.eclipse.daanse.olap.common.Util;
import org.eclipse.daanse.olap.util.CancellationChecker;

/**
 * The aggregates of a set of tuples: sum, count, average, the extremes, variance and deviation, covariance and
 * correlation, percentile and quartile, the share of each tuple in the total, and the roll-up a calculated
 * member asks of its children.
 *
 * <p>An error in the set -- a cell not yet loaded, read in the first pass of a query -- makes the aggregate NaN: the
 * pass that loads the cells evaluates it again, and a function over the aggregate must let NaN through.
 */
public final class SetAggregates {

    private SetAggregates() {
    }

  /**
   * Turns the mapped values into relative values (percentages) for easy use by the general topOrBottom function. This
   * might also be a useful function in itself.
 */
  public static void toPercent(
    TupleList members,
    Map<List<Member>, Object> mapMemberToValue ) {
    double total = 0;
    int memberCount = members.size();
    for ( int i = 0; i < memberCount; i++ ) {
      final List<Member> key = members.get( i );
      final Object o = mapMemberToValue.get( key );
      if ( o instanceof Number number) {
        total += number.doubleValue();
      }
    }
    for ( int i = 0; i < memberCount; i++ ) {
      final List<Member> key = members.get( i );
      final Object o = mapMemberToValue.get( key );
      if ( o instanceof Number number) {
        double d = number.doubleValue();
        mapMemberToValue.put(
          key,
            total == 0 ? 0 :d / total * 100 );
      }
    }
  }

  public static Double percentile(
    Evaluator evaluator,
    TupleList members,
    Calc exp,
    double p ) {
    SetValues sw = evaluateSet( evaluator, members, exp );
    if ( sw.errorCount > 0 ) {
      return Double.NaN;
    } else if ( sw.v.isEmpty() ) {
      // Percentile({}) is NULL — Java null.
      return null;
    }
    double[] asArray = new double[ sw.v.size() ];
    for ( int i = 0; i < asArray.length; i++ ) {
      asArray[ i ] = (Double) sw.v.get( i );
    }
    Arrays.sort( asArray );

    // The median is defined as the value that has exactly the same
    // number of entries before it in the sorted list as after.
    // So, if the number of entries in the list is odd, the
    // median is the entry at (length-1)/2 (using zero-based indexes).
    // If the number of entries is even, the median is defined as the
    // arithmetic mean of the two numbers in the middle of the list, or
    // (entries[length/2 - 1] + entries[length/2]) / 2.
    int length = asArray.length;
    if ( length == 1 ) {
      // if array contains a single element return it
      return asArray[ 0 ];
    }
    if ( p <= 0.0 ) {
      return asArray[ 0 ];
    } else if ( p >= 1.0 ) {
      return asArray[ length - 1 ];
    } else if ( length == 1 ) {
      return asArray[ 0 ];
    } else if ( p == 0.5 ) {
      // Special case for median.
      if ( ( length & 1 ) == 1 ) {
        // The length is odd. Note that length/2 is an integer
        // expression, and it's positive so we save ourselves a divide.
        return asArray[ length >> 1 ];
      } else {
        return ( asArray[ ( length >> 1 ) - 1 ] + asArray[ length >> 1 ] )
          / 2.0;
      }
    } else {
      final double rank = ( ( length - 1 ) * p ) + 1;
      final int integerPart = (int) Math.floor( rank );
      assert integerPart >= 1;
      final double decimalPart = rank - integerPart;
      assert decimalPart >= 0;
      assert decimalPart <= 1;
      int indexForFormula = integerPart - 1;
      return asArray[ indexForFormula ]
        + ( ( asArray[ indexForFormula + 1 ] - asArray[ indexForFormula ] )
        * decimalPart );
    }
  }

  /**
   * Returns the member which lies upon a particular quartile according to a given expression.
   *
   * @param evaluator Evaluator
   * @param members   List of members
   * @param exp       Expression to rank members
   * @param range     Quartile (1, 2 or 3)
   *  range more or equals 1 and range less or equals 3
 */
  /**
   * The first, second or third quartile by the inclusive rank formula (n - 1) * p + 1 that Percentile and
   * Median use: FirstQ({1, 2, 3, 4}) = 1.75, ThirdQ = 3.25. The former formula 0.25 * n * range answered 2.5
   * and 4 there, and differed from Percentile(set, expr, 25) over the same values.
   */
  public static Double quartile(
    Evaluator evaluator,
    TupleList members,
    Calc exp,
    int range ) {
    assert range >= 1 && range <= 3;
    return percentile( evaluator, members, exp, 0.25 * range );
  }

  public static Object min(
    Evaluator evaluator,
    TupleList members,
    Calc calc ) {
    SetValues sw = evaluateSet( evaluator, members, calc );
    if ( sw.errorCount > 0 ) {
      return Double.NaN;
    }
    return minOf( sw );
  }

  /** The least value a set wrapper holds; {@code null} where it holds none. */
  public static Double minOf( SetValues sw ) {
    final int size = sw.v.size();
    if ( size == 0 ) {
      return null;
    }
    Double min = ( (Number) sw.v.get( 0 ) ).doubleValue();
    for ( int i = 1; i < size; i++ ) {
      Double iValue = ( (Number) sw.v.get( i ) ).doubleValue();
      if ( iValue < min ) {
        min = iValue;
      }
    }
    return min;
  }

  public static Object max(
    Evaluator evaluator,
    TupleList members,
    Calc exp ) {
    SetValues sw = evaluateSet( evaluator, members, exp );
    if ( sw.errorCount > 0 ) {
      return Double.NaN;
    }
    return maxOf( sw );
  }

  /** The greatest value a set wrapper holds; {@code null} where it holds none. */
  public static Double maxOf( SetValues sw ) {
    final int size = sw.v.size();
    if ( size == 0 ) {
      return null;
    }
    Double max = ( (Number) sw.v.get( 0 ) ).doubleValue();
    for ( int i = 1; i < size; i++ ) {
      Double iValue = ( (Number) sw.v.get( i ) ).doubleValue();
      if ( iValue > max ) {
        max = iValue;
      }
    }
    return max;
  }

  /**
   * A roll-up of a measure's cells over tuples as an aggregator gives it (Aggregate, a slicer that stands for a set):
   * {@code of} the values, or {@link NotLoaded} where a cell is not loaded yet. The functions answer NaN there, a number
   * a check of emptiness takes for a value: NonEmptyCrossJoin read no further measure of the tuple in that pass, and a
   * query under a slicer standing for a set loaded one measure per pass until it gave up after ten.
   */
  public static Object rollUp( Evaluator evaluator, TupleList members, Calc calc,
      Function<SetValues, Object> of ) {
    SetValues sw = evaluateSet( evaluator, members, calc );
    return sw.errorCount > 0 ? NotLoaded.INSTANCE : of.apply( sw );
  }

  /** The sum of the values a set wrapper holds; {@code null} where it holds none. */
  public static Double sumOf( SetValues sw ) {
    if ( sw.v.isEmpty() ) {
      return null;
    }
    CompensatedSum sum = new CompensatedSum();
    for ( int i = 0; i < sw.v.size(); i++ ) {
      sum.add( ( (Number) sw.v.get( i ) ).doubleValue() );
    }
    return sum.value();
  }

  /** The mean of the values a set wrapper holds; {@code null} where it holds none. */
  public static Double avgOf( SetValues sw ) {
    return sw.v.isEmpty() ? null : Double.valueOf( avg( sw ) );
  }

  public static Object var(
    Evaluator evaluator,
    TupleList members,
    Calc exp,
    boolean biased ) {
    SetValues sw = evaluateSet( evaluator, members, exp );
    return var( sw, biased );
  }

  private static Object var(SetValues sw, boolean biased ) {
    if ( sw.errorCount > 0 ) {
      return Double.NaN;
    } else if ( sw.v.isEmpty() ) {
      return null;
    } else {
      CompensatedSum squaredDeviations = new CompensatedSum();
      double avg = avg( sw );
      for ( int i = 0; i < sw.v.size(); i++ ) {
        double diff = ( (Number) sw.v.get( i ) ).doubleValue() - avg;
        squaredDeviations.add( diff * diff );
      }
      int n = sw.v.size();
      if ( !biased ) {
        n--;
      }
      return Double.valueOf( squaredDeviations.value() / n );
    }
  }

  /**
   * Pearson's coefficient over the complete pairs. No pair at all is an empty cell, as Covariance answers;
   * a constant series is NaN, since its variance is nought and nought over nought has no value.
   */
  public static Double correlation(
    Evaluator evaluator,
    TupleList memberList,
    Calc exp1,
    Calc exp2 ) {
    PairedValues pairs = evaluatePairs( evaluator, memberList, exp1, exp2 );
    if ( pairs.errorCount > 0 ) {
      return Double.NaN;
    }
    if ( pairs.size() == 0 ) {
      return null;
    }
    // Pearson r over pairwise-complete observations: covariance and both
    // variances are computed from the SAME aligned pairs.
    double covar = pairs.covariance( false );
    double var1 = pairs.variance1( false );
    double var2 = pairs.variance2( false );
    return covar / Math.sqrt( var1 * var2 );
  }

  public static Object covariance(
    Evaluator evaluator,
    TupleList members,
    Calc exp1,
    Calc exp2,
    boolean biased ) {
    PairedValues pairs = evaluatePairs( evaluator, members, exp1, exp2 );
    if ( pairs.errorCount > 0 ) {
      return Double.NaN;
    }
    if ( pairs.size() == 0 ) {
      return null;
    }
    return Double.valueOf( pairs.covariance( biased ) );
  }

  /**
   * Evaluates two expressions pairwise over the same tuples. A pair is kept
   * only if BOTH values are non-NULL (pairwise deletion), which keeps x and
   * y positionally aligned: dropping NULLs per set independently would
   * silently pair values of different tuples whenever the NULL patterns
   * differed.
 */
  private static PairedValues evaluatePairs(
    Evaluator evaluator,
    TupleList members,
    Calc<?> calc1,
    Calc<?> calc2 ) {
    PairedValues pairs = new PairedValues();
    final TupleCursor cursor = members.tupleCursor();
    int currentIteration = 0;
    Execution execution = CancellationChecker.executionOf( evaluator );
    final int savepoint = evaluator.savepoint();
    try {
      while ( cursor.forward() ) {
        CancellationChecker.checkCancelOrTimeout( currentIteration++, execution );
        cursor.setContext( evaluator );
        Object o1 = calc1.evaluate( evaluator );
        Object o2 = calc2.evaluate( evaluator );
        if ( o1 == NotLoaded.INSTANCE || o2 == NotLoaded.INSTANCE ) {
          // dirty pass; keep iterating so the batching cell reader sees
          // every dependent cell, but poison the result
          pairs.errorCount++;
        } else if ( NullSemantics.isNull( o1 ) || NullSemantics.isNull( o2 ) ) {
          // pairwise deletion: skip the tuple entirely
        } else if ( o1 instanceof Number n1 && o2 instanceof Number n2 ) {
          pairs.add( n1.doubleValue(), n2.doubleValue() );
        } else {
          pairs.errorCount++;
        }
      }
    } finally {
      evaluator.restore( savepoint );
    }
    return pairs;
  }

  /** Aligned x/y samples for the paired statistics (Covariance, Correlation). */
  private static final class PairedValues {
    private final List<Double> x = new ArrayList<>();
    private final List<Double> y = new ArrayList<>();
    int errorCount;

    void add( double v1, double v2 ) {
      x.add( v1 );
      y.add( v2 );
    }

    int size() {
      return x.size();
    }

    private static double mean( List<Double> values ) {
      CompensatedSum sum = new CompensatedSum();
      for ( Double v : values ) {
        sum.add( v );
      }
      return sum.value() / values.size();
    }

    private static double squaredDeviations( List<Double> values, double mean ) {
      CompensatedSum sum = new CompensatedSum();
      for ( Double v : values ) {
        double diff = v - mean;
        sum.add( diff * diff );
      }
      return sum.value();
    }

    double covariance( boolean biased ) {
      double meanX = mean( x );
      double meanY = mean( y );
      CompensatedSum covar = new CompensatedSum();
      for ( int i = 0; i < x.size(); i++ ) {
        covar.add( ( x.get( i ) - meanX ) * ( y.get( i ) - meanY ) );
      }
      return covar.value() / ( biased ? x.size() : x.size() - 1 );
    }

    double variance1( boolean biased ) {
      return squaredDeviations( x, mean( x ) ) / ( biased ? x.size() : x.size() - 1 );
    }

    double variance2( boolean biased ) {
      return squaredDeviations( y, mean( y ) ) / ( biased ? y.size() : y.size() - 1 );
    }
  }

  public static Object stdev(
    Evaluator evaluator,
    TupleList members,
    Calc exp,
    boolean biased ) {
    Object o = var( evaluator, members, exp, biased );
    return ( o instanceof Double )
      ? Double.valueOf( Math.sqrt( ( (Number) o ).doubleValue() ) )
      : o;
  }

  public static Object avg(
    Evaluator evaluator,
    TupleList members,
    Calc calc ) {
    SetValues sw = evaluateSet( evaluator, members, calc );
    if ( sw.errorCount > 0 ) {
      return Double.NaN;
    } else {
        return (sw.v.isEmpty())
            ? null
            : Double.valueOf(avg(sw));
    }
  }

  // TODO: parameterize inclusion of nulls; also, maybe make _avg a method of
  // setwrapper, so we can cache the result (i.e. for correl)
  private static double avg(SetValues sw ) {
    CompensatedSum sum = new CompensatedSum();
    for ( int i = 0; i < sw.v.size(); i++ ) {
      sum.add( ( (Number) sw.v.get( i ) ).doubleValue() );
    }
    // TODO: should look at context and optionally include nulls
    return sum.value() / sw.v.size();
  }

  public static Object sum(
    Evaluator evaluator,
    TupleList members,
    Calc exp ) {
    return sumDouble( evaluator, members, exp );
  }

  /**
   * Sums {@code exp} over {@code members}. Returns Java {@code null} (MDX
   * NULL) for an empty set.
 */
  public static Double sumDouble(
    Evaluator evaluator,
    TupleList members,
    Calc exp ) {
    SetValues sw = evaluateSet( evaluator, members, exp );
    if ( sw.errorCount > 0 ) {
      return Double.NaN;
    } else if ( sw.v.isEmpty() ) {
      return null;
    } else {
      CompensatedSum sum = new CompensatedSum();
      for ( int i = 0; i < sw.v.size(); i++ ) {
        sum.add( ( (Number) sw.v.get( i ) ).doubleValue() );
      }
      return sum.value();
    }
  }

  /**
   * Sums {@code exp} over {@code iterable}. Returns Java {@code null} (MDX
   * NULL) for an empty set — there is no primitive sentinel
   * anymore.
 */
  public static Double sumDouble(
    Evaluator evaluator,
    TupleIterable iterable,
    Calc exp ) {
    SetValues sw = evaluateSet( evaluator, iterable, exp );
    if ( sw.errorCount > 0 ) {
      return Double.NaN;
    } else if ( sw.v.isEmpty() ) {
      return null;
    } else {
      CompensatedSum sum = new CompensatedSum();
      for ( int i = 0; i < sw.v.size(); i++ ) {
        sum.add( ( (Number) sw.v.get( i ) ).doubleValue() );
      }
      return sum.value();
    }
  }

  public static int count(
    Evaluator evaluator,
    TupleIterable iterable,
    boolean includeEmpty ) {
    if ( iterable == null ) {
      return 0;
    }
    if ( includeEmpty ) {
      if ( iterable instanceof TupleList tupleList) {
        return tupleList.size();
      } else {
        int retval = 0;
        TupleCursor cursor = iterable.tupleCursor();
        while ( cursor.forward() ) {
          retval++;
        }
        return retval;
      }
    } else {
      int retval = 0;
      TupleCursor cursor = iterable.tupleCursor();
      while ( cursor.forward() ) {
        cursor.setContext( evaluator );
        if ( !evaluator.currentIsEmpty() ) {
          retval++;
        }
      }
      return retval;
    }
  }

  /**
   * Evaluates {@code exp} (if defined) over {@code members} to generate a {@link List} of {@link SetValues} objects,
   * which contains a {@link Double} value and meta information, unlike {@link #evaluateMembers}, which only produces
   * values.
   *
   *  exp != null
 */
  static SetValues evaluateSet(
    Evaluator evaluator,
    TupleIterable members,
    Calc calc ) {
    assert members != null;
    assert calc != null;
    assert calc.getType() instanceof ScalarType;

    // todo: treat constant exps as evaluateMembers() does
    SetValues retval = new SetValues();
    final TupleCursor cursor = members.tupleCursor();
    int currentIteration = 0;
    Execution execution = CancellationChecker.executionOf( evaluator );
    while ( cursor.forward() ) {
      CancellationChecker.checkCancelOrTimeout(
        currentIteration++, execution );
      cursor.setContext( evaluator );
      Object o = calc.evaluate( evaluator );
      if ( NullSemantics.isNull( o ) ) {
        retval.nullCount++;
      } else if ( o == NotLoaded.INSTANCE ) {
        // Carry on summing, so that if we are running in a
        // BatchingCellReader, we find out all the dependent cells we
        // need
        retval.errorCount++;
      } else if ( o instanceof Number number) {
        retval.v.add( number.doubleValue() );
      } else {
        retval.v.add( o );
      }
    }
    return retval;
  }

  /**
   * Evaluates one or more expressions against the member list returning a SetValues array. Where this differs very
   * significantly from the above evaluateSet methods is how it count null values and Throwables; this method adds nulls
   * to the SetValues Vector rather than not adding anything - as the above method does. The impact of this is that if,
   * for example, one was creating a list of x,y values then each list will have the same number of values (though some
   * might be null) - this allows higher level code to determine how to handle the lack of data rather than having a
   * non-equal number (if one is plotting x,y values it helps to have the same number and know where a potential gap is
   * the data is.
 */
  public static SetValues[] evaluateSet(
    Evaluator evaluator,
    TupleList list,
    DoubleCalc[] calcs ) {
    Util.assertPrecondition( calcs != null, "calcs != null" );

    // todo: treat constant exps as evaluateMembers() does
    SetValues[] retvals = new SetValues[ calcs.length ];
    for ( int i = 0; i < calcs.length; i++ ) {
      retvals[ i ] = new SetValues();
    }
    final TupleCursor cursor = list.tupleCursor();
    int currentIteration = 0;
    Execution execution = CancellationChecker.executionOf( evaluator );
    while ( cursor.forward() ) {
      CancellationChecker.checkCancelOrTimeout(
        currentIteration++, execution );
      cursor.setContext( evaluator );
      for ( int i = 0; i < calcs.length; i++ ) {
        DoubleCalc calc = calcs[ i ];
        SetValues retval = retvals[ i ];
        Double o = calc.evaluate( evaluator );
        if ( NullSemantics.isNull( o ) ) {
          retval.nullCount++;
          retval.v.add( null );
        } else {
          retval.v.add( o );
        }
        // TODO: If the expression yielded an error, carry on
        // summing, so that if we are running in a
        // BatchingCellReader, we find out all the dependent cells
        // we need
      }
    }
    return retvals;
  }

  // ~ Inner classes ---------------------------------------------------------


  public static class SetValues {
    public List<Object> v = new ArrayList<>();
    public int errorCount = 0;
    public int nullCount = 0;

    // private double avg = Double.NaN;
    // TODO: parameterize inclusion of nulls
    // by making this a method of the SetValues, we can cache the result
    // this allows its reuse in Correlation
    // public double getAverage() {
    //     if (avg == Double.NaN) {
    //         double sum = 0.0;
    //         for (int i = 0; i < resolvers.size(); i++) {
    //             sum += ((Number) resolvers.elementAt(i)).doubleValue();
    //         }
    //         // TODO: should look at context and optionally include nulls
    //         avg = sum / (double) resolvers.size();
    //     }
    //     return avg;
    // }
  }
}
