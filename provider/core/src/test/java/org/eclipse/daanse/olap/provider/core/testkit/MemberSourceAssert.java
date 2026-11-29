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

import java.util.List;

import org.assertj.core.api.AbstractAssert;
import org.eclipse.daanse.olap.provider.core.testkit.RecordingMemberSource.Ask;
import org.eclipse.daanse.olap.provider.core.testkit.RecordingMemberSource.Call;

/**
 * What a test says about the calls a member source was asked, as in
 * {@code assertThatMembers(members).wasAskedForChildrenTimes(1).askedForChildrenOf("DE", "FR")}.
 *
 * <p>A failure names what was expected and lists every call that really happened.
 */
public final class MemberSourceAssert extends AbstractAssert<MemberSourceAssert, RecordingMemberSource> {

    private MemberSourceAssert(RecordingMemberSource actual) {
        super(actual, MemberSourceAssert.class);
    }

    public static MemberSourceAssert assertThatMembers(RecordingMemberSource members) {
        return new MemberSourceAssert(members);
    }

    /** The source was asked this often for the children of members, however many parents each call named. */
    public MemberSourceAssert wasAskedForChildrenTimes(int calls) {
        return wasAskedTimes(Ask.CHILDREN, calls);
    }

    /** The source was asked this often for this kind of answer. */
    public MemberSourceAssert wasAskedTimes(Ask ask, int calls) {
        isNotNull();
        List<Call> made = actual.calls(ask);
        if (made.size() != calls) {
            failWithMessage("%nExpected %s to be asked %s times, it was asked %s times:%n%s", ask, calls,
                    made.size(), actual.describe());
        }
        return this;
    }

    /** The source was never asked for this kind of answer. */
    public MemberSourceAssert wasNeverAsked(Ask ask) {
        return wasAskedTimes(ask, 0);
    }

    /** The children of all these members were asked for in one single call, which is what bundling means. */
    public MemberSourceAssert askedForChildrenOf(String... parents) {
        isNotNull();
        List<Call> made = actual.calls(Ask.CHILDREN);
        String expected = List.of(parents).toString();
        if (made.stream().noneMatch(call -> call.about().equals(expected))) {
            failWithMessage("%nExpected one call for the children of%n  %s%nthere was none among:%n%s", expected,
                    actual.describe());
        }
        return this;
    }

    /** No call was made after the first {@code done} ones, which is what reading from the tree looks like. */
    public MemberSourceAssert wasNotAskedAgainSince(int done) {
        isNotNull();
        List<Call> later = actual.callsSince(done);
        if (!later.isEmpty()) {
            failWithMessage("%nExpected no call after the first %s, but %s followed:%n%s", done, later.size(),
                    actual.describe());
        }
        return this;
    }

    /** The calls of this kind delivered exactly these members, in this order, over all of them. */
    public MemberSourceAssert answeredWith(Ask ask, String... members) {
        isNotNull();
        List<String> delivered = actual.calls(ask).stream().flatMap(call -> call.delivered().stream()).toList();
        if (!delivered.equals(List.of(members))) {
            failWithMessage("%nExpected %s to answer%n  %s%nit answered%n  %s%nof:%n%s", ask, List.of(members),
                    delivered, actual.describe());
        }
        return this;
    }
}
