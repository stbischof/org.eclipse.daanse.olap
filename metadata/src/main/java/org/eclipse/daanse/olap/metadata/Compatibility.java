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
package org.eclipse.daanse.olap.metadata;

import java.util.Arrays;
import java.util.Optional;

import org.eclipse.daanse.olap.metadata.model.CatalogDef;
import org.eclipse.daanse.olap.metadata.model.MetaItem;

/**
 * The server a catalog is to be valid for beside Daanse, as its names go: Daanse's own {@link NameRules} hold for every
 * catalog, a catalog meant for Analysis Services multidimensional obeys that server's rules for names too (AMO:
 * characters per object kind, 100 characters, reserved names). A catalog says it under the meta key
 * {@value #TAG} -- the builder's {@code compatibility(..)}, a tagged value of the same name in a mapping; a catalog that
 * says nothing is Daanse's.
 */
public enum Compatibility {

    /** Daanse's own rules, which every catalog obeys. */
    DAANSE("daanse"),

    /** Analysis Services multidimensional: its rules for names as well. */
    SSAS_MULTIDIMENSIONAL("ssas-multidimensional");

    /** The meta key a catalog names its compatibility under. */
    public static final String TAG = "daanse:compatibility";

    private final String word;

    Compatibility(String word) {
        this.word = word;
    }

    /** The word a catalog writes for it. */
    public String word() {
        return word;
    }

    /** The compatibility a word names, ignoring case. */
    public static Optional<Compatibility> named(String word) {
        return Arrays.stream(values()).filter(c -> c.word.equalsIgnoreCase(word == null ? "" : word.strip()))
                .findFirst();
    }

    /** The word a catalog writes under {@value #TAG}, if it writes one. */
    public static Optional<String> wordOf(CatalogDef catalog) {
        if (catalog.info() == null) {
            return Optional.empty();
        }
        return catalog.info().meta().stream().filter(item -> TAG.equals(item.key())).map(MetaItem::value)
                .findFirst();
    }
}
