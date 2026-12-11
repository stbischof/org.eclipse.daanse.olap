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

import java.util.Locale;
import java.util.function.Supplier;

/**
 * The language a Discover request asks in (LocaleIdentifier), in which a rowset answers its texts. The connector binds
 * it for the time of one request; the connections a session keeps are no place for it, as a session may ask in two
 * languages. Unbound, every text is the element's own.
 */
public final class RequestLanguage {

    private static final ScopedValue<Locale> LANGUAGE = ScopedValue.newInstance();

    private RequestLanguage() {
    }

    /**
     * Runs the request in this language.
     *
     * @param language the language of the request, {@code null} for none
     * @param request  what answers the request
     * @param <T>      the answer
     * @return what the request answers
     */
    public static <T> T in(Locale language, Supplier<T> request) {
        return language == null ? request.get() : ScopedValue.where(LANGUAGE, language).call(request::get);
    }

    /**
     * The language of the request being answered.
     *
     * @return the language, or {@code null} where the request names none
     */
    public static Locale current() {
        return LANGUAGE.isBound() ? LANGUAGE.get() : null;
    }
}
