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
package org.eclipse.daanse.olap.common;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

/**
 * A query part without forms of its own: it writes its toString, the walker takes it for a leaf, and explain names
 * the part and its class when it refuses.
 */
class AQueryPartWithoutItsOwnFormsTest {

    static final class Plain extends AbstractQueryPart {
        @Override
        public String toString() {
            return "plain part";
        }
    }

    static final class Holder extends AbstractQueryPart {
        private final Object[] children;

        Holder(Object... children) {
            this.children = children;
        }

        @Override
        public Object[] getChildren() {
            return children;
        }

        @Override
        public String toString() {
            return "holder";
        }
    }

    @Test
    void itWritesItsToString() {
        StringWriter text = new StringWriter();
        new Plain().unparse(new PrintWriter(text, true));
        assertThat(text.toString()).isEqualTo("plain part");
    }

    @Test
    void withoutChildrenTheWalkerTakesItForALeaf() {
        Plain leaf = new Plain();
        assertThat(leaf.getChildren()).isNull();
        List<Object> visited = new ArrayList<>();
        Walker walker = new Walker(new Holder(leaf, new Plain()));
        while (walker.hasMoreElements()) {
            visited.add(walker.nextElement());
        }
        assertThat(visited).hasSize(3).contains(leaf);
    }

    @Test
    void explainRefusesNamingThePartAndItsClass() {
        assertThatThrownBy(() -> new Plain().explain(new PrintWriter(new StringWriter())))
                .isInstanceOf(UnsupportedOperationException.class).hasMessageContaining("plain part")
                .hasMessageContaining(Plain.class.getName());
    }
}
