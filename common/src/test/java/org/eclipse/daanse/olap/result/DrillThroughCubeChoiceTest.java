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
package org.eclipse.daanse.olap.result;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import org.eclipse.daanse.olap.api.element.Cube;
import org.eclipse.daanse.olap.api.element.Measure;
import org.eclipse.daanse.olap.api.element.MeasureGroup;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.query.component.NumericLiteralImpl;
import org.eclipse.daanse.olap.result.DrillThroughCubeChoice.Mode;
import org.junit.jupiter.api.Test;

/**
 * Which measure group carries the rows behind a cell: the group of its stored measure; none where two measures read
 * different facts; for a measure over no facts the groups of the cube asked of -- the one set of facts they read, or,
 * where they read several (a cube folded from others), what the mode says.
 */
class DrillThroughCubeChoiceTest {

    private final MeasureGroup sales = group();
    private final MeasureGroup salesAgain = group();
    private final MeasureGroup warehouse = group();

    {
        // two groups over the same table stand for the same facts
        lenient().when(sales.standsForTheSameFactsAs(salesAgain)).thenReturn(true);
        lenient().when(salesAgain.standsForTheSameFactsAs(sales)).thenReturn(true);
    }

    private final Measure amount = stored(sales);
    private final Measure amountAgain = stored(salesAgain);
    private final Measure stock = stored(warehouse);
    private final Measure one = constant();

    @Test
    void aStoredMeasureNamesItsGroup() {
        assertThat(DrillThroughCubeChoice.groupBehind(new Member[] { amount }, cube(stock), Mode.NONE))
                .contains(sales);
    }

    @Test
    void twoMeasuresOverDifferentFactsNameNoRows() {
        Cube cube = cube(amount, stock);
        assertThat(DrillThroughCubeChoice.groupBehind(new Member[] { amount, stock }, cube, Mode.FIRST_FACT_SET))
                .isEmpty();
        assertThat(DrillThroughCubeChoice.groupBehind(new Member[] { amount, amountAgain }, cube, Mode.NONE))
                .contains(sales);
    }

    @Test
    void aMeasureOverNoFactsLeavesTheGroupOfTheCubeAskedOf() {
        assertThat(DrillThroughCubeChoice.groupBehind(new Member[] { one }, cube(stock, one), Mode.NONE))
                .contains(warehouse);
    }

    /** A cube whose groups read the same facts answers with them, and measures over no facts count for none. */
    @Test
    void aCubeOverOneSetOfFactsAnswersWithIt() {
        Cube cube = cube(amount, one, amountAgain);

        assertThat(DrillThroughCubeChoice.factSetsOf(cube)).containsExactly(sales);
        assertThat(DrillThroughCubeChoice.groupBehind(new Member[] { one }, cube, Mode.NONE)).contains(sales);
    }

    /** Over several sets of facts -- a cube folded from others -- the mode decides: none, or the one declared first. */
    @Test
    void aCubeOverSeveralSetsOfFactsAnswersAsTheModeSays() {
        Cube folded = cube(stock, amount);

        assertThat(DrillThroughCubeChoice.factSetsOf(folded)).containsExactly(warehouse, sales);
        assertThat(DrillThroughCubeChoice.groupBehind(new Member[] { one }, folded, Mode.NONE)).isEmpty();
        assertThat(DrillThroughCubeChoice.groupBehind(new Member[] { one }, folded, Mode.FIRST_FACT_SET))
                .contains(warehouse);
        // a stored measure still names its own group, whatever the mode
        assertThat(DrillThroughCubeChoice.groupBehind(new Member[] { amount }, folded, Mode.NONE)).contains(sales);
    }

    @Test
    void aCubeOverNoFactsNamesNoRows() {
        assertThat(DrillThroughCubeChoice.groupBehind(new Member[] { one }, cube(one), Mode.FIRST_FACT_SET))
                .isEmpty();
    }

    @Test
    void aModeIsReadByNameAndAnyOtherNameIsNone() {
        assertThat(Mode.named("first_fact_set")).isEqualTo(Mode.FIRST_FACT_SET);
        assertThat(Mode.named(" FirstFactSet ")).isEqualTo(Mode.FIRST_FACT_SET);
        assertThat(Mode.named("first")).isEqualTo(Mode.FIRST_FACT_SET);
        assertThat(Mode.named("none")).isEqualTo(Mode.NONE);
        assertThat(Mode.named("something")).isEqualTo(Mode.NONE);
        assertThat(Mode.named(null)).isEqualTo(Mode.NONE);
    }

    private static MeasureGroup group() {
        MeasureGroup group = mock(MeasureGroup.class);
        lenient().when(group.standsForTheSameFactsAs(group)).thenReturn(true);
        return group;
    }

    private static Measure stored(MeasureGroup facts) {
        Measure measure = mock(Measure.class);
        lenient().when(measure.standsFor()).thenReturn(measure);
        lenient().doReturn(Optional.of(facts)).when(measure).getMeasureGroup();
        return measure;
    }

    /** A measure a formula of a constant works out: it reads no facts. */
    private static Measure constant() {
        Measure measure = mock(Measure.class);
        lenient().when(measure.standsFor()).thenReturn(measure);
        lenient().doReturn(Optional.empty()).when(measure).getMeasureGroup();
        lenient().when(measure.isCalculated()).thenReturn(true);
        lenient().when(measure.getExpression()).thenReturn(NumericLiteralImpl.create(BigDecimal.ONE));
        return measure;
    }

    private static Cube cube(Member... measures) {
        Cube cube = mock(Cube.class);
        doReturn(List.of(measures)).when(cube).getMeasures();
        return cube;
    }
}
