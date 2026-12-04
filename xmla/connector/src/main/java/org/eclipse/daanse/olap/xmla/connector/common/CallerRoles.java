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

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.eclipse.daanse.olap.api.Context;
import org.eclipse.daanse.xmla.api.XmlaRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.event.Level;

/**
 * Which of a caller's roles a catalog counts, and one log line about the ones it
 * does not.
 * <p>
 * The roles come from whoever authenticated the caller, and a catalog counts
 * only the names it defines itself, exactly as written. Per catalog, not per
 * server: a name the catalog does not know is refused by the rolap layer, so
 * passing on the names every catalog defines would let one catalog's roles
 * break the connection to the next. The rest is dropped; a caller left with none
 * is served as one without roles, which is the catalog's default role or a
 * refusal.
 * <p>
 * Dropping a name is often right - most of a principal's roles are not catalog
 * roles - but a misspelt one silently changes what the caller gets. So the
 * dropped names are logged once per session and catalog (once per user and
 * catalog for requests without a session), not on every request: at INFO where
 * they leave the caller with none of the catalog's roles or one of them differs
 * from a defined role only in case, at DEBUG otherwise.
 */
public final class CallerRoles {

    private static final Logger LOGGER = LoggerFactory.getLogger(CallerRoles.class);

    /** How many reports are remembered; past that the oldest is forgotten. */
    static final int REMEMBERED = 1024;

    /** The reports made, as least recently used first. */
    private final Map<String, Boolean> reported = Collections
            .synchronizedMap(new LinkedHashMap<>(64, 0.75f, true) {
                private static final long serialVersionUID = 1L;

                @Override
                protected boolean removeEldestEntry(Map.Entry<String, Boolean> eldest) {
                    return size() > REMEMBERED;
                }
            });

    /**
     * The caller's roles this catalog defines, in the catalog's order: the roles a
     * connection to it is opened with.
     */
    public static List<String> known(XmlaRequest caller, Context<?> context) {
        List<String> defined = defined(context);
        return defined.isEmpty() ? List.of() : defined.stream().filter(caller::hasRole).toList();
    }

    /** The caller's roles this catalog does not define, sorted by name. */
    public static List<String> unknown(XmlaRequest caller, Context<?> context) {
        if (caller == null) {
            return List.of();
        }
        List<String> defined = defined(context);
        return caller.roles().stream().filter(role -> !defined.contains(role)).sorted().toList();
    }

    /**
     * {@link #known}, and the names it drops logged the first time this session
     * (or this user, without one) presents these roles to this catalog.
     */
    public List<String> rolesOf(XmlaRequest caller, Context<?> context) {
        if (LOGGER.isInfoEnabled()) {
            report(caller, context).ifPresent(report -> {
                if (report.level() == Level.INFO) {
                    LOGGER.info(report.line());
                } else {
                    LOGGER.debug(report.line());
                }
            });
        }
        return known(caller, context);
    }

    /** A line to log, and how loud. */
    record Report(Level level, String line) {
    }

    /**
     * What to log about the names this catalog drops from the caller's roles;
     * empty when it defines no roles, when nothing is dropped, or when this session
     * or user presented the same roles to this catalog before.
     */
    Optional<Report> report(XmlaRequest caller, Context<?> context) {
        List<String> defined = defined(context);
        if (defined.isEmpty()) {
            // No roles to miss: the catalog is open to everyone.
            return Optional.empty();
        }
        List<String> unknown = unknown(caller, context);
        if (unknown.isEmpty()) {
            return Optional.empty();
        }
        String who = caller.sessionId() != null ? "session " + caller.sessionId() : "user " + caller.userName();
        String key = who + '\n' + context.getName() + '\n'
                + String.join("\n", caller.roles().stream().sorted().toList());
        if (reported.put(key, Boolean.TRUE) != null) {
            return Optional.empty();
        }
        StringBuilder line = new StringBuilder().append("Catalog '").append(context.getName())
                .append("' does not define the role(s) ").append(unknown).append(" of '").append(caller.userName())
                .append("'; they are ignored for this catalog");
        boolean none = known(caller, context).isEmpty();
        if (none) {
            line.append(", which leaves the caller with none of the catalog's roles");
        }
        List<String> caseOnly = new ArrayList<>();
        for (String role : unknown) {
            defined.stream().filter(role::equalsIgnoreCase).findFirst()
                    .ifPresent(match -> caseOnly.add(role + " (defined as " + match + ")"));
        }
        if (!caseOnly.isEmpty()) {
            line.append("; role names match exactly, and these differ only in case: ")
                    .append(String.join(", ", caseOnly));
        }
        // Only these change what the caller gets for no visible reason; the rest is
        // usually a principal's roles that are no catalog's business.
        Level level = none || !caseOnly.isEmpty() ? Level.INFO : Level.DEBUG;
        // The names come from the caller: no line breaks of theirs in the log.
        return Optional.of(new Report(level, line.toString().replaceAll("\\p{Cc}", "?")));
    }

    private static List<String> defined(Context<?> context) {
        List<String> defined = context.getAccessRoles();
        return defined == null ? List.of() : defined;
    }
}
