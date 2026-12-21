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
package org.eclipse.daanse.olap.xmla.connector.discover;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** A collection's names and IDs, as AMO reads them below a database. */
class AmoNamesTest {

    @Test
    void eachRefusedCharacterOfANameBecomesAnUnderscore() {
        AmoNames names = new AmoNames();

        assertThat(names.name("Pegel (Saale) 0.5 m")).isEqualTo("Pegel _Saale_ 0_5 m");
        assertThat(names.name("Schüler:innen")).isEqualTo("Schüler_innen");
    }

    @Test
    void anIdLeavesTheRefusedCharactersOut() {
        assertThat(new AmoNames().id("[Measures].[Anteil 0.25]")).isEqualTo("MeasuresAnteil 025");
    }

    @Test
    void aSecondEqualNameIsNumbered() {
        AmoNames names = new AmoNames();

        assertThat(names.name("Anteil 0.25")).isEqualTo("Anteil 0_25");
        assertThat(names.name("Anteil 0,25")).isEqualTo("Anteil 0_25 2");
        assertThat(names.name("anteil 0;25")).as("AMO compares names regardless of case")
                .isEqualTo("anteil 0_25 3");
    }

    @Test
    void idsThatMeetAfterCleaningAreNumbered() {
        AmoNames ids = new AmoNames();

        assertThat(ids.id("[Measures].[Format #,##0]")).isEqualTo("MeasuresFormat ###0");
        assertThat(ids.id("[Measures].[Format #,##0.]")).isEqualTo("MeasuresFormat ###0 2");
    }

    @Test
    void aNameIsCutToTheHundredCharactersAmoAccepts() {
        AmoNames names = new AmoNames();
        String long1 = "Abfluss ".repeat(20);

        String first = names.name(long1);
        String second = names.name(long1);

        assertThat(first).hasSize(AmoNames.MAX_LENGTH);
        assertThat(second).hasSize(AmoNames.MAX_LENGTH).endsWith(" 2").isNotEqualTo(first);
    }

    @Test
    void aHeldNameIsKnownByItsCleanedForm() {
        AmoNames names = new AmoNames();
        names.name("Ort (Fluss)");

        assertThat(names.holdsName("Ort (Fluss)")).isTrue();
        assertThat(names.holdsName("Ort")).isFalse();
    }
}
