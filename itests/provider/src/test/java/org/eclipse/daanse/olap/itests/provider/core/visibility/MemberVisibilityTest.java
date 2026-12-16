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
package org.eclipse.daanse.olap.itests.provider.core.visibility;

import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;

import org.eclipse.daanse.olap.common.StandardProperty;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.testkit.world.MemberAssert;
import org.eclipse.daanse.olap.testkit.world.OlapExtension;
import org.eclipse.daanse.olap.testkit.world.World;
import org.eclipse.daanse.olap.testkit.result.QueryOutcome;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/**
 * A member answers whether it is visible one way, asked as a method or as the VISIBLE property.
 *
 * <pre>
 * Store       Amount   Rows (hidden)
 * └─ Jena        1        1
 * Double = Amount * 2;  Helper = Amount * 3, hidden
 * </pre>
 */
class MemberVisibilityTest {

    static final String VISIBLE = StandardProperty.VISIBLE.getName();
    static final String SCRATCH = "WITH MEMBER [Measures].[Scratch] AS 1, VISIBLE = 0"
            + " SELECT {[Measures].[Scratch]} ON 0 FROM [Sales]";

    @RegisterExtension
    static OlapExtension olap = OlapExtension.of(World.of(Olap.catalog("Shop")
            .cube("Sales", c -> c
                    .dimension("Store", d -> d.hierarchy(h -> h.level("City")))
                    .measure("Amount")
                    .measure("Rows", m -> m.hidden())
                    .calculatedMember("Double", "[Measures].[Amount] * 2")
                    .calculatedMember("Helper", "[Measures].[Amount] * 3", m -> m.hidden()))
            .build(), store -> store
                    .fact("Sales").at("Store", "Jena").value("Amount", 1).value("Rows", 1).add()));

    @Test
    void aStoredMeasureIsVisible(World world) {
        MemberAssert.thatMeasure(world, "Amount").isVisible().hasPropertyIn(VISIBLE, Boolean.TRUE, null);
    }

    @Test
    void aHiddenStoredMeasureIsNotVisible(World world) {
        MemberAssert.thatMeasure(world, "Rows").isNotVisible().hasProperty(VISIBLE, Boolean.FALSE);
    }

    @Test
    void aCalculatedMeasureIsVisible(World world) {
        MemberAssert.thatMeasure(world, "Double").isVisible().hasPropertyIn(VISIBLE, Boolean.TRUE, null);
    }

    @Test
    void aHiddenCalculatedMeasureIsNotVisible(World world) {
        MemberAssert.thatMeasure(world, "Helper").isNotVisible().hasProperty(VISIBLE, Boolean.FALSE);
    }

    @Test
    void aMemberOfTheQueryWithVisibleZeroIsNotVisible(World world) {
        assertThatMdx(world.run(SCRATCH)).columns().position(0).member("Measures").hasName("Scratch")
                .isNotVisible();
    }

    @Test
    void hiddenMeasuresNamedInAQueryStandOnTheAxisAndSayTheyAreHidden(World world) {
        QueryOutcome run = world.run("WITH MEMBER [Measures].[Scratch] AS 1, VISIBLE = 0"
                + " SELECT {[Measures].[Amount], [Measures].[Rows], [Measures].[Double], [Measures].[Helper],"
                + " [Measures].[Scratch]} ON 0 FROM [Sales]");

        assertThatMdx(run).softly(s -> {
            s.columns().hasNames("Amount", "Rows", "Double", "Helper", "Scratch");
            s.columns().position(1).member("Measures").hasProperty(VISIBLE, Boolean.FALSE);
            s.columns().position(3).member("Measures").hasProperty(VISIBLE, Boolean.FALSE);
            s.columns().position(4).member("Measures").hasProperty(VISIBLE, Boolean.FALSE);
        });
    }
}
