/*
* Copyright (c) 2022 Contributors to the Eclipse Foundation.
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

import java.util.List;
import java.util.Map;
import java.util.Optional;

import java.util.concurrent.ConcurrentHashMap;

import org.eclipse.daanse.xmla.api.XmlaRequest;
import org.eclipse.daanse.olap.api.Context;
import org.eclipse.daanse.olap.api.ContextGroup;
import org.eclipse.daanse.olap.api.connection.Connection;
import org.eclipse.daanse.olap.api.connection.ConnectionProps;
import org.eclipse.daanse.olap.api.element.Catalog;
import org.eclipse.daanse.olap.xmla.connector.common.CallerRoles;
import org.eclipse.daanse.olap.xmla.connector.common.DiscoverScope;

public class ContextsSupplyerImpl implements ContextListSupplyer {

    private final ContextGroup contextsGroup;
    // Mutated from request threads, so not a plain HashMap.
    private final Map<String, Map<String, Connection>> sessionCache = new ConcurrentHashMap<>();
    // The cube each session last named, by catalog; see rememberCube.
    private final Map<String, Map<String, String>> sessionCubes = new ConcurrentHashMap<>();
    // One for discover and execute, so a dropped role is logged once for both.
    private final CallerRoles callerRoles = new CallerRoles();

    private final java.util.function.Supplier<ServerAdministrators> administrators;

    public ContextsSupplyerImpl(ContextGroup contextsGroup) {
        this(contextsGroup, () -> ServerAdministrators.NONE);
    }

    /** @param administrators asked at each use, so a changed configuration counts at once */
    public ContextsSupplyerImpl(ContextGroup contextsGroup,
            java.util.function.Supplier<ServerAdministrators> administrators) {
        this.contextsGroup = contextsGroup;
        this.administrators = administrators;
    }

    @Override
    public ServerAdministrators administrators() {
        return administrators.get();
    }

    @Override
    public List<Catalog> get(XmlaRequest caller) {
        // a catalog the caller may not open would refuse the whole request
        return getContexts().stream().filter(context -> DiscoverScope.mayOpen(context, caller))
                .map(context -> getConnection(caller, context.getName())).map(Connection::getCatalog).toList();
    }

    @Override
    public Optional<Catalog> tryGetFirstByName(String catalogName, XmlaRequest caller) {
        // Ask whether the catalog is here before opening a connection to it. This was
        // Optional.of(getConnection(...)), which could never be empty and so made every
        // caller's not-found branch unreachable: a client naming a catalog this server
        // does not have got the RuntimeException out of getConnection instead of the
        // empty rowset those branches were written for.
        return getContext(catalogName).map(found -> getConnection(caller, catalogName).getCatalog());
    }

    @Override
    public List<Context<?>> getContexts() {
        return contextsGroup.getValidContexts();
    }

    /**
     * The catalog of that name, matched exactly first and then ignoring case.
     * <p>
     * A catalog name reaches this from the {@code Catalog} property, where a client
     * repeats what it read from DBSCHEMA_CATALOGS - but not always in the same
     * case, and a name that does not match answers as if the catalog did not exist.
     * The exact match is tried first so that two catalogs differing only in case
     * still resolve to the one that was asked for.
     */
    @Override
    public Optional<Context<?>> getContext(String name) {
        if (name == null) {
            return Optional.empty();
        }
        List<Context<?>> all = getContexts();
        if (all == null) {
            return Optional.empty();
        }
        return all.stream().filter(c -> name.equals(c.getName())).findFirst()
                .or(() -> all.stream().filter(c -> name.equalsIgnoreCase(c.getName())).findFirst());
    }

    public Map<String, Map<String, Connection>> getSessionCache() {
        return this.sessionCache;

    }

    public Map<String, Map<String, String>> getSessionCubes() {
        return this.sessionCubes;
    }

    @Override
    public void rememberCube(XmlaRequest caller, String catalogName, String cubeName) {
        String sessionId = caller == null ? null : caller.sessionId();
        if (sessionId == null || catalogName == null || cubeName == null || cubeName.isBlank()) {
            return;
        }
        getContext(catalogName).ifPresent(context -> sessionCubes
                .computeIfAbsent(sessionId, id -> new ConcurrentHashMap<>()).put(context.getName(), cubeName));
    }

    @Override
    public Optional<String> rememberedCube(XmlaRequest caller, String catalogName) {
        String sessionId = caller == null ? null : caller.sessionId();
        Map<String, String> cubes = sessionId == null ? null : sessionCubes.get(sessionId);
        // By the context's own name, so the Catalog property finds what the discover
        // remembered whatever case either of them was spelled in.
        return cubes == null ? Optional.empty() : getContext(catalogName).map(context -> cubes.get(context.getName()));
    }

    @Override
    public Connection getConnection(XmlaRequest caller, String catalogName) {
        Context<?> context = getContext(catalogName)
                .orElseThrow(() -> new RuntimeException("No context found for catalog " + catalogName));
        // Without a caller there are no roles to open with, and no roles is what the
        // rolap layer reads as the catalog's default role. Nothing here may reach a
        // connection that way, so a missing caller is refused rather than served.
        if (caller == null) {
            throw new IllegalArgumentException("No caller to open a connection for, catalog " + catalogName);
        }
        List<String> roles = rolesOf(caller, context);
        String sessionId = caller.sessionId();
        Map<String, Connection> held = sessionId == null ? null : sessionCache.get(sessionId);
        if (held != null) {
            // A session opens a connection when one is first wanted, not when it begins,
            // and keeps it until the session ends - which is also what closes it. A catalog
            // that appears mid-session becomes usable here with no special handling.
            //
            // Held under the roles as well as the catalog: a connection answers with the
            // roles it was opened with, so one opened for other roles is not this
            // caller's, even inside the same session.
            return held.computeIfAbsent(heldAs(context, roles), key -> open(context, roles));
        }
        // No session: one connection for this request, with the caller's own roles.
        // Opening it without them would answer with the catalog's default role, which
        // is
        // how metadata used to escape a restricted caller that had not opened a
        // session.
        return open(context, roles);
    }

    private static Connection open(Context<?> context, List<String> roles) {
        return context.getConnection(new ConnectionProps(roles));
    }

    private static String heldAs(Context<?> context, List<String> roles) {
        return context.getName() + '\n' + String.join("\n", roles.stream().sorted().toList());
    }

    /**
     * The roles this caller holds that the catalog actually defines; the names it
     * drops are logged once per session and catalog.
     */
    @Override
    public List<String> rolesOf(XmlaRequest caller, Context<?> context) {
        return callerRoles.rolesOf(caller, context);
    }

}
