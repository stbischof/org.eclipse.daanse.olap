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

/** Takes the values a client writes into cells. */
public interface WritebackSink {

    /**
     * A new value for a cell. The runtime has already spread a value written above the leaves over
     * the leaves, so every coordinate names leaf members.
     */
    void write(List<MemberRef> coordinate, MeasureRef measure, Object value, QueryContext context);

    /** Makes what was written since the last commit permanent. */
    void commit();

    /** Drops what was written since the last commit. */
    void rollback();

    /**
     * Whether this sink takes the values of that measure group of that cube.
     *
     * <p>A written value is kept beside the facts it belongs to, and those are the facts of one measure
     * group; a sink that keeps only some of them says so here, and a client is told before it offers
     * writing at all. The default takes everything, which is what a sink of one store means.
     *
     * @param cube         the cube the cell belongs to
     * @param measureGroup the group of the measure that is written
     */
    default boolean takes(CubeRef cube, String measureGroup) {
        return true;
    }
}
