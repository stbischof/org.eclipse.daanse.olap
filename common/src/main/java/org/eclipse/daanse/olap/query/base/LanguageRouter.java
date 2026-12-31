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
package org.eclipse.daanse.olap.query.base;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

import org.eclipse.daanse.olap.api.query.StatementLanguage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Which language, if any, a statement is written in.
 * <p>
 * The order of the list is the priority: where more than one language accepts a statement the first one
 * wins. That two of them claim the same text is worth saying once, not once per query, so each
 * combination is logged a single time.
 */
public final class LanguageRouter {

    private static final Logger LOGGER = LoggerFactory.getLogger(LanguageRouter.class);

    /** The combinations already complained about, so the complaint is made once. */
    private static final Set<String> REPORTED = ConcurrentHashMap.newKeySet();

    private LanguageRouter() {
        // static access only
    }

    /** The first language that accepts the statement, or empty when none does. */
    public static Optional<StatementLanguage> select(List<StatementLanguage> languages,
            String statement) {
        if (languages == null || languages.isEmpty() || statement == null) {
            return Optional.empty();
        }
        List<StatementLanguage> accepting = languages.stream().filter(p -> p.accepts(statement))
                .toList();
        if (accepting.isEmpty()) {
            return Optional.empty();
        }
        if (accepting.size() > 1) {
            reportOnce(accepting);
        }
        return Optional.of(accepting.get(0));
    }

    private static void reportOnce(List<StatementLanguage> accepting) {
        String key = accepting.stream().map(p -> p.getClass().getName()).sorted()
                .collect(Collectors.joining(","));
        if (REPORTED.add(key) && LOGGER.isWarnEnabled()) {
            LOGGER.warn(
                    "More than one statement language accepts the same statement, the first of {} is used: {}",
                    accepting.size(), key);
        }
    }
}
