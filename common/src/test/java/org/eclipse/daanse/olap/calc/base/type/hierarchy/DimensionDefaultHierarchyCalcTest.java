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
package org.eclipse.daanse.olap.calc.base.type.hierarchy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;

import org.eclipse.daanse.olap.api.calc.DimensionCalc;
import org.eclipse.daanse.olap.api.element.Dimension;
import org.eclipse.daanse.olap.api.element.Hierarchy;
import org.eclipse.daanse.olap.api.type.HierarchyType;
import org.eclipse.daanse.olap.calc.base.util.DimensionUtil;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mockito;

/**
 * A dimension stands for its hierarchy only where it has exactly one; with none or several there is none, and
 * asking for it names the dimension and says to name the hierarchy, also when the dimension is known only at run
 * time.
 */
class DimensionDefaultHierarchyCalcTest {

    static Dimension withHierarchies(int count) {
        Dimension dimension = mock(Dimension.class);
        when(dimension.getName()).thenReturn("Calendar");
        List<Hierarchy> hierarchies = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            hierarchies.add(mock(Hierarchy.class));
        }
        Mockito.doReturn(hierarchies).when(dimension).getHierarchies();
        return dimension;
    }

    @ParameterizedTest
    @ValueSource(ints = { 0, 1, 2 })
    void exactlyOneHierarchyIsTheDimensionsAndOtherwiseThereIsNone(int count) {
        Dimension dimension = withHierarchies(count);
        if (count == 1) {
            assertThat(DimensionUtil.getDimensionDefaultHierarchy(dimension)).contains(dimension.getHierarchies().getFirst());
            assertThat(DimensionUtil.getDimensionDefaultHierarchyOrThrow(dimension))
                    .isSameAs(dimension.getHierarchies().getFirst());
        } else {
            assertThat(DimensionUtil.getDimensionDefaultHierarchy(dimension)).isEmpty();
            assertThatThrownBy(() -> DimensionUtil.getDimensionDefaultHierarchyOrThrow(dimension))
                    .hasMessageContaining("'Calendar'").hasMessageContaining("therefore the hierarchy must be explicitly specified");
        }
    }

    @ParameterizedTest
    @ValueSource(ints = { 0, 1, 2 })
    void aDimensionKnownOnlyAtRunTimeFollowsTheSameRule(int count) {
        Dimension dimension = withHierarchies(count);
        DimensionCalc dimensionCalc = mock(DimensionCalc.class);
        when(dimensionCalc.evaluate(null)).thenReturn(dimension);
        DimensionDefaultHierarchyCalc calc = new DimensionDefaultHierarchyCalc(HierarchyType.Unknown, dimensionCalc);
        if (count == 1) {
            assertThat(calc.evaluate(null)).isSameAs(dimension.getHierarchies().getFirst());
        } else {
            assertThatThrownBy(() -> calc.evaluate(null)).hasMessageContaining("'Calendar'")
                    .hasMessageContaining("therefore the hierarchy must be explicitly specified");
        }
    }
}
