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
package org.eclipse.daanse.olap.itests.common.slicer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;

import org.eclipse.daanse.olap.api.calc.Calc;
import org.eclipse.daanse.olap.api.calc.tuple.TupleList;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.element.Member.MemberType;
import org.eclipse.daanse.olap.api.query.Validator;
import org.eclipse.daanse.olap.calc.base.type.tuplebase.ListTupleList;
import org.eclipse.daanse.olap.evaluator.CompoundSlicerMember;
import org.eclipse.daanse.olap.evaluator.CompoundSlicerMemberImpl;
import org.eclipse.daanse.olap.testkit.core.Calcs;
import org.eclipse.daanse.olap.testkit.core.Fake;
import org.eclipse.daanse.olap.testkit.core.FakeHierarchy;
import org.eclipse.daanse.olap.util.type.TypeWrapperExp;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * The member a compound slicer brings stands in for the null member of its hierarchy and carries the set.
 *
 * <pre>
 * Geo                     Time
 * └─ (null) #null         └─ (null) #null
 *    ├─ A                    ├─ t1
 *    │  └─ CHILD_OF_A                └─ t2
 *    ├─ B
 *    └─ C
 *
 * slicer tuples: (A, t1), (B, t2)
 * </pre>
 */
class CompoundSlicerMemberImplTest {

    private static final int SOLVE_ORDER = -99999;

    private static final FakeHierarchy GEO = Fake.hierarchy("Geo").level("City").members("A", "B", "C").build();
    private static final FakeHierarchy TIME = Fake.hierarchy("Time").level("Day").members("t1", "t2").build();

    private static final PlainMember NOWHERE = PlainMember.nullMemberOf(GEO.level("City"), "#null")
            .ordinal(17).depth(3).property("SOME", "from the null member");
    private static final PlainMember A = PlainMember.of(GEO.level("City"), "A", null);
    private static final PlainMember CHILD_OF_A = PlainMember.of(GEO.level("City"), "A1", A);
    private static final PlainMember B = PlainMember.of(GEO.level("City"), "B", null);
    private static final PlainMember C = PlainMember.of(GEO.level("City"), "C", null);
    private static final PlainMember DAY_1 = PlainMember.of(TIME.level("Day"), "t1", null);
    private static final PlainMember DAY_2 = PlainMember.of(TIME.level("Day"), "t2", null);

    private static final Calc<?> AGGREGATE = Calcs.of(42.0);

    private static TupleList twoTuples() {
        return new ListTupleList(2, List.of(A, DAY_1, B, DAY_2));
    }

    private static CompoundSlicerMemberImpl slicerMember() {
        return new CompoundSlicerMemberImpl(NOWHERE, AGGREGATE, twoTuples(), SOLVE_ORDER);
    }

    @Test
    void itIsMarkedAsTheMemberOfACompoundSlicer() {
        assertThat(slicerMember()).isInstanceOf(CompoundSlicerMember.class);
    }

    @Test
    void itAnswersLikeTheNullMemberItStandsFor() {
        CompoundSlicerMemberImpl slicer = slicerMember();

        assertThat(slicer.getName()).isEqualTo("#null");
        assertThat(slicer.getUniqueName()).isEqualTo(NOWHERE.getUniqueName());
        assertThat(slicer.getOrdinal()).isEqualTo(17);
        assertThat(slicer.getDepth()).isEqualTo(3);
        assertThat(slicer.getCaptionValue()).isEqualTo(NOWHERE.getCaption());
        assertThat(slicer.getMemberType()).isEqualTo(MemberType.NULL);
        assertThat(slicer.isNull()).isTrue();
        assertThat(slicer.getKey()).isNull();
        assertThat(slicer.getLevel()).isSameAs(NOWHERE.getLevel());
        assertThat(slicer.getHierarchy()).isSameAs(GEO);
    }

    @Test
    void itCarriesTheAggregationItWasBuiltWith() {
        CompoundSlicerMemberImpl slicer = slicerMember();

        assertThat(slicer.isEvaluated()).isTrue();
        assertThat(slicer.containsAggregateFunction()).isTrue();
        assertThat(slicer.isCalculatedInQuery()).isFalse();
        assertThat(slicer.getSolveOrder()).isEqualTo(SOLVE_ORDER);
        assertThat(slicer.getCompiledExpression(null)).isSameAs(AGGREGATE);
        assertThat(slicer.getHierarchyOrdinal()).isEqualTo(GEO.getOrdinalInCube());
    }

    @Test
    void itsExpressionOnlyCarriesTheTypeOfTheAggregation() {
        assertThat(slicerMember().getExpression()).isInstanceOf(TypeWrapperExp.class)
                .extracting(expression -> expression.getType()).isEqualTo(AGGREGATE.getType());
    }

    @Test
    void itHasNoMetaDataOfItsOwn() {
        assertThat(slicerMember().getMetaData().size()).isZero();
    }

    @Nested
    class WhenItIsAskedForAProperty {

        @Test
        void aPropertyItWasGivenCoversTheOneOfTheNullMember() {
            CompoundSlicerMemberImpl slicer = slicerMember();
            slicer.setProperty("SOME", "from the slicer");

            assertThat(slicer.getPropertyValue("SOME")).isEqualTo("from the slicer");
        }

