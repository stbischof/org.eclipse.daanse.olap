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
package org.eclipse.daanse.olap.common;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.function.FunctionDefinition;
import org.eclipse.daanse.olap.api.function.ValidMeasureFunction;
import org.eclipse.daanse.olap.api.query.component.Expression;
import org.eclipse.daanse.olap.api.type.ScalarType;
import org.eclipse.daanse.olap.query.component.MemberExpressionImpl;
import org.eclipse.daanse.olap.query.component.ResolvedFunCallImpl;
import org.junit.jupiter.api.Test;

/** Whether a formula holds ValidMeasure anywhere, also behind a first call that does not. */
class UtilContainsValidMeasureTest {

    private static Expression call(FunctionDefinition definition, Expression... args) {
        return new ResolvedFunCallImpl(definition, args, ScalarType.INSTANCE);
    }

    private static Expression measure() {
        return new MemberExpressionImpl(mock(Member.class));
    }

    @Test
    void aValidMeasureInTheThirdArgumentOfIIfIsFound() {
        Expression formula = call(mock(FunctionDefinition.class, "IIf"),
                call(mock(FunctionDefinition.class, "IsEmpty"), measure()),
                measure(),
                call(mock(ValidMeasureFunction.class, "ValidMeasure"), measure()));

        assertThat(Util.containsValidMeasure(formula)).isTrue();
    }

    @Test
    void aFormulaWithoutOneHasNone() {
        Expression formula = call(mock(FunctionDefinition.class, "IIf"),
                call(mock(FunctionDefinition.class, "IsEmpty"), measure()), measure(), measure());

        assertThat(Util.containsValidMeasure(formula)).isFalse();
        assertThat(Util.containsValidMeasure(measure(), call(mock(ValidMeasureFunction.class), measure()))).isTrue();
    }
}
