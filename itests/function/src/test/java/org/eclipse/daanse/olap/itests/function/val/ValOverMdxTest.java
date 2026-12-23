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
package org.eclipse.daanse.olap.itests.function.val;

import static org.assertj.core.api.Assertions.assertThat;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;

import java.util.List;

import org.eclipse.daanse.olap.api.DataType;
import org.eclipse.daanse.olap.api.connection.Connection;
import org.eclipse.daanse.olap.api.function.FunctionMetaData;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.testkit.world.OlapExtension;
import org.eclipse.daanse.olap.testkit.world.World;
import org.eclipse.daanse.olap.testkit.result.MdxRun;
import org.eclipse.daanse.olap.testkit.result.QueryOutcome;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/**
 * One Val is offered to MDX, reading a text the way VBA reads it and carrying a number over unchanged.
 *
 * <pre>
 * Store          Amount
 * └─ Berlin        10
 * </pre>
 */
class ValOverMdxTest {

    private static final String ANSWER = "[Measures].[Answer]";

    static final World SHOP = World.of(Olap.catalog("Shop")
            .cube("Sales", c -> c.dimension("Store", d -> d.hierarchy(h -> h.level("City"))).measure("Amount"))
            .build(), store -> store.fact("Sales").at("Store", "Berlin").value("Amount", 10).add());

    @RegisterExtension
    static OlapExtension olap = OlapExtension.of(SHOP);

    @Nested
    class WhenTheArgumentIsANumber {

        @Test
        void itComesBackUnchanged(Connection connection) {
            assertThatMdx(answerOf(connection, "Val(12.5)")).succeeded().cell(ANSWER).hasValue(12.5);
        }
    }

    @Nested
    class WhenTheArgumentIsAText {

        @Test
        void itsLeadingNumberComesBack(Connection connection) {
            assertThatMdx(answerOf(connection, "Val(\"12abc\")")).succeeded().cell(ANSWER).hasValue(12.0);
        }
    }

    @Nested
    class WhenTheFunctionsOnOfferAreListed {

        @Test
        void valOffersOneWayForATextAndOneForANumber(World world) {
            List<FunctionMetaData> val = world.context().getFunctionService().getFunctionMetaDatas().stream()
                    .filter(meta -> meta.operationAtom().name().equals("Val")).toList();
            assertThat(val).hasSize(2)
                    .allSatisfy(meta -> assertThat(meta.returnCategory()).isEqualTo(DataType.NUMERIC))
                    .anySatisfy(meta -> assertThat(meta.parameters()[0].dataType()).isEqualTo(DataType.STRING))
                    .anySatisfy(meta -> assertThat(meta.parameters()[0].dataType()).isEqualTo(DataType.NUMERIC));
        }
    }

    private static QueryOutcome answerOf(Connection connection, String expression) {
        return MdxRun.on(connection).mdx("WITH MEMBER " + ANSWER + " AS '" + expression + "' SELECT {" + ANSWER
                + "} ON COLUMNS FROM [Sales]").execute();
    }
}
