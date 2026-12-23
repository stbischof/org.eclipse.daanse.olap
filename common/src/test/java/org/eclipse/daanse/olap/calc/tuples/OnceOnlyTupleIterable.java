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

/**
 * Tuples that can be walked once - as a source reading from a connection delivers them - so that a
 * test sees what a second walk finds, for example {@code new OnceOnlyTupleIterable(pairs)}.
 */
final class OnceOnlyTupleIterable extends AbstractTupleIterable {

    private final List<List<Member>> tuples;
    private int consumed;

    OnceOnlyTupleIterable(List<List<Member>> tuples) {
        super(tuples.isEmpty() ? 1 : tuples.get(0).size());
        this.tuples = List.copyOf(tuples);
    }

    @Override
    public TupleCursor tupleCursor() {
        return new AbstractTupleCursor(arity) {

            @Override
            public boolean forward() {
                if (consumed >= tuples.size()) {
                    return false;
                }
                consumed++;
                return true;
            }

            @Override
            public List<Member> current() {
                return tuples.get(consumed - 1);
            }
        };
    }
}
