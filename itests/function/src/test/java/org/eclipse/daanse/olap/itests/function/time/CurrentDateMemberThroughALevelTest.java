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
package org.eclipse.daanse.olap.itests.function.time;

import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.on;

import org.eclipse.daanse.olap.metadata.model.LevelKind;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.testkit.world.OlapExtension;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/** CurrentDateMember through a level, {@code [Time].[Years].[yyyy]}, answers a year it lacks by the nearest one. */
class CurrentDateMemberThroughALevelTest {

    @RegisterExtension
    static OlapExtension olap = OlapExtension.of(World.of(Olap.catalog("Shop")
            .description("A shop that sold in 2003 to 2005, so the current year is past its last.")
            .cube("Sales", c -> c.description("What the shop sold, by year.")
                    .dimension("Time", d -> d.time().description("The years of the sales.")
                            .hierarchy(h -> h.noAllMember().level("Years", l -> l.kind(LevelKind.TIME_YEARS))))
                    .measure("X", m -> m.description("The amount sold in a year.")))
            .build(), store -> {
                store.fact("Sales").at("Time", 2003).value("X", 1).add();
                store.fact("Sales").at("Time", 2004).value("X", 2).add();
                store.fact("Sales").at("Time", 2005).value("X", 4).add();
            }));

    private static final String FORMAT = "\"[Ti\\me]\\.[Year\\s]\\.[yyyy]\"";

    private static String asked(String formula) {
        return "WITH MEMBER [Measures].[Asked] AS '" + formula + "' SELECT {[Measures].[Asked]} ON 0 FROM [Sales]";
    }

    @Test
    void aLaterYearIsAnsweredByTheLastOneBefore(World world) {
        assertThatMdx(world.run(asked("CurrentDateMember([Time], " + FORMAT + ", BEFORE).UniqueName")))
                .cell(on("Measures", "Asked")).hasValue("[Time].[Time].[2005]");
    }

    @Test
    void anExactAskFindsNothing(World world) {
        assertThatMdx(world.run(asked("CurrentDateMember([Time], " + FORMAT + ").UniqueName")))
                .cell(on("Measures", "Asked")).hasValue("[Time].[Time].[#null]");
    }

    @Test
    void theYearBeforeCarriesItsValue(World world) {
        assertThatMdx(world.run("WITH MEMBER [Measures].[Last] AS '(CurrentDateMember([Time], " + FORMAT
                + ", BEFORE), [Measures].[X])' SELECT {[Measures].[Last]} ON 0 FROM [Sales]"))
                .cell(on("Measures", "Last")).hasNumber(4);
    }
}
