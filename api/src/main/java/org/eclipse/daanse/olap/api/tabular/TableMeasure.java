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
package org.eclipse.daanse.olap.api.tabular;

import java.util.Objects;
import java.util.Optional;

import org.eclipse.daanse.olap.api.element.Member;

/**
 * A measure as a table holds it: no column, a value worked out for the rows a query groups by.
 *
 * @param name     the name DAX writes, the measure's name
 * @param csdlName the identifier CSDL writes, unique among the columns and measures of its table
 * @param hidden   whether a client is shown the measure
 * @param measure  the measure of the cube
 * @param formatBy the hidden measure that gives its format, where it has one
 */
public record TableMeasure(String name, String csdlName, boolean hidden, Member measure,
        Optional<FormatString> formatBy) {

    public TableMeasure {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(csdlName, "csdlName");
        Objects.requireNonNull(measure, "measure");
        Objects.requireNonNull(formatBy, "formatBy");
    }

    /** A measure without a format of its own. */
    public TableMeasure(String name, String csdlName, boolean hidden, Member measure) {
        this(name, csdlName, hidden, measure, Optional.empty());
    }

    /**
     * The hidden measure {@code <Measure>.FormatString} a client formats a measure by, as Analysis Services gives it.
     *
     * @param name     the name DAX writes
     * @param csdlName the identifier CSDL writes, unique among the columns and measures of its table
     * @param format   the format, as a tabular client reads it ({@link TabularFormats})
     */
    public record FormatString(String name, String csdlName, String format) {

        public FormatString {
            Objects.requireNonNull(name, "name");
            Objects.requireNonNull(csdlName, "csdlName");
            Objects.requireNonNull(format, "format");
        }
    }
}
