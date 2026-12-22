/*
 * This software is subject to the terms of the Eclipse Public License v1.0
 * Agreement, available at the following URL:
 * http://www.eclipse.org/legal/epl-v10.html.
 * You must accept the terms of that agreement to use this software.
 *
 * Copyright (C) 1999-2005 Julian Hyde
 * Copyright (C) 2005-2017 Hitachi Vantara and others
 * All Rights Reserved.
 *
 * Contributors:
 *  SmartCity Jena - refactor, clean API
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
package org.eclipse.daanse.olap.api.element;

import java.util.Collections;
import java.util.List;
import java.util.Optional;

import org.eclipse.daanse.olap.api.formatter.MemberFormatter;

/**
 * A Level is a group of Members in a Hierarchy, all with the same attributes
 * and at the same depth in the hierarchy.
 *
 * @author jhyde, 1 March, 1999
 */
public interface Level extends OlapElement, MetaElement {

    /**
     * Returns the depth of this level.
     *
     *
     * Note #1: In an access-controlled context, the first visible level of a
     * hierarchy (as returned by CatalogReader#getHierarchyLevels) may not have a
     * depth of 0.
     *
     *
     *
     * Note #2: In a parent-child hierarchy, the depth of a member (as returned by
     * CatalogReader#getMemberDepth) may not be the same as the depth of its level.
     */
    int getDepth();

    @Override
    Hierarchy getHierarchy();

    Level getChildLevel();

    Level getParentLevel();

    boolean isAll();

    /**
     * The attribute this level stands for, as Analysis Services builds hierarchies of attributes: levels of two
     * hierarchies of a dimension over the same key are one attribute, and an attribute above another in some hierarchy
     * of the dimension is the coarser of the two (setting a member overwrites the hierarchies related so, switch
     * {@code attributeOverwrite}). Compared by {@code equals}; the level itself where it names no key.
     */
    default Object attribute() {
        return this;
    }

    /**
     * The name of the attribute this level shows: a level of a user hierarchy may be named otherwise than its
     * attribute. The level's own name where the catalog names no attribute.
     */
    default String attributeName() {
        return getName();
    }

    boolean areMembersUnique();

    LevelType getLevelType();

    /** Returns properties defined against this level. */
    Property[] getProperties();

    /** Returns properties defined against this level and parent levels. */
    Property[] getInheritedProperties();

    /**
     * Returns the object that is used to format members of this level.
     */
    MemberFormatter getMemberFormatter();

    /**
     * Returns the approximate number of members in this level, or Integer#MIN_VALUE
     * if no approximation is known.
     */
    int getApproxRowCount();

    int getCardinality();

    List<Member> getMembers();

    boolean isUnique();

    /**
     * Whether the members of this level carry an order key of their own, so that siblings can be
     * ordered by it instead of by their ordinal.
     */
    default boolean hasOrderKey() {
        return false;
    }

    boolean isParentChild();

    boolean isParentAsLeafEnable();

    String getParentAsLeafNameFormat();

    default HideMemberCondition getHideMemberCondition() {
        return HideMemberCondition.NEVER;
    }

    /**
     * The kind of value the keys of this level's members hold, said in the vocabulary a property uses for
     * its own values. An art that does not say answers {@link Property.Datatype#TYPE_OTHER}, and a client
     * that has to name a type then falls back on text.
     *
     * <p>A relational level knows the SQL type of its key column and may be asked for that instead
     * (see {@code RelationalLevel}); this answer is the one every art can give.
     *
     * @return the kind of value a key holds
     */
    default Property.Datatype getKeyType() {
        return Property.Datatype.TYPE_OTHER;
    }

    /**
     * The kind of value the keys of this level hold as a client is told it ({@code LEVEL_DBTYPE}): the kind the level
     * says ({@link #getKeyType()}) where nothing more is known.
     *
     * @return the kind of value a client is told the keys hold
     */
    default Property.Datatype getKeyColumnType() {
        return getKeyType();
    }

    /**
     * The kinds of the columns of the members' keys, one per column, the first column first: the properties KEY0,
     * KEY1, ... a client reads. One part of the kind of {@link #getKeyColumnType()} where nothing more is known.
     *
     * @return the kinds of the parts of a key, one at least
     */
    default List<Property.Datatype> keyPartTypes() {
        return Collections.singletonList(getKeyColumnType());
    }

    /**
     * The kind of the value a member of this level holds (MEMBER_VALUE): that of its key as a client is told it where
     * the level has no value column.
     *
     * @return the kind of a member's value
     */
    default Property.Datatype memberValueType() {
        return getKeyColumnType();
    }

    default Optional<OrderByProperty> getOrderByProperty() {
        return Optional.empty();
    }

    /**
     * How many columns the key of a member of this level has: one, or each column of a key of several (Analysis
     * Services' KeyColumns).
     *
     * @return the number of key columns, at least one
     */
    default int keyColumnCount() {
        return 1;
    }

    /**
     * Whether the members' names are read from a column other than their key (Analysis Services: a NameColumn beside
     * the KeyColumns), so that a key shows apart from the name. False where the key is the name.
     */
    default boolean namedApartFromKey() {
        return false;
    }

    /**
     * Whether a member's value (MEMBER_VALUE) is read from a column of its own (Analysis Services' ValueColumn).
     * False where the value is the name or the key.
     */
    default boolean hasValueColumn() {
        return false;
    }

    /**
     * Whether the members' value is read from a column of its own, apart from their name (Analysis Services'
     * ValueColumn beside the NameColumn), which a dimension's table shows as the column {@code <Attr>.Value}. False
     * where the value is read from the name column.
     */
    default boolean valueApartFromName() {
        return hasValueColumn();
    }

    /**
     * Whether the members are in the order of their keys: no column of their own orders them. A numeric key in another
     * order is shown apart from the name, as Analysis Services shows an attribute ordered by its name.
     */
    default boolean orderedByKey() {
        return true;
    }

    /**
     * Whether a member's key may be empty: a column of the key may be left empty by a row. Then a member may have no
     * usable key, as Analysis Services shows a unique name beside the key of such an attribute.
     */
    default boolean keyMayBeEmpty() {
        return false;
    }

    /** Whether the members are buckets the values of the key fall into (Analysis Services' discretization). */
    default boolean isDiscretized() {
        return false;
    }

}
