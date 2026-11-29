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

/** Names a level of a hierarchy. */
public record LevelRef(HierarchyRef hierarchy, String level) {

    public MemberRef member(Object... keyPath) {
        return new MemberRef(this, List.of(keyPath));
    }
}
