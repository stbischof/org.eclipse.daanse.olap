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
package org.eclipse.daanse.olap.calc.base.value;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import org.eclipse.daanse.olap.api.calc.ResultStyle;
import org.eclipse.daanse.olap.api.element.Hierarchy;
import org.eclipse.daanse.olap.api.evaluator.Evaluator;
import org.eclipse.daanse.olap.api.exception.OlapRuntimeException;
import org.eclipse.daanse.olap.api.result.NotLoaded;
import org.eclipse.daanse.olap.api.type.NumericType;
import org.junit.jupiter.api.Test;

class CurrentValueDoubleCalcTest {

    private final CurrentValueDoubleCalc calc = new CurrentValueDoubleCalc(NumericType.INSTANCE);

    private Double evaluate(Object currentValue) {
        Evaluator evaluator = mock(Evaluator.class);
        when(evaluator.evaluateCurrent()).thenReturn(currentValue);
        return calc.evaluate(evaluator);
    }

    @Test
    void numbersBecomeDoubles() {
        assertThat(evaluate(3)).isEqualTo(3.0);
        assertThat(evaluate(2.5)).isEqualTo(2.5);
        assertThat(evaluate(null)).isNull();
    }

    @Test
    void aCellThatIsNotLoadedYetIsNoError() {
        // a reader that defers cells answers NotLoaded in the pass that collects them
        assertThat(evaluate(NotLoaded.INSTANCE)).isEqualTo(0.0);
    }

    @Test
    void anythingElseIsADiagnosedError() {
        assertThatThrownBy(() -> evaluate("text")).isInstanceOf(OlapRuntimeException.class)
                .hasMessageContaining("text");
    }

    @Test
    void anErrorValueOfTheCellIsNoNumberAndSaysWhatItIs() {
        assertThatThrownBy(() -> evaluate(new IllegalStateException("broken cell"))).isInstanceOf(OlapRuntimeException.class)
                .hasMessageContaining("broken cell");
    }

    @Test
    void itReadsTheCurrentCellSoItDependsOnEveryHierarchyAndIsAPlainValue() {
        assertThat(calc.dependsOn(mock(Hierarchy.class))).isTrue();
        assertThat(calc.getResultStyle()).isEqualTo(ResultStyle.VALUE);
    }
}
