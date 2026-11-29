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
 * Names a member by the keys from the top level down to it; the All member is not part of the
 * path. With a compound key, a path element is itself a {@link List}.
 */
public record MemberRef(LevelRef level, List<Object> keyPath, boolean own) {

    public MemberRef {
        keyPath = List.copyOf(keyPath);
    }

    /** The member and everything below it. */
    public MemberRef(LevelRef level, List<Object> keyPath) {
        this(level, keyPath, false);
    }

    /**
     * The facts written to the member itself, not to its descendants ({@code .DataMember} of a parent in a
     * parent-child hierarchy). A source compares the path exactly instead of by prefix.
     */
    public MemberRef ownOnly() {
        return new MemberRef(level, keyPath, true);
    }

    /** The key of the member itself. */
    public Object key() {
        return keyPath.get(keyPath.size() - 1);
    }

    public HierarchyRef hierarchy() {
        return level.hierarchy();
    }
}
