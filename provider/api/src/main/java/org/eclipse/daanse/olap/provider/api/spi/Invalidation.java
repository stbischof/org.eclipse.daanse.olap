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

/**
 * How a source tells the runtime that what it delivered earlier no longer holds. The runtime hands
 * its implementation to every source that is {@link Aware}.
 */
public interface Invalidation {

    /** The members of a hierarchy changed; members and cells read through it are dropped. */
    void membersChanged(HierarchyRef hierarchy);

    /** The facts of a cube the filter lets through changed. */
    void cellsChanged(CubeRef cube, CellFilter filter);

    /** Everything may have changed. */
    void everything();

    /** A source that wants to invalidate. */
    interface Aware {

        void bind(Invalidation invalidation);
    }
}
