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
package org.eclipse.daanse.olap.provider.core.access;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.stream.Stream;

import org.eclipse.daanse.olap.api.element.LimitedMember;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.model.Access;
import org.eclipse.daanse.olap.metadata.model.CatalogDef;
import org.eclipse.daanse.olap.provider.core.testkit.ProviderProbe;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * The member a role sees in place of a stored one stands for that member: the two are the same member to
 * anybody who compares them.
 *
 * <pre>
 * Geo              Amount
 * All Geo            30
 * └─ DE              30     granted
 *    ├─ Berlin       10
 *    └─ Jena         20     locked away
 * </pre>
 */
class LimitedMemberIdentityTest {

    static final CatalogDef SHOP = Olap.catalog("Shop")
            .cube("Sales", c -> c
                    .dimension("Geo", d -> d.hierarchy(h -> h.level("Country").level("City")))
                    .measure("Amount"))
            .role("Partial", r -> r.cube("Sales", Access.Cube.ALL, c -> c
                    .hierarchy("[Geo]", Access.Hierarchy.CUSTOM, h -> h
                            .rollup(Access.Rollup.PARTIAL)
                            .member("[Geo].[DE]", Access.Member.ALL)
                            .member("[Geo].[DE].[Jena]", Access.Member.NONE))))
            .build();

    static ProviderProbe probe() {
        return ProviderProbe.of(SHOP).filledWith(store -> store
                .fact("Sales").at("Geo", "DE", "Berlin").value("Amount", 10).add()
                .fact("Sales").at("Geo", "DE", "Jena").value("Amount", 20).add());
    }

    static Member storedCountry(ProviderProbe probe) {
        return probe.member("Sales", "[Geo].[DE]");
    }

    static Member countryTheRoleSees(ProviderProbe probe) {
        return probe.reader("Partial").substitute(storedCountry(probe));
    }

    @Nested
    class WhenTheRoleLocksOneOfTheChildren {

        @Test
        void whatTheStoredMemberIsToldAfterwardsTheRoleSeesToo() {
            try (ProviderProbe probe = probe()) {
                Member stored = storedCountry(probe);
                Member seen = countryTheRoleSees(probe);

                stored.setProperty("Population", 83_000_000);

                assertThat(seen.getPropertyValue("Population")).isEqualTo(83_000_000);
            }
        }

        @Test
        void theRoleSeesAMemberThatStandsForTheStoredOne() {
            try (ProviderProbe probe = probe()) {
                Member seen = countryTheRoleSees(probe);

                assertThat(seen).isInstanceOf(LimitedMember.class);
                assertThat(((LimitedMember) seen).getMember()).isSameAs(storedCountry(probe));
            }
        }

        @Test
        void theTwoAreTwoMembersWhicheverSideIsAsked() {
            try (ProviderProbe probe = probe()) {
                Member stored = storedCountry(probe);
                Member seen = countryTheRoleSees(probe);

                assertThat(seen).isNotEqualTo(stored);
                assertThat(stored).isNotEqualTo(seen);
            }
        }

        @Test
        void twoViewsOfTheSameMemberAreOne() {
            try (ProviderProbe probe = probe()) {
                assertThat(countryTheRoleSees(probe)).isEqualTo(countryTheRoleSees(probe));
            }
        }

        @Test
        void bothCarryTheSameHash() {
            try (ProviderProbe probe = probe()) {
                assertThat(countryTheRoleSees(probe)).hasSameHashCodeAs(storedCountry(probe));
            }
        }

        @Test
        void theMemberTheRoleSeesLooksLikeTheStoredOne() {
            try (ProviderProbe probe = probe()) {
                Member stored = storedCountry(probe);
                Member seen = countryTheRoleSees(probe);

                assertThat(seen.getName()).isEqualTo(stored.getName());
                assertThat(seen.getUniqueName()).isEqualTo(stored.getUniqueName());
                assertThat(seen.isCalculated()).isFalse();
            }
        }

        @Test
        void theMemberTheRoleSeesSitsAtTheSamePlaceInItsLevel() {
            try (ProviderProbe probe = probe()) {
                assertThat(countryTheRoleSees(probe).getOrdinal()).isEqualTo(storedCountry(probe).getOrdinal());
            }
        }

        @Test
        void keepingOnlyTheDistinctOfBothLeavesBoth() {
            try (ProviderProbe probe = probe()) {
                assertThat(Stream.of(countryTheRoleSees(probe), storedCountry(probe)).distinct()).hasSize(2);
            }
        }
    }
}
