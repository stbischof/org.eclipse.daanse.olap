/*
 * Copyright (c) 2026 Contributors to the Eclipse Foundation.
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 * SPDX-License-Identifier: EPL-2.0
 *
 * Contributors:
 *   Stefan Bischof (bipolis.org) - initial
 */
package org.eclipse.daanse.olap.metadata;

import java.util.Arrays;
import java.util.List;

import org.eclipse.daanse.olap.findings.Finding;
import org.eclipse.daanse.olap.findings.FindingException;
import org.eclipse.daanse.olap.metadata.builder.CatalogBuilder;
import org.eclipse.daanse.olap.metadata.model.CatalogDef;

/**
 * Where describing a catalog in code starts.
 *
 * <pre>{@code
 * CatalogDef sales = Olap.catalog("Sales")
 *     .dimension("Time", d -> d.time().hierarchy(h -> h
 *         .level("Year", l -> l.kind(LevelKind.TIME_YEARS))
 *         .level("Month", l -> l.kind(LevelKind.TIME_MONTHS))))
 *     .cube("Sales", c -> c
 *         .dimension("Order Date", "Time")
 *         .dimension("Ship Date", "Time")
 *         .measure("Amount")
 *         .kpi("Growth", k -> k.value("[Measures].[Amount]")))
 *     .build();
 * }</pre>
 */
public final class Olap {

    private Olap() {
    }

    /** Starts the description of a catalog; {@code build()} validates it. */
    public static CatalogBuilder catalog(String name) {
        return new CatalogBuilder(name);
    }

    /**
     * Every finding in a description that was put together without the builder, warnings included; no error when
     * valid. The catalog is checked against the compatibility it names, Daanse's own where it names none.
     */
    public static List<Finding> validate(CatalogDef catalog) {
        return ModelValidator.validate(catalog, Compatibility.DAANSE);
    }

    /**
     * Every finding in a description, against the compatibility it names, and against {@code fallback} where it names
     * none -- the compatibility a context has in force for its catalogs.
     */
    public static List<Finding> validate(CatalogDef catalog, Compatibility fallback) {
        return ModelValidator.validate(catalog, fallback);
    }

    /**
     * Holds a catalog to the compatibility it names, or to the one a context has in force ({@code word}, as the tag
     * {@link Compatibility#TAG} writes it) where it names none, and gives every finding, warnings included.
     *
     * @throws FindingException         with every finding that stops the work, where the catalog breaks a rule of
     *                                  that compatibility
     * @throws IllegalArgumentException where the word names no compatibility
     */
    public static List<Finding> requireValidFor(CatalogDef catalog, String word) {
        Compatibility compatibility = Compatibility.named(word).orElseThrow(() -> new IllegalArgumentException(
                "the compatibility " + word + " is none of " + Arrays.stream(Compatibility.values())
                        .map(Compatibility::word).toList()));
        List<Finding> found = validate(catalog, compatibility);
        List<Finding> aborting = found.stream().filter(Finding::aborts).toList();
        if (!aborting.isEmpty()) {
            throw new FindingException(aborting);
        }
        return found;
    }
}
