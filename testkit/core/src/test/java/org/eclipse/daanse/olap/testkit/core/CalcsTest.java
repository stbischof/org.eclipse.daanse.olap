/*
 * Copyright (c) 2026 Contributors to the Eclipse Foundation.
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 */
package org.eclipse.daanse.olap.testkit.core;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.eclipse.daanse.olap.api.calc.BooleanCalc;
import org.eclipse.daanse.olap.api.calc.DoubleCalc;
import org.eclipse.daanse.olap.api.calc.MemberCalc;
import org.eclipse.daanse.olap.api.calc.ResultStyle;
import org.eclipse.daanse.olap.api.calc.StringCalc;
import org.eclipse.daanse.olap.api.element.Hierarchy;
import org.eclipse.daanse.olap.api.evaluator.Evaluator;
import org.eclipse.daanse.olap.api.type.BooleanType;
import org.eclipse.daanse.olap.api.type.MemberType;
import org.eclipse.daanse.olap.api.type.NumericType;
import org.junit.jupiter.api.Test;

class CalcsTest {

    private final FakeHierarchy geo = Fake.hierarchy("Geo").level("City").members("A", "B").build();
    private final Evaluator token = Evaluators.token();

    @Test
    void constantsAnswerTheirValueWithAFittingType() {
        assertThat(Calcs.of(3.0).evaluate(token)).isEqualTo(3.0);
        assertThat(Calcs.of(3).evaluate(token)).isEqualTo(3);
        assertThat(Calcs.of(true).evaluate(token)).isTrue();
        assertThat(Calcs.of("x").evaluate(token)).isEqualTo("x");
        assertThat(Calcs.of(3.0).getType()).isEqualTo(NumericType.INSTANCE);
        assertThat(Calcs.of(true).getType()).isEqualTo(BooleanType.INSTANCE);
        assertThat(Calcs.of(3.0).getResultStyle()).isEqualTo(ResultStyle.VALUE);
        assertThat(Calcs.of(3.0)).hasToString("Calcs.of(3.0)");
    }

    @Test
    void elementConstantsAreTypedByTheirElement() {
        MemberCalc a = Calcs.of(geo.member("A"));

        assertThat(a.evaluate(token)).isSameAs(geo.member("A"));
        assertThat(a.getType()).isInstanceOf(MemberType.class);
        assertThat(a.getType().getHierarchy()).isSameAs(geo);
        assertThat(Calcs.of(geo.level("City")).evaluate(token)).isSameAs(geo.level("City"));
        assertThat(Calcs.of((Hierarchy) geo).evaluate(token)).isSameAs(geo);
        assertThat(Calcs.of(geo.getDimension()).evaluate(token)).isSameAs(geo.getDimension());
    }

    @Test
    void nullCalcsAnswerNull() {
        assertThat(Calcs.nullDouble().evaluate(token)).isNull();
        assertThat(Calcs.nullInteger().evaluate(token)).isNull();
        assertThat(Calcs.nullBoolean().evaluate(token)).isNull();
        assertThat(Calcs.nullString().evaluate(token)).isNull();
        assertThat(Calcs.nullMember().evaluate(token)).isNull();
    }

    @Test
    void aFailingCalcThrowsTheGivenErrorUnchanged() {
        IllegalStateException error = new IllegalStateException("child failed");
        StringCalc failing = Calcs.failing(StringCalc.class, error);

        assertThatThrownBy(() -> failing.evaluate(token)).isSameAs(error);
    }

    @Test
    void anAnsweringCalcComputesFromTheEvaluator() {
        DoubleCalc identity = Calcs.answering(DoubleCalc.class, evaluator -> evaluator == token ? 1.0 : 0.0);

        assertThat(identity.evaluate(token)).isEqualTo(1.0);
        assertThat(identity.getType()).isEqualTo(NumericType.INSTANCE);
    }

    @Test
    void calcsDependOnNothingUnlessTold() {
        FakeHierarchy year = Fake.hierarchy("Year").level("Year").members("2025").build();
        DoubleCalc dependent = Calcs.dependingOn(Calcs.of(3.0), geo);

        assertThat(Calcs.of(3.0).dependsOn(geo)).isFalse();
        assertThat(dependent.dependsOn(geo)).isTrue();
        assertThat(dependent.dependsOn(year)).isFalse();
        assertThat(dependent.evaluate(token)).isEqualTo(3.0);
    }

    @Test
    void theProfileCarriesTypeAndStyle() {
        BooleanCalc calc = Calcs.of(false);

        assertThat(calc.getCalculationProfile().type()).isEqualTo(BooleanType.INSTANCE);
        assertThat(calc.getCalculationProfile().resultStyle()).isEqualTo(ResultStyle.VALUE);
        assertThat(calc.getCalculationProfile().childProfiles()).isEmpty();
    }
}
