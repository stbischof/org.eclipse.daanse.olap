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
package org.eclipse.daanse.olap.fun.sort;

import java.util.Comparator;

import org.eclipse.daanse.olap.calc.base.NullSemantics;

/**
 * The order of single values: doubles in the total order of MDX and cell values as NullSemantics compares them;
 * and the descending order of the values a set's members map to.
 */
public final class ValueOrder {

    private ValueOrder() {
    }

  /**
   * Compares double-precision values according to MDX semantics.
   *
   * MDX requires a total order:
   *
   * -inf &lt; ... &lt; -1 &lt; ... &lt; 0 &lt; ... &lt; NaN &lt; +inf
   *
   * which differs from Java semantics with regard to {@link Double#NaN}.
   * A primitive {@code double} cannot carry MDX NULL; NULL
   * ordering exists only at the boxed/object level
   * ({@link #compareValues(Object, Object)}).
 */
  public static int compareValues( double d1, double d2 ) {
    return NullSemantics.compare( d1, d2 );
  }

  /**
   * Compares two cell values.
   *
   * Nulls compare last, exceptions (including the
   * object which indicates the the cell is not in the cache yet) next, then numbers and strings are compared by value.
   *
   * @param value0 First cell value
   * @param value1 Second cell value
   * @return -1, 0, or 1, depending upon whether first cell value is less than, equal to, or greater than the second
 */
  public static int compareValues( Object value0, Object value1 ) {
    return NullSemantics.compareCellValues( value0, value1 );
  }

  /**
   * Compares cell values, so that larger values compare first.
   *
   * Nulls compare last, exceptions (including the
   * object which indicates the the cell is not in the cache yet) next, then numbers and strings are compared by value.
 */
  public static class DescendingValueComparator implements Comparator<Object> {
    /**
     * The singleton.
 */
    public static final DescendingValueComparator instance =
      new DescendingValueComparator();

    @Override
    public int compare(Object o1, Object o2) {
      return -compareValues(o1, o2);
    }
  }
}
