/*
 * Copyright (c) 2026 Contributors to the Eclipse Foundation.
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 * SPDX-License-Identifier: EPL-2.0
 *
 * Contributors:
 *   Stefan Bischof (bipolis.org) - initial
 */
package org.eclipse.daanse.olap.calc.base;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import org.eclipse.daanse.olap.api.calc.Calc;
import org.eclipse.daanse.olap.api.calc.ResultStyle;
import org.eclipse.daanse.olap.api.calc.tuple.TupleIterable;
import org.eclipse.daanse.olap.api.calc.tuple.TupleList;
import org.eclipse.daanse.olap.api.element.Hierarchy;
import org.eclipse.daanse.olap.api.evaluator.Evaluator;
import org.eclipse.daanse.olap.api.type.MemberType;
import org.eclipse.daanse.olap.api.type.NumericType;
import org.eclipse.daanse.olap.api.type.SetType;
import org.eclipse.daanse.olap.api.type.StringType;
import org.eclipse.daanse.olap.api.type.Type;
import org.eclipse.daanse.olap.calc.base.constant.ConstantDoubleCalc;
import org.eclipse.daanse.olap.calc.base.nested.AbstractNestedByteCalc;
import org.eclipse.daanse.olap.calc.base.nested.AbstractNestedDoubleCalc;
import org.eclipse.daanse.olap.calc.base.nested.AbstractNestedTupleIterableCalc;
import org.eclipse.daanse.olap.calc.base.nested.AbstractNestedTupleListCalc;
import org.junit.jupiter.api.Test;

/**
 * Constant and nested calcs: what they answer, what they depend on and what they refuse.
 */
class ConstantAndNestedCalcsTest {

    static final class Nested extends AbstractNestedDoubleCalc {
        Nested(Type type, Calc<?>... children) {
            super(type, children);
        }

        @Override
        public Double evaluateInternal(Evaluator evaluator) {
            return 0.0;
        }
    }

    @Test
    void aConstantAnswersItsValueWithoutAnEvaluatorAndDependsOnNothing() {
        ConstantDoubleCalc constant = new ConstantDoubleCalc(NumericType.INSTANCE, 2.5);
        assertThat(constant.evaluate(null)).isEqualTo(2.5);
        assertThat(constant.dependsOn(mock(Hierarchy.class))).isFalse();
        // a constant with a value is never null, one without is a plain value
        assertThat(constant.getResultStyle()).isEqualTo(ResultStyle.VALUE_NOT_NULL);
        assertThat(new ConstantDoubleCalc(NumericType.INSTANCE, null).getResultStyle()).isEqualTo(ResultStyle.VALUE);
    }

    @Test
    void aNestedCalcTakesNoChildrenAsNoneAndDependsOnWhatAChildDependsOn() {
        Nested none = new Nested(NumericType.INSTANCE, (Calc<?>[]) null);
        assertThat(none.getChildCalcs()).isEmpty();
        assertThat(none.dependsOn(mock(Hierarchy.class))).isFalse();

        Hierarchy geo = mock(Hierarchy.class);
        Calc<?> dependent = mock(Calc.class);
        when(dependent.dependsOn(geo)).thenReturn(true);
        ConstantDoubleCalc independent = new ConstantDoubleCalc(NumericType.INSTANCE, 1.0);
        Nested nested = new Nested(NumericType.INSTANCE, independent, dependent, null);
        assertThat(nested.dependsOn(geo)).isTrue();
        assertThat(nested.getChildCalc(0, ConstantDoubleCalc.class)).isSameAs(independent);
        assertThat(nested.getChildCalc(2, ConstantDoubleCalc.class)).isNull();
        assertThatThrownBy(() -> nested.getChildCalc(1, ConstantDoubleCalc.class)).isInstanceOf(ClassCastException.class);
    }

    @Test
    void aTypedNestedCalcRefusesAnotherTypeNamingBoth() {
        assertThatThrownBy(() -> new Nested(StringType.INSTANCE)).hasMessageContaining("Expecting Type")
                .hasMessageContaining("NumericType").hasMessageContaining("but was");
    }

    static final class NestedIterable extends AbstractNestedTupleIterableCalc {
        NestedIterable(Type type) {
            super(type);
        }

        @Override
        public TupleIterable evaluateInternal(Evaluator evaluator) {
            return null;
        }
    }

    static final class NestedList extends AbstractNestedTupleListCalc {
        NestedList(Type type, boolean mutable) {
            super(type, mutable);
        }

        @Override
        public TupleList evaluateInternal(Evaluator evaluator) {
            return null;
        }
    }

    @Test
    void aNestedSetCalcReportsItsStyleAndRefusesANonSetTypeWhenBuilt() {
        SetType set = new SetType(
                MemberType.Unknown);
        assertThat(new NestedIterable(set).getResultStyle()).isEqualTo(ResultStyle.ITERABLE);
        assertThat(new NestedList(set, true).getResultStyle()).isEqualTo(ResultStyle.MUTABLE_LIST);
        assertThat(new NestedList(set, false).getResultStyle()).isEqualTo(ResultStyle.LIST);
        assertThatThrownBy(() -> new NestedIterable(MemberType.Unknown))
                .hasMessageContaining("Expecting Type").hasMessageContaining("SetType");
        assertThatThrownBy(() -> new NestedList(MemberType.Unknown, true))
                .hasMessageContaining("Expecting Type").hasMessageContaining("SetType");
    }

    static final class NestedByte extends AbstractNestedByteCalc {
        NestedByte(Type type) {
            super(type);
        }

        @Override
        public Byte evaluateInternal(Evaluator evaluator) {
            return 0;
        }
    }

    @Test
    void aByteCalcTakesANumberAndRefusesText() {
        assertThat(new NestedByte(NumericType.INSTANCE).getType()).isEqualTo(NumericType.INSTANCE);
        assertThatThrownBy(() -> new NestedByte(StringType.INSTANCE)).hasMessageContaining("Expecting Type")
                .hasMessageContaining("NumericType");
    }
}
