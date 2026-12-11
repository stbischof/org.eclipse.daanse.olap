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

import java.util.LinkedHashSet;
import java.util.Set;

import org.eclipse.daanse.xmla.api.XmlaRequest;

/**
 * The administrators of the server, as the connector's configuration names them ({@code serverAdministrators}): a
 * role the caller holds or the caller's user name, {@code *} everybody. An administrator reads the sessions of every
 * caller in the session rowsets, as the server role of Analysis Services does; anyone else only its own.
 */
public final class ServerAdministrators {

    /** Nobody administers the server. */
    public static final ServerAdministrators NONE = new ServerAdministrators(Set.of());

    private final Set<String> names;

    private ServerAdministrators(Set<String> names) {
        this.names = names;
    }

    /** The administrators the names name; {@code null}, blank names and none name nobody. */
    public static ServerAdministrators of(String[] names) {
        Set<String> named = new LinkedHashSet<>();
        for (String name : names == null ? new String[0] : names) {
            if (name != null && !name.isBlank()) {
                named.add(name.trim());
            }
        }
        return named.isEmpty() ? NONE : new ServerAdministrators(Set.copyOf(named));
    }

    /** Whether the caller administers the server: {@code *}, or a named role it holds, or its user name. */
    public boolean administers(XmlaRequest caller) {
        if (names.contains("*")) {
            return true;
        }
        if (caller == null || caller.isAnonymous()) {
            return false;
        }
        for (String name : names) {
            if (caller.hasRole(name) || name.equals(caller.userName())) {
                return true;
            }
        }
        return false;
    }
}
