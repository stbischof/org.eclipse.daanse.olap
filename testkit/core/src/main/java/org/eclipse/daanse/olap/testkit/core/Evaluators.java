/*
 * Copyright (c) 2026 Contributors to the Eclipse Foundation.
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 */
package org.eclipse.daanse.olap.testkit.core;

import java.util.Locale;
import java.util.Map;

import org.eclipse.daanse.olap.api.evaluator.Evaluator;

/**
 * Evaluators for calc tests that only pass an evaluator through, for example
 * {@code Calcs.of(3.0).evaluate(Evaluators.token())}.
 */
public final class Evaluators {

    private Evaluators() {
    }

    /**
     * @return an evaluator that refuses every method, so a calc that asks it anything fails with the method name
     */
    public static Evaluator token() {
        return Refusing.proxy(Evaluator.class, "Evaluators.token(), which is only passed through", Map.of());
    }

    /**
     * @return as {@link #token()}, but answering the locale of the connection: for a calc that reads a text in the
     *         signs of the client's language (VBA's number rule)
     */
    public static Evaluator inLocale(Locale locale) {
        return Refusing.proxy(Evaluator.class, "Evaluators.inLocale(" + locale + "), which is only passed through",
                Map.of("getQuery", args -> null, "getConnectionLocale", args -> locale));
    }
}
