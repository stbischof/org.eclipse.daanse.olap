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

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.eclipse.daanse.olap.provider.api.spi.CellFilter;
import org.eclipse.daanse.olap.provider.api.spi.HierarchyRef;
import org.eclipse.daanse.olap.provider.api.spi.LevelRef;
import org.eclipse.daanse.olap.provider.api.spi.MemberRef;
import org.junit.jupiter.api.Test;

/** Every form a filter takes has a short text, so that a call contract reads as one line. */
class SourceTextTest {

    private static final HierarchyRef STORE = new HierarchyRef("Sales", "Store", "Geo");
    private static final HierarchyRef CUSTOMER = new HierarchyRef("Sales", "Customer", "Geo");
    private static final LevelRef CITY = STORE.level("City");

    @Test
    void aHierarchyALevelAndAMemberReadAsTheirPath() {
        assertThat(SourceText.of(STORE)).isEqualTo("[Store].[Geo]");
        assertThat(SourceText.of(CITY)).isEqualTo("[Store].[Geo].[City]");
        assertThat(SourceText.of(CITY.member("DE", "Berlin"))).isEqualTo("DE.Berlin");
    }

    @Test
    void anUnrestrictedFetchSaysSoInOneWord() {
        assertThat(SourceText.of(new CellFilter.All())).isEqualTo("all");
    }

    @Test
    void theIncludingAndTheExcludingFormAreToldApart() {
        List<MemberRef> berlin = List.of(CITY.member("DE", "Berlin"));

        assertThat(SourceText.of(new CellFilter.In(STORE, berlin))).isEqualTo("[Store].[Geo] in [DE.Berlin]");
        assertThat(SourceText.of(new CellFilter.NotIn(STORE, berlin))).isEqualTo("[Store].[Geo] not in [DE.Berlin]");
    }

    @Test
    void tuplesAreNotTheProductOfTheirMembers() {
        CellFilter tuples = new CellFilter.AnyTuple(List.of(
                List.of(CITY.member("DE", "Berlin"), CUSTOMER.level("City").member("FR", "Paris")),
                List.of(CITY.member("FR", "Paris"), CUSTOMER.level("City").member("FR", "Paris"))));

        assertThat(SourceText.of(tuples)).isEqualTo("any of [[DE.Berlin, FR.Paris], [FR.Paris, FR.Paris]]");
    }

    @Test
    void theFormsOfOneFetchAreJoinedByAnd() {
        CellFilter both = new CellFilter.And(List.of(new CellFilter.In(STORE, List.of(STORE.level("Country")
                .member("DE"))), new CellFilter.NotIn(CUSTOMER, List.of(CUSTOMER.level("Country").member("FR")))));

        assertThat(SourceText.of(both))
                .isEqualTo("[Store].[Geo] in [DE] and [Customer].[Geo] not in [FR]");
    }
}
