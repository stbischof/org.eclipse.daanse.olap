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

import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.calc.base.type.tuplebase.AbstractTupleCursor;

/**
 * A cursor that walks given tuples once and nothing more, so that a test sees the cursor contract
 * alone, for example {@code new ReplayingCursor(List.of(tuple(city("A"))))}.
 */
final class ReplayingCursor extends AbstractTupleCursor {

    private final List<List<Member>> tuples;
    private int position = -1;

    ReplayingCursor(List<List<Member>> tuples) {
        super(tuples.isEmpty() ? 1 : tuples.get(0).size());
        this.tuples = List.copyOf(tuples);
    }

    @Override
    public boolean forward() {
        if (position + 1 >= tuples.size()) {
            return false;
        }
        position++;
        return true;
    }

    @Override
    public List<Member> current() {
        return tuples.get(position);
    }
}
