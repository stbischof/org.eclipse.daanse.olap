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
package org.eclipse.daanse.olap.provider.api.spi;

import java.util.List;

/**
 * What the query is about while members are read. A source may use it to leave out members
 * without facts; it never has to, the engine filters anyway.
 *
 * @param nonEmpty whether only members with facts are of interest
 * @param context  the members the query is restricted to, other hierarchies only
 * @param measures the measures whose facts count
 */
public record ContextHint(boolean nonEmpty, List<MemberRef> context, List<MeasureRef> measures) {

    public static final ContextHint NONE = new ContextHint(false, List.of(), List.of());

    public ContextHint {
        context = List.copyOf(context);
        measures = List.copyOf(measures);
    }
}
