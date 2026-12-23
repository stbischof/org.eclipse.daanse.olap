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
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.EnumSet;

import org.eclipse.daanse.olap.api.DataType;
import org.eclipse.daanse.olap.api.calc.compiler.ExpressionCompiler;
import org.eclipse.daanse.olap.api.query.Validator;
import org.eclipse.daanse.olap.api.query.component.visit.QueryComponentVisitor;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * A stub carries a type for resolution only: every representable category reads back as itself, three cannot be
 * represented and say so, and compiling or visiting a stub is refused with a hint.
 */
class TypedExpressionStubTest {

    static final EnumSet<DataType> NOT_REPRESENTABLE = EnumSet.of(DataType.CUBE, DataType.ARRAY, DataType.UNKNOWN);

    @ParameterizedTest
    @EnumSource(DataType.class)
    void everyRepresentableCategoryReadsBackAsItself(DataType category) {
        if (NOT_REPRESENTABLE.contains(category)) {
            IllegalArgumentException refused = assertThrows(IllegalArgumentException.class,
                    () -> TypedExpressionStub.ofCategory(category));
            assertTrue(refused.getMessage().contains(category.name()), refused.getMessage());
            assertTrue(refused.getMessage().contains("stage B"), refused.getMessage());
            return;
        }
        TypedExpressionStub stub = TypedExpressionStub.ofCategory(category);
        assertEquals(category, stub.getCategory());
        assertSame(stub, stub.cloneExp());
        assertSame(stub, stub.accept((Validator) null));
    }

    @Test
    void theNamedStubsHaveTheirCategories() {
        assertEquals(DataType.SET, TypedExpressionStub.set().getCategory());
        assertEquals(DataType.SET, TypedExpressionStub.setOfTuples(3).getCategory());
        assertEquals(DataType.TUPLE, TypedExpressionStub.tuple(2).getCategory());
        assertEquals(DataType.MEMBER, TypedExpressionStub.member().getCategory());
        assertEquals(DataType.INTEGER, TypedExpressionStub.integer().getCategory());
        assertEquals(DataType.NUMERIC, TypedExpressionStub.numeric().getCategory());
        assertEquals(DataType.STRING, TypedExpressionStub.string().getCategory());
        assertEquals(DataType.LOGICAL, TypedExpressionStub.logical().getCategory());
        assertEquals(DataType.DATE_TIME, TypedExpressionStub.dateTime().getCategory());
        assertEquals(DataType.LEVEL, TypedExpressionStub.level().getCategory());
        assertEquals(DataType.HIERARCHY, TypedExpressionStub.hierarchy().getCategory());
        assertEquals(DataType.DIMENSION, TypedExpressionStub.dimension().getCategory());
        assertEquals(DataType.SYMBOL, TypedExpressionStub.symbol().getCategory());
        assertEquals(DataType.VALUE, TypedExpressionStub.value().getCategory());
        assertEquals(DataType.NULL, TypedExpressionStub.nullExpression().getCategory());
        assertEquals(DataType.EMPTY, TypedExpressionStub.empty().getCategory());
    }

    @Test
    void compilingOrVisitingAStubIsRefusedWithAHint() {
        TypedExpressionStub stub = TypedExpressionStub.numeric();
        UnsupportedOperationException compile = assertThrows(UnsupportedOperationException.class,
                () -> stub.accept((ExpressionCompiler) null));
        assertTrue(compile.getMessage().contains("CalcAssertions"), compile.getMessage());
        UnsupportedOperationException visit = assertThrows(UnsupportedOperationException.class,
                () -> stub.accept((QueryComponentVisitor) null));
        assertTrue(visit.getMessage().contains("cannot be compiled"), visit.getMessage());
        assertEquals("<" + DataType.NUMERIC.getPrettyName() + ">", stub.toString());
    }
}
