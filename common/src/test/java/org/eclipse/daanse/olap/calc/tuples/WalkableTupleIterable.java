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
package org.eclipse.daanse.olap.calc.tuples;

import java.util.List;

import org.eclipse.daanse.olap.api.calc.tuple.TupleCursor;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.calc.base.type.tuplebase.AbstractTupleCursor;
import org.eclipse.daanse.olap.calc.base.type.tuplebase.AbstractTupleIterable;

/** An iterable that hands out the same tuples on every walk and counts how often it was walked. */
final class WalkableTupleIterable extends AbstractTupleIterable {

    private final List<List<Member>> tuples;
    private int walks;

    WalkableTupleIterable(List<List<Member>> tuples) {
        super(tuples.isEmpty() ? 1 : tuples.get(0).size());
        this.tuples = List.copyOf(tuples);
    }

    int walks() {
        return walks;
    }

    @Override
    public TupleCursor tupleCursor() {
        walks++;
        return new AbstractTupleCursor(arity) {

            private int reached;

            @Override
            public boolean forward() {
                if (reached >= tuples.size()) {
                    return false;
                }
                reached++;
                return true;
            }

            @Override
            public List<Member> current() {
                return tuples.get(reached - 1);
            }
        };
    }
}
