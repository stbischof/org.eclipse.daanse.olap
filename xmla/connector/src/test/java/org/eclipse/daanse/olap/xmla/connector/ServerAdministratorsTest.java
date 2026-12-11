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
package org.eclipse.daanse.olap.xmla.connector;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import java.util.Set;

import org.eclipse.daanse.xmla.api.XmlaRequest;
import org.eclipse.daanse.xmla.api.auth.NamedPrincipal;
import org.junit.jupiter.api.Test;

/** Who administers the server: a caller holding a named role, or named by its user name, or everybody for *. */
class ServerAdministratorsTest {

    private static XmlaRequest caller(String name, String... roles) {
        return new XmlaRequest(new NamedPrincipal(name), Set.of(roles), Map.of(), null, null);
    }

    @Test
    void aCallerHoldingANamedRoleAdministers() {
        ServerAdministrators administrators = ServerAdministrators.of(new String[] { "Auditor" });

        assertThat(administrators.administers(caller("scorer", "Auditor"))).as("holds the role").isTrue();
        assertThat(administrators.administers(caller("ann", "Reader"))).as("holds another role").isFalse();
    }

    @Test
    void aCallerNamedByItsUserNameAdministers() {
        ServerAdministrators administrators = ServerAdministrators.of(new String[] { " scorer " });

        assertThat(administrators.administers(caller("scorer"))).as("named").isTrue();
        assertThat(administrators.administers(caller("ann"))).as("not named").isFalse();
    }

    @Test
    void anAnonymousCallerAdministersOnlyWhereEverybodyDoes() {
        assertThat(ServerAdministrators.of(new String[] { "Auditor" }).administers(XmlaRequest.anonymous()))
                .as("named administrators").isFalse();
        assertThat(ServerAdministrators.of(new String[] { "*" }).administers(XmlaRequest.anonymous()))
                .as("everybody").isTrue();
    }

    @Test
    void noNamesNameNobody() {
        assertThat(ServerAdministrators.of(null)).as("no names").isSameAs(ServerAdministrators.NONE);
        assertThat(ServerAdministrators.of(new String[] { "", " " })).as("blank names")
                .isSameAs(ServerAdministrators.NONE);
        assertThat(ServerAdministrators.NONE.administers(caller("scorer", "Auditor"))).as("nobody").isFalse();
    }
}
