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

import java.util.regex.Pattern;

/**
 * The ID an object has in the DDL, made from its name.
 * <p>
 * In one place because more than one rowset tells it: a database has the same ID
 * in DBSCHEMA_CATALOGS as in DISCOVER_XML_METADATA.
 */
public final class DdlIds {

    /** The characters AMO refuses in the Name and ID of every object below a database. */
    public static final Pattern REFUSED = Pattern.compile("[.,;'`:/\\\\*|?\"&%$!+=()\\[\\]{}<>]");

    private DdlIds() {
    }

    /** The name without the characters AMO refuses. */
    public static String of(String name) {
        return REFUSED.matcher(name).replaceAll("");
    }
}
