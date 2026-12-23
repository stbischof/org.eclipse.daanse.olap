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
 *   SmartCity Jena - initial
 *   Stefan Bischof (bipolis.org) - initial
 */
package org.eclipse.daanse.olap.calc.base;

import java.time.LocalDateTime;
import java.util.Date;
import java.util.List;
import java.util.Locale;

import org.eclipse.daanse.olap.api.catalog.CatalogReader;
import org.eclipse.daanse.olap.api.element.Dimension;
import org.eclipse.daanse.olap.api.element.Hierarchy;
import org.eclipse.daanse.olap.api.element.Level;
import org.eclipse.daanse.olap.api.element.MatchType;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.element.MetaData;
import org.eclipse.daanse.olap.api.element.OlapElement;
import org.eclipse.daanse.olap.api.query.Segment;
import org.eclipse.daanse.olap.api.query.component.Expression;
import org.eclipse.daanse.olap.api.result.NotLoaded;
import org.eclipse.daanse.olap.api.type.MemberType;
import org.eclipse.daanse.olap.api.type.TupleType;
import org.eclipse.daanse.olap.api.type.Type;
import org.eclipse.daanse.olap.common.ExecutionConfig;
import org.eclipse.daanse.olap.common.Util;
import org.eclipse.daanse.olap.element.OlapMetaDataBase;
import org.eclipse.daanse.olap.element.PropertyBase;
import org.eclipse.daanse.olap.fun.sort.OrderKey;

/**
 * Single home of the MDX NULL semantics of the calculation layer: the NULL
 * checks and the MSAS-compatible value ordering.
 *
 * <p>
 * MDX NULL is represented as Java {@code null} throughout the calc and cell
 * layers. The comparison methods define the total order used by sorts and
 * rank functions: {@code -Inf < values < NaN < +Inf} for numbers, with NULL
 * (and the not-yet-loaded marker of the dirty evaluation pass) sorting below
 * everything at the object level.
 */
public final class NullSemantics {

    private NullSemantics() {
        // utility class
    }

    /**
     * Boxed NULL check: MDX NULL in the {@code Double} calc world is Java
     * {@code null}.
     */
    public static boolean isNull(Double v) {
        return v == null;
    }

    /**
     * Object-level NULL check: MDX NULL at the cell/object level is Java
     * {@code null}.
     */
    public static boolean isNull(Object o) {
        return o == null;
    }

    /**
     * Compares two unboxed cell values forming the total order
     * {@code -Inf < values < NaN < +Inf} (MSAS-compatible NaN placement).
     *
     * <p>
     * A primitive {@code double} cannot carry MDX NULL (NULL is Java
     * {@code null} at the boxed level, handled by
     * {@link #compareCellValues(Object, Object)}), so this order has no NULL
     * slot.
     */
    public static int compare(double d1, double d2) {
        if (Double.isNaN(d1)) {
            if (d2 == Double.POSITIVE_INFINITY) {
                return -1;
            } else if (Double.isNaN(d2)) {
                return 0;
            } else {
                return 1;
            }
        } else if (Double.isNaN(d2)) {
            if (d1 == Double.POSITIVE_INFINITY) {
                return 1;
            } else {
                return -1;
            }
        } else if (d1 == d2) {
            return 0;
        } else if (d1 < d2) {
            return -1;
        } else {
            return 1;
        }
    }

    /**
     * Compares two boxed/object cell values: Java {@code null} (MDX NULL)
     * sorts below everything including {@code -Infinity}, the
     * {@link NotLoaded} marker of the dirty evaluation pass next, then typed
     * values are compared — Strings case-insensitively, Numbers by the
     * unboxed order of {@link #compare(double, double)}, dates and
     * {@link OrderKey}s naturally.
     */
    public static int compareCellValues(Object value0, Object value1) {
        if (value0 == value1) {
            return 0;
        }
        // null is less than anything else
        if (value0 == null) {
            return -1;
        }
        if (value1 == null) {
            return 1;
        }

        if (value0 == NotLoaded.INSTANCE) {
            // the left value is not in cache; continue as best as we can
            return -1;
        } else if (value1 == NotLoaded.INSTANCE) {
            // the right value is not in cache; continue as best as we can
            return 1;
        } else if (value0 instanceof String str && value1 instanceof String other) {
            return str.compareToIgnoreCase(other);
        } else if (value0 instanceof Number numberValue0 && value1 instanceof Number numberValue1) {
            return compare(numberValue0.doubleValue(), numberValue1.doubleValue());
        } else if (value0 instanceof Date date && value1 instanceof Date other) {
            return date.compareTo(other);
        } else if (value0 instanceof LocalDateTime localDateTime && value1 instanceof LocalDateTime other) {
            return localDateTime.compareTo(other);
        } else if (value0 instanceof OrderKey orderKey && value1 instanceof OrderKey orderKeyOther) {
            return orderKey.compareTo(orderKeyOther);
        } else {
            // mixed or unknown kinds are refused naming both, not with a bare ClassCastException
            //
            throw Util.newInternal("cannot compare " + value0.getClass().getSimpleName() + " " + value0 + " with "
                    + value1.getClass().getSimpleName() + " " + value1);
        }
    }

  public static final NullMember NullMember = new NullMember();

//  /**
//   * Special value which indicates that an {@code int} computation has returned the MDX null value. See {@link
//   * org.eclipse.daanse.olap.calc.api.IntegerCalc}.
// */
//  public static final int INTEGER_NULL = Integer.MIN_VALUE + 1;

