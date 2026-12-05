/*
 * Copyright (c) 2026 Contributors to the Eclipse Foundation.
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 */
package org.eclipse.daanse.olap.testkit.result;

import java.util.function.BiPredicate;

/**
 * How a hierarchy key names the hierarchy of a member, strongest first, for example
 * {@code HierarchyMatch.NAME.matches(member, "Store")}.
 */
enum HierarchyMatch {
    UNIQUE_NAME((m, key) -> key.equals(m.hierarchyUniqueName())),
    NAME((m, key) -> key.equals(m.hierarchyName())),
    DIMENSION((m, key) -> key.equals(m.dimensionName()) || key.equals(m.dimensionUniqueName()));

    private final BiPredicate<MemberView, String> rule;

    HierarchyMatch(BiPredicate<MemberView, String> rule) {
        this.rule = rule;
    }

    boolean matches(MemberView member, String key) {
        return rule.test(member, key);
    }
}
