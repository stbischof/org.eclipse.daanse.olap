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

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.Optional;

import org.eclipse.daanse.olap.api.Context;
import org.eclipse.daanse.olap.api.connection.Connection;
import org.eclipse.daanse.olap.api.element.Catalog;
import org.eclipse.daanse.olap.api.element.Cube;
import org.eclipse.daanse.olap.xmla.connector.ContextListSupplyer;

/**
 * When a catalog last changed, the one answer every rowset gives.
 * <p>
 * A client compares these times to notice a changed model: DAX Studio reads
 * DATE_MODIFIED again and again and reloads the metadata when it is newer. The time
 * of the answer would be newer every time, so what is told is since when the
 * catalog is served - a changed catalog is served by a new context.
 * <p>
 * UTC, because a client converts to local time itself, and whole seconds, because
 * DISCOVER_XML_METADATA and the mddataset write no fraction and all of them must
 * name the same moment.
 */
public final class CatalogTimestamps {

    /** For the server itself, and for a context that does not tell its time. */
    private static final LocalDateTime SERVER_STARTED = utc(Instant.now());

    private CatalogTimestamps() {
        // static access only
    }

    /** Since when this server answers. */
    public static LocalDateTime server() {
        return SERVER_STARTED;
    }

    /** Since when the context serves its catalog. */
    public static LocalDateTime of(Context<?> context) {
        return Optional.ofNullable(context).flatMap(Context::getServedSince).map(CatalogTimestamps::utc)
                .orElse(SERVER_STARTED);
    }

    /** Since when the catalog of that name is served. */
    public static LocalDateTime of(ContextListSupplyer contexts, String catalogName) {
        Optional<Context<?>> context = contexts.getContext(catalogName);
        return of(context == null ? null : context.orElse(null));
    }

    /** Since when the catalog of the cube is served. */
    public static LocalDateTime of(Cube cube) {
        return of(Optional.ofNullable(cube.getCatalog()).map(Catalog::getInternalConnection)
                .<Context<?>>map(Connection::getContext).orElse(null));
    }

    private static LocalDateTime utc(Instant instant) {
        return LocalDateTime.ofInstant(instant, ZoneOffset.UTC).truncatedTo(ChronoUnit.SECONDS);
    }
}
