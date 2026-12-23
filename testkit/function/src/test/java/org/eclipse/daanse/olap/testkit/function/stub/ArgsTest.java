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
package org.eclipse.daanse.olap.testkit.function.stub;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;

import org.eclipse.daanse.olap.api.DataType;
import org.eclipse.daanse.olap.api.element.Dimension;
import org.eclipse.daanse.olap.api.element.Hierarchy;
import org.eclipse.daanse.olap.api.query.component.Expression;
import org.eclipse.daanse.olap.api.query.component.HierarchyExpression;
import org.eclipse.daanse.olap.api.query.component.Literal;
import org.junit.jupiter.api.Test;

/**
 * Args builds argument lists of real nodes for a resolver that checks the node and not only the category: literals
 * of every kind and element expressions.
 */
class ArgsTest {

    @Test
    void literalsAreLiteralNodesOfTheirCategory() {
        Expression number = Args.numericLiteral(7);
        assertInstanceOf(Literal.class, number);
        assertEquals(DataType.NUMERIC, number.getCategory());
        assertEquals(DataType.NUMERIC, Args.numericLiteral(BigDecimal.TEN).getCategory());
        assertEquals(DataType.STRING, Args.stringLiteral("x").getCategory());
        assertEquals(DataType.SYMBOL, Args.symbolLiteral("ASC").getCategory());
        assertInstanceOf(Literal.class, Args.nullLiteral());
    }

    @Test
    void listsKeepTheGivenNodesAndCategoriesBecomeTypedStubs() {
        Expression a = Args.stringLiteral("a");
        assertSame(a, Args.of(a)[0]);
        assertEquals(0, Args.none().length);
        Expression[] stubs = Args.of(DataType.SET, DataType.NUMERIC);
        assertEquals(DataType.SET, stubs[0].getCategory());
        assertEquals(DataType.NUMERIC, stubs[1].getCategory());
    }

    @Test
    void elementExpressionsCarryTheirElement() {
        Hierarchy hierarchy = mock(Hierarchy.class);
        Dimension dimension = mock(Dimension.class);
        when(hierarchy.getDimension()).thenReturn(dimension);
        Expression expression = Args.hierarchyExpression(hierarchy);
        assertInstanceOf(HierarchyExpression.class, expression);
        assertSame(hierarchy, ((HierarchyExpression) expression).getHierarchy());
        assertEquals(DataType.HIERARCHY, expression.getCategory());
        assertEquals(DataType.DIMENSION, Args.dimensionExpression(dimension).getCategory());
    }
}
