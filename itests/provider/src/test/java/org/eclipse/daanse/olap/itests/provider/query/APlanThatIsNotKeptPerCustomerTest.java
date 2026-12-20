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
package org.eclipse.daanse.olap.itests.provider.query;

import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.model.CatalogDef;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * IgnoreUnrelatedDimensions explained on the smallest world that needs it (per measure group, true by default as
 * in Analysis Services). Sales are kept per customer and year, the plan per year only -- the customer is a
 * dimension the plan does not vary by.
 *
 * <pre>
 *  facts Sales (Customer, Year)        facts Plan (Year)
 *    Anna 2024  100                      2024  200
 *    Ben  2024   50                      2025  100
 *    Anna 2025   70
 *
 *                 Sales   Plan (true, the default)   Plan (false)
 *  All Customer    220     300                        300
 *  Anna            170     300  -- the plan for all    (empty)
 *  Ben              50     300     customers, again    (empty)
 * </pre>
 *
 * <p>With true the plan repeats in every customer row: right for the whole, easy to misread (the rows add up to
 * 600). With false the row is honestly empty, NON EMPTY hides it, and {@code ValidMeasure} still fetches the
 * whole. A dimension the plan does vary by -- the year -- restricts it either way.
 */
class APlanThatIsNotKeptPerCustomerTest {

    private static final String BY_CUSTOMER = "SELECT {[Measures].[Sales], [Measures].[Plan]} ON 0,"
            + " [Customer].[Customer].Members ON 1 FROM [Business]";

    private static World world(boolean planIgnoresTheCustomer, boolean saySo) {
        CatalogDef catalog = Olap.catalog("Business")
                .dimension("Customer", d -> d.hierarchy(h -> h.level("Name")))
                .dimension("Year", d -> d.hierarchy(h -> h.level("Year")))
                .cube("Business", c -> c
                        .dimension("Customer").dimension("Year")
                        .measureGroup("Sales", g -> g.dimension("Customer").dimension("Year"))
                        .measureGroup("Plan", g -> {
                            g.dimension("Year");
                            if (saySo) {
                                g.ignoreUnrelatedDimensions(planIgnoresTheCustomer);
                            }
                        })
                        .measure("Sales", "Sales", m -> { })
                        .measure("Plan", "Plan", m -> { }))
                .build();
        return World.of(catalog, store -> store
                .fact("Business").at("Customer", "Anna").at("Year", "2024").value("Sales", 100).add()
                .fact("Business").at("Customer", "Ben").at("Year", "2024").value("Sales", 50).add()
                .fact("Business").at("Customer", "Anna").at("Year", "2025").value("Sales", 70).add()
                .fact("Business").at("Year", "2024").value("Plan", 200).add()
                .fact("Business").at("Year", "2025").value("Plan", 100).add());
    }

    @Nested
    class NothingSaid {

        @Test
        void everyCustomerRowShowsThePlanForAllCustomers() {
            try (World world = world(true, false)) {
                assertThatMdx(world.run(BY_CUSTOMER)).rows().hasNames("All Customer", "Anna", "Ben");
                assertThatMdx(world.run(BY_CUSTOMER)).values(220.0, 300.0, 170.0, 300.0, 50.0, 300.0);
            }
        }
    }

    @Nested
    class TheGroupSaysTrue {

        @Test
        void everyCustomerRowShowsThePlanForAllCustomers() {
            try (World world = world(true, true)) {
                assertThatMdx(world.run(BY_CUSTOMER)).values(220.0, 300.0, 170.0, 300.0, 50.0, 300.0);
            }
        }

        @Test
        void theYearStillRestrictsThePlan() {
            try (World world = world(true, true)) {
                assertThatMdx(world.run("SELECT {[Measures].[Sales], [Measures].[Plan]} ON 0,"
                        + " [Customer].[Name].Members ON 1 FROM [Business] WHERE [Year].[Year].[2024]"))
                        .values(100.0, 200.0, 50.0, 200.0);
            }
        }

        @Test
        void nonEmptyKeepsTheCustomerRowsOfThePlan() {
            try (World world = world(true, true)) {
                assertThatMdx(world.run("SELECT {[Measures].[Plan]} ON 0,"
                        + " NON EMPTY [Customer].[Name].Members ON 1 FROM [Business]")).rows().hasNames("Anna", "Ben");
            }
        }
    }

    @Nested
    class TheGroupSaysFalse {

        @Test
        void aCustomerRowOfThePlanIsEmptyAndTheTotalStays() {
            try (World world = world(false, true)) {
                assertThatMdx(world.run(BY_CUSTOMER)).values(220.0, 300.0, 170.0, null, 50.0, null);
            }
        }

        @Test
        void validMeasureStillFetchesTheWhole() {
            try (World world = world(false, true)) {
                assertThatMdx(world.run("WITH MEMBER [Measures].[Plan total] AS ValidMeasure([Measures].[Plan])"
                        + " SELECT {[Measures].[Plan], [Measures].[Plan total]} ON 0,"
                        + " [Customer].[Name].Members ON 1 FROM [Business]")).values(null, 300.0, null, 300.0);
            }
        }

        @Test
        void aYearAndACustomerTogetherLeaveThePlanEmpty() {
            try (World world = world(false, true)) {
                assertThatMdx(world.run("SELECT {[Measures].[Sales], [Measures].[Plan]} ON 0,"
                        + " [Customer].[Name].Members ON 1 FROM [Business] WHERE [Year].[Year].[2024]"))
                        .values(100.0, null, 50.0, null);
            }
        }

        @Test
        void nonEmptyHidesTheCustomerRowsOfThePlan() {
            try (World world = world(false, true)) {
                assertThatMdx(world.run("SELECT {[Measures].[Plan]} ON 0,"
                        + " NON EMPTY [Customer].[Name].Members ON 1 FROM [Business]")).rows().isEmpty();
            }
        }
    }
}
