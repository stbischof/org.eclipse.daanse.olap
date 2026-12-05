/*
 * Copyright (c) 2026 Contributors to the Eclipse Foundation.
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 */
package org.eclipse.daanse.olap.testkit.core;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;

import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.evaluator.Evaluator;
import org.eclipse.daanse.olap.api.result.ErrorValue;
import org.eclipse.daanse.olap.api.result.NotLoaded;
import org.eclipse.daanse.olap.api.result.NullValue;
import org.eclipse.daanse.olap.api.result.ObjectValue;
import org.junit.jupiter.api.Test;

class RecordingCellReaderTest {

    private final FakeHierarchy geo = Fake.hierarchy("Geo").level("City").members("A", "B").build();
    private final FakeHierarchy measures = Fake.measures("Amount");
    private final Member a = geo.member("A");
    private final Member b = geo.member("B");
    private final Member amount = measures.member("Amount");

    private static Evaluator at(Member... members) {
        return Refusing.proxy(Evaluator.class, "an evaluator at a fixed context",
                Map.of("getMembers", args -> members));
    }

    @Test
    void answersTheDeclaredCellWhoseMembersAreAllInTheContext() {
        RecordingCellReader reader = RecordingCellReader.empty().cell(5.0, a, amount);

        assertThat(reader.get(at(a, amount))).isEqualTo(new ObjectValue(5.0));
        assertThat(reader.get(at(b, amount))).isEqualTo(NullValue.INSTANCE);
        assertThat(reader.reads()).containsExactly(List.of(a, amount), List.of(b, amount));
        assertThat(reader.readCount()).isEqualTo(2);
    }

    @Test
    void aThrowableBecomesAnErrorCell() {
        IllegalStateException failure = new IllegalStateException("broken cell");
        RecordingCellReader reader = RecordingCellReader.empty().cell(failure, a);

        assertThat(reader.get(at(a, amount))).isEqualTo(new ErrorValue(failure));
    }

    @Test
    void computesUndeclaredCellsFromTheContext() {
        RecordingCellReader reader = RecordingCellReader.computing(context -> context.size() * 10);

        assertThat(reader.get(at(a, amount))).isEqualTo(new ObjectValue(20));
    }

    @Test
    void theFirstReadOfEachContextIsNotLoadedAndCountsAsMiss() {
        RecordingCellReader reader = RecordingCellReader.empty().cell(5.0, a).notLoadedOnFirstRead();

        assertThat(reader.get(at(a))).isEqualTo(NotLoaded.INSTANCE);
        assertThat(reader.get(at(a))).isEqualTo(new ObjectValue(5.0));
        assertThat(reader.get(at(b))).isEqualTo(NotLoaded.INSTANCE);
        assertThat(reader.getMissCount()).isEqualTo(2);
        assertThat(reader.isDirty()).isFalse();
        assertThat(RecordingCellReader.empty().dirty().isDirty()).isTrue();
    }
}