        @Test
        void aPropertyItWasNotGivenComesFromTheNullMember() {
            assertThat(slicerMember().getPropertyValue("SOME")).isEqualTo("from the null member");
            assertThat(slicerMember().getPropertyValue("SOME", false)).isEqualTo("from the null member");
        }

        @Test
        void aPropertyGivenTheValueNullIsNotKept() {
            CompoundSlicerMemberImpl slicer = slicerMember();
            slicer.setProperty("SOME", null);

            assertThat(slicer.getPropertyValue("SOME")).isEqualTo("from the null member");
        }

        @Test
        void thePropertiesItNamesAreTheOnesOfTheNullMember() {
            assertThat(slicerMember().getProperties()).isEqualTo(NOWHERE.getProperties());
        }
    }

    @Nested
    class WhenItIsAskedAboutAHierarchyChain {

        @Test
        void aMemberOfTheFirstTupleIsOnTheChain() {
            assertThat(slicerMember().isOnSameHierarchyChain(A)).isTrue();
        }

        @Test
        void aDescendantOfAMemberOfTheFirstTupleIsOnTheChain() {
            assertThat(slicerMember().isOnSameHierarchyChain(CHILD_OF_A)).isTrue();
        }

        @Test
        void aMemberOfTheSecondTupleIsOnTheChainAsWell() {
            assertThat(slicerMember().isOnSameHierarchyChain(B)).isTrue();
        }

        @Test
        void aMemberNoTupleNamesIsNotOnTheChain() {
            assertThat(slicerMember().isOnSameHierarchyChain(C)).isFalse();
        }

        @Test
        void aMemberOfAnotherHierarchyIsNotOnTheChain() {
            assertThat(slicerMember().isOnSameHierarchyChain(DAY_1)).isFalse();
        }
    }

    @Nested
    class WhenItIsAskedToChangeOrToGrow {

        @Test
        void itRefusesANameOfItsOwn() {
            assertThatThrownBy(() -> slicerMember().setName("something"))
                    .isInstanceOf(UnsupportedOperationException.class).hasMessageContaining("no name of its own");
        }

        @Test
        void itRefusesToMakeAChild() {
            assertThatThrownBy(() -> slicerMember().createPseudoLeafMember(A, "leaf"))
                    .isInstanceOf(UnsupportedOperationException.class).hasMessageContaining("no children");
        }
    }

    @Nested
    class WhenItIsCompared {

        @Test
        void itOrdersItselfByUniqueNameAgainstAnotherMember() {
            CompoundSlicerMemberImpl slicer = slicerMember();

            assertThat(slicer.compareTo(A)).isEqualTo(slicer.getUniqueName().compareTo(A.getUniqueName()));
            assertThat(slicer.compareTo(NOWHERE)).isZero();
        }

        @Test
        void itSortsBeforeWhateverIsNoMember() {
            assertThat(slicerMember().compareTo("not a member")).isEqualTo(-1);
        }
    }

    @Nested
    class WhenTheTypeWrapperIsAskedForMoreThanItsType {

        @Test
        void itGivesTheTypeItWraps() {
            TypeWrapperExp wrapper = new TypeWrapperExp(AGGREGATE.getType());

            assertThat(wrapper.getType()).isSameAs(AGGREGATE.getType());
        }

        @Test
        void itRefusesEverythingElse() {
            TypeWrapperExp wrapper = new TypeWrapperExp(AGGREGATE.getType());

            assertThatThrownBy(wrapper::cloneExp).isInstanceOf(UnsupportedOperationException.class);
            assertThatThrownBy(wrapper::getCategory).isInstanceOf(UnsupportedOperationException.class);
            assertThatThrownBy(() -> wrapper.unparse(null)).isInstanceOf(UnsupportedOperationException.class);
            assertThatThrownBy(() -> wrapper.accept((Validator) null))
                    .isInstanceOf(UnsupportedOperationException.class);
        }
    }

    @Nested
    class WhenTheSlicerHoldsTuplesOfOneHierarchy {

        @Test
        void everyTupleIsLookedAtForTheChain() {
            CompoundSlicerMemberImpl overOneHierarchy = new CompoundSlicerMemberImpl(NOWHERE, AGGREGATE,
                    new ListTupleList(1, List.<Member>of(B)), SOLVE_ORDER);

            assertThat(overOneHierarchy.isOnSameHierarchyChain(B)).isTrue();
            assertThat(overOneHierarchy.isOnSameHierarchyChain(C)).isFalse();
        }
    }

    @Nested
    class WhenItStandsForTheSecondHierarchyOfTheTuples {

        private final PlainMember noTime = PlainMember.nullMemberOf(TIME.level("Day"), "#null");

        private CompoundSlicerMemberImpl timeSlicer() {
            return new CompoundSlicerMemberImpl(noTime, AGGREGATE, twoTuples(), SOLVE_ORDER);
        }

        @Test
        void theTuplesAreReadWhereItsOwnHierarchyStands() {
            assertThat(timeSlicer().isOnSameHierarchyChain(DAY_1)).isTrue();
            assertThat(timeSlicer().isOnSameHierarchyChain(DAY_2)).isTrue();
        }

        @Test
        void aMemberOfTheHierarchyItDoesNotStandForStaysOffTheChain() {
            assertThat(timeSlicer().isOnSameHierarchyChain(A)).isFalse();
            assertThat(timeSlicer().isOnSameHierarchyChain(C)).isFalse();
        }
    }
}
