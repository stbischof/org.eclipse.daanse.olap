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
package org.eclipse.daanse.olap.metadata.model;

import java.util.Objects;

/**
 * A measure multiplied or divided by another one before it is summed (Analysis Services' MeasureExpression,
 * {@code [Sales] / [Rate]}): the other measure lies in the bridge group of a many-to-many dimension of this
 * measure's group, and the product or quotient is taken at each leaf of the dimension the two groups share --
 * each day's sales converted at that day's rate into the currency a cell asks for.
 *
 * @param operator the operator
 * @param measure  the other measure, by its name in the cube
 * @param scale    the decimals each leaf's result is cut to, towards zero, as the measure's type keeps it
 *                 (Analysis Services' Currency: 4); {@code null} to keep every decimal
 */
public record MeasureExpressionDef(Operator operator, String measure, Integer scale) {

    /** The operators a measure expression knows: Analysis Services allows the product and the quotient only. */
    public enum Operator {
        MULTIPLY, DIVIDE
    }

    public MeasureExpressionDef {
        Objects.requireNonNull(operator, "operator");
        Objects.requireNonNull(measure, "measure");
    }
}
