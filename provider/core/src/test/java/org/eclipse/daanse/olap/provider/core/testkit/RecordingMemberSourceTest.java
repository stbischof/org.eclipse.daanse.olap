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
package org.eclipse.daanse.olap.provider.core.testkit;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.eclipse.daanse.olap.provider.api.spi.ContextHint;
import org.eclipse.daanse.olap.provider.api.spi.HierarchyRef;
import org.eclipse.daanse.olap.provider.api.spi.MemberRef;
import org.eclipse.daanse.olap.provider.api.spi.QueryContext;
import org.eclipse.daanse.olap.provider.core.testkit.RecordingMemberSource.Ask;
import org.eclipse.daanse.olap.provider.memory.MemoryStore;
import org.junit.jupiter.api.Test;

/** What the recording member source writes down, and what it leaves to the runtime. */
class RecordingMemberSourceTest {

    private static final HierarchyRef STORE = new HierarchyRef("Sales", "Store", "Geo");

    private static MemoryStore filled() {
        MemoryStore store = MemoryStore.of(Shop.CATALOG).declareMembersFromFacts();
        Shop.facts(store);
        return store;
    }

    @Test
    void everyCallIsWrittenDownWithWhatItWasAboutAndWhatCameBack() {
        RecordingMemberSource members = RecordingMemberSource.around(filled());
        MemberRef germany = STORE.level("Country").member("DE");

        members.roots(STORE, ContextHint.NONE, QueryContext.UNBOUNDED);
        members.children(List.of(germany), ContextHint.NONE, QueryContext.UNBOUNDED);

        assertThat(members.calls()).extracting(RecordingMemberSource.Call::describe).containsExactly(
                "#1 ROOTS of [Store].[Geo] answered [DE, FR]", "#2 CHILDREN of [DE] answered [Berlin, Jena]");
        assertThat(members.calls(Ask.CHILDREN)).hasSize(1);
    }

    @Test
    void theChildrenOfSeveralParentsAreOneCall() {
        RecordingMemberSource members = RecordingMemberSource.around(filled());

        members.children(List.of(STORE.level("Country").member("DE"), STORE.level("Country").member("FR")),
                ContextHint.NONE, QueryContext.UNBOUNDED);

        assertThat(members.calls()).singleElement().extracting(RecordingMemberSource.Call::about)
                .isEqualTo("[DE, FR]");
    }

    @Test
    void aSourceThatLeavesNamePathsToTheRuntimeAnswersNoneAndSaysSo() {
        RecordingMemberSource members = RecordingMemberSource.around(filled()).leavingNamePathsToTheRuntime();

        assertThat(members.byNamePath(STORE, List.of("DE", "Berlin"), QueryContext.UNBOUNDED)).isEmpty();
        assertThat(members.calls()).singleElement().extracting(RecordingMemberSource.Call::describe)
                .isEqualTo("#1 NAME_PATH of [Store].[Geo] [DE, Berlin] answered []");
    }

    @Test
    void aSourceThatAnswersNamePathsItselfIsWrittenDownWithTheMemberItFound() {
        RecordingMemberSource members = RecordingMemberSource.around(filled())
                .answeringNamePathsAlong("Country", "City");

        assertThat(members.byNamePath(STORE, List.of("DE", "Berlin"), QueryContext.UNBOUNDED))
                .hasValueSatisfying(placed -> {
                    assertThat(placed.parentKeyPath()).containsExactly("DE");
                    assertThat(placed.member().effectiveName()).isEqualTo("Berlin");
                });
        assertThat(members.calls(Ask.NAME_PATH)).singleElement()
                .extracting(RecordingMemberSource.Call::delivered).isEqualTo(List.of("Berlin"));
    }

    @Test
    void aNameThatNoMemberCarriesIsNoAnswerAtAll() {
        RecordingMemberSource members = RecordingMemberSource.around(filled())
                .answeringNamePathsAlong("Country", "City");

        assertThat(members.byNamePath(STORE, List.of("DE", "Nowhere"), QueryContext.UNBOUNDED)).isEmpty();
    }

    @Test
    void theCallsAfterAMarkAreTheOnesASecondRunMade() {
        RecordingMemberSource members = RecordingMemberSource.around(filled());
        members.roots(STORE, ContextHint.NONE, QueryContext.UNBOUNDED);
        int done = members.calls().size();

        members.children(List.of(STORE.level("Country").member("FR")), ContextHint.NONE, QueryContext.UNBOUNDED);

        assertThat(members.callsSince(done)).singleElement().extracting(RecordingMemberSource.Call::ask)
                .isEqualTo(Ask.CHILDREN);
    }

    @Test
    void aSourceThatWasNeverAskedSaysSo() {
        assertThat(RecordingMemberSource.around(filled()).describe()).isEqualTo("  no call for members");
    }
}
