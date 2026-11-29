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
 * What a source does itself, so that the runtime does not do it a second time. Every answer
 * defaults to "the runtime does it".
 */
public interface ProviderCapabilities {

    ProviderCapabilities DEFAULT = new ProviderCapabilities() {
    };

    /** The source caches cells itself; the runtime asks again every time. */
    default boolean managesOwnCellCache() {
        return false;
    }

    /**
     * Whether the cells of a level's members add up to the cell of their parent, so that the runtime
     * may roll up what it has instead of fetching. Not so when a fact belongs to several members.
     */
    default boolean rollupSafe(LevelRef level) {
        return true;
    }
}
