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
package org.eclipse.daanse.olap.api.element;

import java.util.List;
import java.util.Map;

/**
 * How a stored measure's cell is worked out from cells at a leaf level of one hierarchy rather than read as
 * one cell: the cell runs over the members of the leaf level below its own member of that hierarchy, reads
 * the measure's additive value at each, and makes one value of them.
 *
 * <p>Analysis Services does this for measures that do not add up over time (AverageOfChildren, FirstNonEmpty,
 * LastNonEmpty) and for measure expressions, which multiply or divide a measure by another one before
 * anything is summed: sales in several currencies are converted at each day's rate.
 */
public sealed interface LeafWise {

    /** The level whose members the cell runs over. */
    Level leaf();

    /** Whether a cell is worked out from the leaves at all; where not, it is read as one cell. */
    default boolean readsLeaves() {
        return true;
    }

    /**
     * Analysis Services' ByAccount: over time, a cell takes what the account type of its account says -- the
     * type the property of the first account hierarchy that stands at an account names, made a combination of
     * the leaves by {@code combines}; a type not in it, and an account without one, sum as any measure does.
     *
     * @param leaf         the leaf level of the time hierarchy, at the granularity of the measure's group;
     *                     {@code null} where the group varies by no time dimension
     * @param accounts     the hierarchies of the account dimension whose members carry the type (a
     *                     parent-child hierarchy of accounts and the attribute hierarchy of its key)
     * @param typeProperty the property of an account's member that names its type
     * @param combines     how the leaves of each type that does not sum make the cell's value, by every value
     *                     that stands for the type
     */
    record ByAccount(Level leaf, List<Hierarchy> accounts, String typeProperty,
            Map<String, Combine> combines) implements LeafWise {

        public ByAccount {
            accounts = List.copyOf(accounts);
            combines = Map.copyOf(combines);
        }

        @Override
        public boolean readsLeaves() {
            return leaf != null && !accounts.isEmpty() && !combines.isEmpty();
        }
    }

    /** How the values at the leaves of a measure that does not add up over time make the cell's. */
    enum Combine {
        /** The mean of the leaves with a value (AverageOfChildren). */
        AVERAGE,
        /** The value of the first leaf with one (FirstNonEmpty). */
        FIRST,
        /** The value of the last leaf with one (LastNonEmpty). */
        LAST,
        /** The value of the first leaf, with or without one (FirstChild): an empty first leaf makes the cell empty. */
        FIRST_CHILD,
        /** The value of the last leaf, with or without one (LastChild): an empty last leaf makes the cell empty. */
        LAST_CHILD
    }

    /**
     * A measure that adds up over every dimension but one: over the leaves of that one, its time, it takes their mean,
     * first or last value.
     *
     * @param leaf    the leaf level of the time hierarchy, at the granularity of the measure's group
     * @param combine how the leaves' values make the cell's
     */
    record OverTime(Level leaf, Combine combine) implements LeafWise {
    }

    /** The operator of a measure expression. */
    enum Operator {
        MULTIPLY, DIVIDE
    }

    /**
     * A measure expression: at each leaf, the measure's value multiplied or divided by another measure's value there,
     * cut to the measure's scale, and the results summed. A cell that stands at the direct slice reads the measure as
     * stored.
     *
     * @param leaf        the leaf level of the dimension the two measures' groups share, at the other group's
     *                    granularity
     * @param operator    the operator
     * @param measure     the other measure
     * @param scale       the decimals each leaf's result is cut to, towards zero (Analysis Services' Currency: 4);
     *                    {@code null} for none
     * @param directSlice the members at which the cell reads the measure as stored; empty for none
     */
    record Expression(Level leaf, Operator operator, Member measure, Integer scale, List<Member> directSlice)
            implements LeafWise {

        public Expression {
            directSlice = List.copyOf(directSlice);
        }
    }
}
