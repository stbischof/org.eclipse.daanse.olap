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
package org.eclipse.daanse.olap.itests.provider.ragged;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/**
 * The parent of a member below a hidden one is the visible ancestor, as Mondrian answers it and as the unique
 * name names it (visible ancestors only); the hidden member stays where it is, but {@code .Parent} does not
 * stop at it.
 */
class TheParentOfAMemberBelowAHiddenOneTest {

    @Test
    void theParentIsTheVisibleAncestor() {
        try (var world = RaggedHierarchyTest.geo()) {
            assertThat(RaggedHierarchyTest.rows(world, "{[Place].[Place].[DE].[Berlin].Parent}"))
                    .containsExactly("[Place].[Place].[DE]");
            assertThat(RaggedHierarchyTest.rows(world, "{[Place].[Place].[DE].[North].[Jena].Parent}"))
                    .containsExactly("[Place].[Place].[DE].[North]");
        }
    }
}
