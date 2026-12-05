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
package org.eclipse.daanse.olap.testkit.result;

import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.rowColumn;

import java.time.Duration;

import org.junit.jupiter.api.Test;

/**
 * A check that has two names does the same thing under both.
 *
 * <p>Failure is {@code failed()} on a measured run and {@code fails()} on the entry point of the world, and a
 * cell is read by {@code cellAt(address)} or, as everywhere else, by {@code cell(..)}. Both spellings are
 * reached by whoever writes a test, and the compiler is the slow way to tell them which one exists.
 */
class TheTwoSpellingsOfACheckTest {

    private static final QueryOutcome FAILED = QueryOutcome.failed("SELECT",
            new RuntimeException("query failed", new IllegalStateException("MDX object 'Nowhere' not found")),
            Duration.ofMillis(12));

    @Test
    void failsIsFailed() {
        assertThatMdx(FAILED).fails().withMessageContaining("Nowhere");
        assertThatMdx(FAILED).failed().withMessageContaining("Nowhere");
    }

    @Test
    void aCellIsReadByAnAddressUnderEitherName() {
        ResultAssert result = assertThatMdx(Shop.twoByTwo());

        result.cell(rowColumn(0, 0)).isNotEmpty();
        result.cellAt(rowColumn(0, 0)).isNotEmpty();
    }
}
