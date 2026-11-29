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
package org.eclipse.daanse.olap.provider.core.testkit;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.eclipse.daanse.olap.provider.core.testkit.CellSourceAssert.assertThatCells;

import org.eclipse.daanse.olap.api.element.Member;
import org.junit.jupiter.api.Test;

/** The assert on the fetches goes red, and its message names the expectation and every fetch. */
class CellSourceAssertTest {

    @Test
    void theNumberOfFetchesIsNamedWithTheFetchesThatHappened() {
        try (ProviderProbe probe = Shop.probe()) {
            probe.reading("Sales").valueAt("Amount", probe.member("Sales", "[Store].[DE].[Berlin]"));

            assertThatThrownBy(() -> assertThatCells(probe.cells()).wasAskedTimes(2))
                    .isInstanceOf(AssertionError.class)
                    .hasMessageContaining("to be asked 2 times, it was asked 1 times")
                    .hasMessageContaining("#1 [Amount] by [[Store].[Geo].[City]]");
        }
    }

    @Test
    void theLevelSignatureIsNamedWithTheOneThatWasAsked() {
        try (ProviderProbe probe = Shop.probe()) {
            probe.reading("Sales").valueAt("Amount", probe.member("Sales", "[Store].[DE].[Berlin]"));

            assertThatThrownBy(() -> assertThatCells(probe.cells()).askedForLevels("[Store].[Geo].[Country]"))
                    .isInstanceOf(AssertionError.class)
                    .hasMessageContaining("[[Store].[Geo].[Country]]")
                    .hasMessageContaining("it grouped by")
                    .hasMessageContaining("[[Store].[Geo].[City]]");
        }
    }

    @Test
    void aSecondFetchAfterTheMarkIsShownAsTheOneThatShouldNotHaveHappened() {
        try (ProviderProbe probe = Shop.probe()) {
            Member berlin = probe.member("Sales", "[Store].[DE].[Berlin]");
            probe.readingWithoutCache("Sales").valueAt("Amount", berlin);
            int done = probe.cells().fetches().size();
            probe.readingWithoutCache("Sales").valueAt("Amount", berlin);

            assertThatThrownBy(() -> assertThatCells(probe.cells()).wasNotAskedAgainSince(done))
                    .isInstanceOf(AssertionError.class)
                    .hasMessageContaining("no fetch after the first 1, but 1 followed")
                    .hasMessageContaining("#2 [Amount]");
        }
    }

    @Test
    void anExpectationAboutASourceThatWasNeverAskedSaysThatMuch() {
        try (ProviderProbe probe = Shop.probe()) {
            probe.context();

            assertThatThrownBy(() -> assertThatCells(probe.cells()).askedWithFilter("all"))
                    .isInstanceOf(AssertionError.class).hasMessageContaining("the source was never asked");
        }
    }
}