  /**
   * Null value in three-valued boolean logic. Actually, a placeholder until we actually implement 3VL.
 */
  public static final boolean BOOLEAN_NULL = false;

  /**
   * Returns whether one of the members in a tuple is null.
 */
  public static boolean tupleContainsNullMember( Member[] tuple ) {
    for ( Member member : tuple ) {
      if ( member.isNull() ) {
        return true;
      }
    }
    return false;
  }

  /**
   * Returns whether one of the members in a tuple is null.
 */
  public static boolean tupleContainsNullMember( List<Member> tuple ) {
    for ( Member member : tuple ) {
      if ( member.isNull() ) {
        return true;
      }
    }
    return false;
  }

  public static Member[] makeNullTuple( final TupleType tupleType ) {
    final Type[] elementTypes = tupleType.elementTypes();
    Member[] members = new Member[ elementTypes.length ];
    for ( int i = 0; i < elementTypes.length; i++ ) {
      MemberType type = (MemberType) elementTypes[ i ];
      members[ i ] = makeNullMember( type );
    }
    return members;
  }

  public static Member makeNullMember( MemberType memberType ) {
    Hierarchy hierarchy = memberType.getHierarchy();
    if ( hierarchy == null ) {
      return NullMember;
    }
    return hierarchy.getNullMember();
  }

  /**
   * Null member of unknown hierarchy.
 */
  private static class NullMember implements Member {
    /**
     * Named as the null member of a hierarchy is (the context's nullMemberRepresentation, "#null" by default): the
     * item of an empty set reached .Name and failed the whole query with UnsupportedOperationException. SSAS answers
     * an empty cell for the name of every null member; Daanse names both kinds alike.
     * It has no level (null); what would need a hierarchy (hierarchy, dimension, member type) still refuses.
     */
    private static String name() {
      return ExecutionConfig.current().nullMemberRepresentation();
    }

    @Override
	public Member getParentMember() {
      return null;
    }

    @Override
	public Level getLevel() {
      return null;
    }

    @Override
	public Hierarchy getHierarchy() {
      throw new UnsupportedOperationException();
    }

    @Override
	public String getParentUniqueName() {
      return null;
    }

    @Override
	public MemberType getMemberType() {
      throw new UnsupportedOperationException();
    }

    @Override
	public boolean isParentChildLeaf() {
      return false;
    }

    @Override
	public boolean isParentChildPhysicalMember() {
      return false;
    }

    @Override
	public void setName( String name ) {
      throw new UnsupportedOperationException();
    }

    @Override
	public boolean isAll() {
      return false;
    }

    @Override
	public boolean isMeasure() {
      return false;
    }

    @Override
	public boolean isNull() {
      return true;
    }

    @Override
	public boolean isChildOrEqualTo( Member member ) {
      return member == this;
    }

    @Override
	public boolean isCalculated() {
      return false;
    }

    @Override
	public boolean isEvaluated() {
      return false;
    }

    @Override
	public int getSolveOrder() {
      return 0;
    }

    @Override
	public Expression getExpression() {
      throw new UnsupportedOperationException();
    }

    @Override
	public List<Member> getAncestorMembers() {
      return List.of();
    }

    @Override
	public boolean isCalculatedInQuery() {
      return false;
    }

    @Override
	public Object getPropertyValue( String propertyName ) {
      return null;
    }

    @Override
	public Object getPropertyValue( String propertyName, boolean matchCase ) {
      return null;
    }

    @Override
	public String getPropertyFormattedValue( String propertyName ) {
      return null;
    }

    @Override
	public void setProperty( String name, Object value ) {
      throw new UnsupportedOperationException();
    }

    @Override
	public PropertyBase[] getProperties() {
      throw new UnsupportedOperationException();
    }

    @Override
	public int getOrdinal() {
      return -1;
    }

    @Override
	public Comparable getOrderKey() {
      throw new UnsupportedOperationException();
    }

    @Override
	public boolean isHidden() {
      return false;
    }

    @Override
	public int getDepth() {
      return 0;
    }

    @Override
	public Member getDataMember() {
      return null;
    }

    @Override
	public String getUniqueName() {
      return "[" + name() + "]";
    }

    @Override public boolean isOnSameHierarchyChain( Member otherMember ) {
      return otherMember == this;
    }

    @Override
	public String getName() {
      return name();
    }

    @Override
	public String getDescription() {
      return null;
    }

    @Override
	public OlapElement lookupChild(
        CatalogReader schemaReader, Segment s, MatchType matchType ) {
      throw new UnsupportedOperationException();
    }

    @Override
	public String getQualifiedName() {
      return "Member '" + getUniqueName() + "'";
    }

    @Override
	public String getCaption() {
      return name();
    }

    @Override
	public String getLocalized( LocalizedProperty prop, Locale locale ) {
      return prop == LocalizedProperty.CAPTION ? name() : null;
    }

    @Override
	public boolean isVisible() {
      return true;
    }

    @Override
	public Dimension getDimension() {
      throw new UnsupportedOperationException();
    }

    @Override
	public MetaData getMetaData() {
      return OlapMetaDataBase.empty();
    }

    @Override
	public int compareTo( Object o ) {
      throw new UnsupportedOperationException();
    }




  }
}
