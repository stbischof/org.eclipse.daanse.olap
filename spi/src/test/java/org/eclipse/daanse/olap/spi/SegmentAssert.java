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
package org.eclipse.daanse.olap.spi;

/**
 * The two entry points of the segment asserts, for example
 * {@code assertThatBody(body).servesAt(cell(0, 1), 20)}.
 */
public final class SegmentAssert {

    private SegmentAssert() {
    }

    /** Asks what a header excludes and what it still answers. */
    public static SegmentHeaderAssert assertThatHeader(SegmentHeader header) {
        return new SegmentHeaderAssert(header);
    }

    /** Asks what a body serves at a place and how many cells it holds. */
    public static SegmentBodyAssert assertThatBody(SegmentBody body) {
        return new SegmentBodyAssert(body);
    }
}
