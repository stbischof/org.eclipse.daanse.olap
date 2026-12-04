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
package org.eclipse.daanse.olap.xmla.connector.common;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;

import java.util.Arrays;
import java.util.Map;
import java.util.Set;

import org.eclipse.daanse.olap.api.Context;
import org.eclipse.daanse.xmla.api.XmlaRequest;
import org.junit.jupiter.api.Test;
import org.slf4j.event.Level;

/**
 * Which of a caller's roles a catalog counts, and the one line the log gets
 * about the rest.
 */
class CallerRolesTest {

    private final CallerRoles roles = new CallerRoles();

    @Test
    void onlyTheRolesTheCatalogDefinesAreKeptInTheCatalogsOrder() {
        Context<?> catalog = catalog("Sales", "reader", "writer", "admin");

        assertThat(CallerRoles.known(caller("u", "admin", "employee", "reader"), catalog))
                .as("kept in the order the catalog defines them").containsExactly("reader", "admin");
        assertThat(CallerRoles.unknown(caller("u", "admin", "employee", "reader"), catalog))
                .as("the rest, by name").containsExactly("employee");
    }

    @Test
    void aNameMatchesOnlyAsWritten() {
        Context<?> catalog = catalog("Sales", "Reader");

        assertThat(CallerRoles.known(caller("u", "reader"), catalog)).as("case counts").isEmpty();
        assertThat(CallerRoles.unknown(caller("u", "reader"), catalog)).containsExactly("reader");
    }

    @Test
    void theUnknownNamesAreSorted() {
        Context<?> catalog = catalog("Sales", "reader");

        assertThat(CallerRoles.unknown(caller("u", "zeta", "reader", "alpha", "mid"), catalog))
                .containsExactly("alpha", "mid", "zeta");
    }

    @Test
    void aCatalogThatDefinesNoRolesKeepsNone() {
        Context<?> catalog = catalog("Sales");

        assertThat(CallerRoles.known(caller("u", "reader"), catalog)).isEmpty();
        assertThat(CallerRoles.known(null, catalog)).as("no caller is no roles").isEmpty();
    }

    @Test
    void theUnknownNamesAreReportedOncePerSessionAndCatalog() {
        Context<?> sales = catalog("Sales", "reader");
        Context<?> budget = catalog("Budget", "reader");
        XmlaRequest caller = caller("u", "reader", "employee").withSession("s1");

        assertThat(roles.report(caller, sales)).as("first request of the session").hasValueSatisfying(
                report -> assertThat(report.line()).contains("'Sales'", "[employee]", "'u'"));
        assertThat(roles.report(caller, sales)).as("the next request of the same session").isEmpty();
        assertThat(roles.report(caller, budget)).as("another catalog").isPresent();
        assertThat(roles.report(caller("u", "reader", "employee").withSession("s2"), sales))
                .as("another session").isPresent();
    }

    @Test
    void otherRolesInTheSameSessionAreReportedAgain() {
        Context<?> sales = catalog("Sales", "reader");

        assertThat(roles.report(caller("u", "employee").withSession("s1"), sales)).isPresent();
        assertThat(roles.report(caller("u", "employee", "manager").withSession("s1"), sales))
                .as("the session's identity changed, so do the names").isPresent();
        assertThat(roles.report(caller("u", "employee", "manager", "reader").withSession("s1"), sales))
                .as("the same names dropped, but no longer all the caller has").isPresent();
    }

    @Test
    void withoutASessionTheReportIsOncePerUser() {
        Context<?> sales = catalog("Sales", "reader");

        assertThat(roles.report(caller("u", "employee"), sales)).isPresent();
        assertThat(roles.report(caller("u", "employee"), sales)).as("every request is its own connection")
                .isEmpty();
        assertThat(roles.report(caller("v", "employee"), sales)).as("another user").isPresent();
    }

    @Test
    void nothingIsReportedWhenNothingIsDropped() {
        Context<?> sales = catalog("Sales", "reader");

        assertThat(roles.report(caller("u", "reader"), sales)).as("every name is known").isEmpty();
        assertThat(roles.report(caller("u"), sales)).as("no roles at all").isEmpty();
        assertThat(roles.report(XmlaRequest.anonymous(), sales)).as("nobody").isEmpty();
        assertThat(roles.report(null, sales)).as("no caller").isEmpty();
    }

    /**
     * Every caller holds roles of its own when the catalog defines none, and with
     * none defined they decide nothing: the catalog is open to everyone.
     */
    @Test
    void nothingIsReportedForACatalogThatDefinesNoRoles() {
        assertThat(roles.report(caller("u", "employee"), catalog("Sales"))).isEmpty();
    }

    @Test
    void aCallerLeftWithNoneOfTheCatalogsRolesIsReportedAtInfo() {
        Context<?> sales = catalog("Sales", "reader");

        assertThat(roles.report(caller("u", "employee"), sales)).hasValueSatisfying(report -> {
            assertThat(report.level()).isEqualTo(Level.INFO);
            assertThat(report.line()).contains("none of the catalog's roles");
        });
    }

    /**
     * A principal's roles are mostly no catalog's business: dropping them beside
     * a role the catalog does define changes nothing the caller would miss.
     */
    @Test
    void rolesDroppedBesideAKeptOneAreReportedAtDebug() {
        Context<?> sales = catalog("Sales", "reader");

        assertThat(roles.report(caller("u", "employee", "staff", "reader"), sales)).hasValueSatisfying(report -> {
            assertThat(report.level()).isEqualTo(Level.DEBUG);
            assertThat(report.line()).contains("[employee, staff]").doesNotContain("none of the catalog's roles");
        });
    }

    @Test
    void aNameThatDiffersOnlyInCaseIsPointedOutAtInfo() {
        Context<?> sales = catalog("Sales", "Reader", "Writer");

        assertThat(roles.report(caller("u", "Reader", "writer", "employee"), sales))
                .as("even beside a kept role").hasValueSatisfying(report -> {
                    assertThat(report.level()).isEqualTo(Level.INFO);
                    assertThat(report.line()).contains("writer (defined as Writer)")
                            .doesNotContain("employee (defined", "none of the catalog's roles");
                });
    }

    @Test
    void aControlCharacterInANameDoesNotBreakTheLogLine() {
        Context<?> sales = catalog("Sales", "reader");

        assertThat(roles.report(caller("u\nfake line", "a\r\nb"), sales))
                .hasValueSatisfying(report -> assertThat(report.line()).doesNotContain("\n", "\r"));
    }

    @Test
    void pastItsLimitTheOldestReportIsForgottenAndMadeAgain() {
        Context<?> sales = catalog("Sales", "reader");
        XmlaRequest first = caller("u", "employee").withSession("first");
        assertThat(roles.report(first, sales)).isPresent();

        for (int i = 0; i < CallerRoles.REMEMBERED; i++) {
            assertThat(roles.report(caller("u", "employee").withSession("s" + i), sales)).isPresent();
        }

        assertThat(roles.report(first, sales)).as("the memory is bounded").isPresent();
    }

    @SuppressWarnings({ "rawtypes", "unchecked" })
    private static Context<?> catalog(String name, String... accessRoles) {
        Context context = mock(Context.class);
        lenient().when(context.getName()).thenReturn(name);
        lenient().when(context.getAccessRoles()).thenReturn(Arrays.asList(accessRoles));
        return context;
    }

    private static XmlaRequest caller(String user, String... roles) {
        return new XmlaRequest(() -> user, Set.of(roles), Map.of(), "http://localhost/xmla", "127.0.0.1");
    }
}
