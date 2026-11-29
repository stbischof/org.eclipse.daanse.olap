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

/** The keys a source may hand out beside the values of its own data. */
public final class MemberKeys {

    /**
     * The key of a member whose coordinate the data leaves open: a fact that belongs to a dimension
     * without saying where in it.
     *
     * <p>Such a member is a member like any other -- it carries the facts that name no coordinate, it
     * stands on its level, it can be named in a query -- and it stands <em>before</em> its siblings.
     * A client is shown the literal the context is told to show for it, not the text below.
     *
     * <p>It is deliberately not {@code null}: a key travels through maps, lists, caches and wire
     * formats, and a stand-in that is an object of its own never turns any of them into a trap.
     */
    public static final Comparable<Object> MISSING = new Missing();

    private MemberKeys() {
    }

    private static final class Missing implements Comparable<Object> {

        @Override
        public int compareTo(Object other) {
            return other == this ? 0 : -1;
        }

        @Override
        public String toString() {
            return "(missing)";
        }
    }
}
