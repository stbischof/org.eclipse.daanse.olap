/*
 * Copyright (c) 2026 Contributors to the Eclipse Foundation.
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 */
package org.eclipse.daanse.olap.calc.base.type;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.stream.Stream;

import org.eclipse.daanse.olap.api.calc.Calc;
import org.eclipse.daanse.olap.api.calc.HierarchyCalc;
import org.eclipse.daanse.olap.api.calc.LevelCalc;
import org.eclipse.daanse.olap.api.element.Hierarchy;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.evaluator.Evaluator;
import org.eclipse.daanse.olap.api.type.DimensionType;
import org.eclipse.daanse.olap.api.type.HierarchyType;
import org.eclipse.daanse.olap.api.type.LevelType;
import org.eclipse.daanse.olap.api.type.MemberType;
import org.eclipse.daanse.olap.api.type.TupleType;
import org.eclipse.daanse.olap.api.type.Type;
import org.eclipse.daanse.olap.calc.base.type.dimension.DimensionOfHierarchyCalc;
import org.eclipse.daanse.olap.calc.base.type.hierarchy.LevelHierarchyCalc;
import org.eclipse.daanse.olap.calc.base.type.hierarchy.MemberHierarchyCalc;
import org.eclipse.daanse.olap.calc.base.type.level.MemberLevelCalc;
import org.eclipse.daanse.olap.calc.base.type.tuple.MemberCalcToTupleCalc;
import org.eclipse.daanse.olap.testkit.core.Calcs;
import org.eclipse.daanse.olap.testkit.core.Evaluators;
import org.eclipse.daanse.olap.testkit.core.Fake;
import org.eclipse.daanse.olap.testkit.core.FakeHierarchy;
import org.eclipse.daanse.olap.testkit.core.FakeLevel;
import org.eclipse.daanse.olap.testkit.core.FakeMember;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

class NavigationAdapterCalcTest {

    private static final FakeHierarchy GEO = Fake.hierarchy("Geo").level("City").members("A", "B").build();
    private static final FakeLevel CITY = GEO.level("City");
    private static final FakeMember A = GEO.member("A");
    private static final Member NULL_MEMBER = GEO.getNullMember();
    private static final Evaluator TOKEN = Evaluators.token();
    private static final Type TUPLE = new TupleType(new Type[] { MemberType.Unknown });

    static Stream<Arguments> adapters() {
        return Stream.of(
                Arguments.of("dimension of hierarchy",
                        new DimensionOfHierarchyCalc(DimensionType.Unknown, Calcs.of((Hierarchy) GEO)),
                        GEO.getDimension()),
                Arguments.of("hierarchy of level", new LevelHierarchyCalc(HierarchyType.Unknown, Calcs.of(CITY)), GEO),
                Arguments.of("hierarchy of member", new MemberHierarchyCalc(HierarchyType.Unknown, Calcs.of(A)), GEO),
                Arguments.of("level of member", new MemberLevelCalc(LevelType.Unknown, Calcs.of(A)), CITY),
                Arguments.of("member as tuple", new MemberCalcToTupleCalc(TUPLE, Calcs.of(A)), new Member[] { A }),
                Arguments.of("hierarchy of null member",
                        new MemberHierarchyCalc(HierarchyType.Unknown, Calcs.of(NULL_MEMBER)), GEO),
                Arguments.of("level of null member", new MemberLevelCalc(LevelType.Unknown, Calcs.of(NULL_MEMBER)),
                        CITY),
                Arguments.of("null as tuple", new MemberCalcToTupleCalc(TUPLE, Calcs.nullMember()), null));
    }

    static Stream<Arguments> adaptersGivenNull() {
        return Stream.of(
                Arguments.of("dimension of hierarchy", new DimensionOfHierarchyCalc(DimensionType.Unknown,
                        Calcs.answering(HierarchyCalc.class, evaluator -> null))),
                Arguments.of("hierarchy of level", new LevelHierarchyCalc(HierarchyType.Unknown,
                        Calcs.answering(LevelCalc.class, evaluator -> null))),
                Arguments.of("hierarchy of member",
                        new MemberHierarchyCalc(HierarchyType.Unknown, Calcs.nullMember())),
                Arguments.of("level of member", new MemberLevelCalc(LevelType.Unknown, Calcs.nullMember())));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("adapters")
    void eachAdapterAnswersTheElementItNavigatesTo(String adapter, Calc<?> calc, Object expected) {
        assertThat(calc.evaluate(TOKEN)).isEqualTo(expected);
    }

    @Disabled("red today: the adapters dereference null and throw a NullPointerException instead of an"
            + " evaluation error")
    @ParameterizedTest(name = "{0}")
    @MethodSource("adaptersGivenNull")
    void anAdapterGivenNullFailsWithAnEvaluationErrorInsteadOfANullPointer(String adapter, Calc<?> calc) {
        assertThatThrownBy(() -> calc.evaluate(TOKEN)).isNotInstanceOf(NullPointerException.class)
                .message().isNotBlank();
    }
}
