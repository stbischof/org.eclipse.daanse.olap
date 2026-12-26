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
package org.eclipse.daanse.olap.access;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.eclipse.daanse.olap.api.access.AccessCatalog;
import org.eclipse.daanse.olap.api.access.AccessCube;
import org.eclipse.daanse.olap.api.access.AccessDimension;
import org.eclipse.daanse.olap.api.access.AccessHierarchy;
import org.eclipse.daanse.olap.api.access.AccessMember;
import org.junit.jupiter.api.Test;

/**
 * The order the access kinds are declared in is how generous they are.
 *
 * <p>A union of roles takes, for each thing, the most generous answer any of its roles gives -- and it
 * finds that answer by the order the constants are declared in. So the order is not a formatting choice:
 * NONE has to come first and ALL last, in every one of the five access kinds, or a union answers less than
 * one of its roles, and answers differently depending on which role was named first.
 */
class AccessOrderIsGenerosityTest {

    @Test
    void noneIsTheLeastAndAllTheMostGenerousOfEveryKind() {
        for (List<? extends Enum<?>> kind : List.of(
                List.of(AccessCatalog.values()),
                List.of(AccessCube.values()),
                List.of(AccessDimension.values()),
                List.of(AccessHierarchy.values()),
                List.of(AccessMember.values()))) {
            assertThat(kind.getFirst().name()).as(kind.getFirst().getDeclaringClass().getSimpleName())
                    .isEqualTo("NONE");
            assertThat(kind.getLast().name()).as(kind.getLast().getDeclaringClass().getSimpleName())
                    .isEqualTo("ALL");
        }
    }

    /** For a member, a grant with a hole in it ranks below a plain grant of everything. */
    @Test
    void aMemberGrantedWithAHoleRanksBelowOneGrantedWhole() {
        assertThat(AccessMember.CUSTOM.ordinal()).isLessThan(AccessMember.ALL.ordinal());
        assertThat(AccessMember.RESTRICTED.ordinal()).isLessThan(AccessMember.ALL.ordinal());
        assertThat(AccessMember.NONE.ordinal()).isLessThan(AccessMember.CUSTOM.ordinal());
    }
}
