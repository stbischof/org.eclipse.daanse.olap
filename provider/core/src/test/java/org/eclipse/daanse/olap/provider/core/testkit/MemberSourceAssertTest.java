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

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.eclipse.daanse.olap.provider.core.testkit.MemberSourceAssert.assertThatMembers;

import java.util.List;

import org.eclipse.daanse.olap.provider.api.spi.ContextHint;
import org.eclipse.daanse.olap.provider.api.spi.HierarchyRef;
import org.eclipse.daanse.olap.provider.api.spi.QueryContext;
import org.eclipse.daanse.olap.provider.core.testkit.RecordingMemberSource.Ask;
import org.eclipse.daanse.olap.provider.memory.MemoryStore;
import org.junit.jupiter.api.Test;

/** The assert on the member calls goes red, and its message names the expectation and every call. */
class MemberSourceAssertTest {

    private static final HierarchyRef STORE = new HierarchyRef("Sales", "Store", "Geo");

    private static RecordingMemberSource asked() {
        MemoryStore store = MemoryStore.of(Shop.CATALOG).declareMembersFromFacts();
        Shop.facts(store);
        RecordingMemberSource members = RecordingMemberSource.around(store);
        members.children(List.of(STORE.level("Country").member("DE")), ContextHint.NONE, QueryContext.UNBOUNDED);
        return members;
    }

    @Test
    void theNumberOfCallsIsNamedWithTheCallsThatHappened() {
        RecordingMemberSource members = asked();

        assertThatThrownBy(() -> assertThatMembers(members).wasAskedForChildrenTimes(2))
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining("CHILDREN to be asked 2 times, it was asked 1 times")
                .hasMessageContaining("#1 CHILDREN of [DE] answered [Berlin, Jena]");
    }

    @Test
    void aBundleOfParentsThatWasNeverAskedForIsShownAgainstTheCallsThatWere() {
        RecordingMemberSource members = asked();

        assertThatThrownBy(() -> assertThatMembers(members).askedForChildrenOf("DE", "FR"))
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining("one call for the children of")
                .hasMessageContaining("[DE, FR]")
                .hasMessageContaining("#1 CHILDREN of [DE]");
    }

    @Test
    void theMembersThatCameBackAreNamedAgainstTheOnesExpected() {
        RecordingMemberSource members = asked();

        assertThatThrownBy(() -> assertThatMembers(members).answeredWith(Ask.CHILDREN, "Berlin"))
                .isInstanceOf(AssertionError.class).hasMessageContaining("it answered")
                .hasMessageContaining("[Berlin, Jena]");
    }

    @Test
    void aCallAfterTheMarkIsShownAsTheOneThatShouldNotHaveHappened() {
        RecordingMemberSource members = asked();
        int done = members.calls().size();
        members.roots(STORE, ContextHint.NONE, QueryContext.UNBOUNDED);

        assertThatThrownBy(() -> assertThatMembers(members).wasNotAskedAgainSince(done))
                .isInstanceOf(AssertionError.class).hasMessageContaining("no call after the first 1")
                .hasMessageContaining("#2 ROOTS");
    }
}
