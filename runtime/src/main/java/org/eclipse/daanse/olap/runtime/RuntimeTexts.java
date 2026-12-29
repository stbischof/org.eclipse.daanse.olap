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
package org.eclipse.daanse.olap.runtime;

import java.util.Locale;
import java.util.function.Supplier;

import org.eclipse.daanse.olap.metadata.model.LocalizedText;

/** The text of a description in a language, for the parts of the tree that are no element with metadata. */
final class RuntimeTexts {

    private RuntimeTexts() {
    }

    /** The translation for the locale, as {@link LocalizedText#resolve} picks it; the own text where it has none. */
    static String in(LocalizedText text, Locale locale, Supplier<String> own) {
        if (text == null || text.translations().isEmpty()) {
            return own.get();
        }
        String translated = text.resolve(locale);
        return translated != null ? translated : own.get();
    }
}
