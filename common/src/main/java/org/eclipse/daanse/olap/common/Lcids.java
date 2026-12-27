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
package org.eclipse.daanse.olap.common;

import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * The locales of the common Windows locale identifiers (LCID) a client or a cube's script names: an XMLA
 * LocaleIdentifier, a script's {@code Language(This)}.
 */
public final class Lcids {

    private static final Map<Integer, Locale> LCIDS = Map.ofEntries(Map.entry(1033, Locale.of("en", "US")),
            Map.entry(2057, Locale.of("en", "GB")), Map.entry(1031, Locale.of("de", "DE")),
            Map.entry(1036, Locale.of("fr", "FR")), Map.entry(1049, Locale.of("ru", "RU")),
            Map.entry(1034, Locale.of("es", "ES")), Map.entry(3082, Locale.of("es", "ES")),
            Map.entry(1040, Locale.of("it", "IT")), Map.entry(1041, Locale.of("ja", "JP")),
            Map.entry(1046, Locale.of("pt", "BR")), Map.entry(2052, Locale.of("zh", "CN")),
            Map.entry(1043, Locale.of("nl", "NL")), Map.entry(1045, Locale.of("pl", "PL")),
            Map.entry(1029, Locale.of("cs", "CZ")), Map.entry(1035, Locale.of("fi", "FI")),
            Map.entry(1053, Locale.of("sv", "SE")), Map.entry(1030, Locale.of("da", "DK")),
            Map.entry(1038, Locale.of("hu", "HU")), Map.entry(1055, Locale.of("tr", "TR")),
            Map.entry(3081, Locale.of("en", "AU")), Map.entry(4105, Locale.of("en", "CA")),
            Map.entry(2058, Locale.of("es", "MX")), Map.entry(2060, Locale.of("fr", "BE")),
            Map.entry(3084, Locale.of("fr", "CA")), Map.entry(2055, Locale.of("de", "CH")));

    private Lcids() {
        // static access only
    }

    /** The locale of an identifier this table knows. */
    public static Optional<Locale> localeOf(int lcid) {
        return Optional.ofNullable(LCIDS.get(lcid));
    }
}
