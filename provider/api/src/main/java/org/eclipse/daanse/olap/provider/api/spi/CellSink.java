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

/** Takes the cells of a fetch as they come. */
public interface CellSink {

    /**
     * One aggregated value.
     *
     * @param coordinate one member per grouped level, in the order of {@link CellQuery#groupBy()}
     * @param value {@code null} for an empty cell, which may as well be left out
     */
    void cell(List<MemberRef> coordinate, MeasureRef measure, Object value);
}
