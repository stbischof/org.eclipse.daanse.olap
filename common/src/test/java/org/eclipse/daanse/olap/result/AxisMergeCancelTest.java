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
package org.eclipse.daanse.olap.result;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Optional;

import org.eclipse.daanse.olap.api.execution.ExecutionContext;
import org.eclipse.daanse.olap.api.execution.ExecutionMetadata;
import org.eclipse.daanse.olap.api.execution.QueryCanceledException;
import org.eclipse.daanse.olap.testkit.core.ExecutionChainBuilder;
import org.eclipse.daanse.olap.testkit.core.Fake;
import org.eclipse.daanse.olap.testkit.core.FakeExecutionChain;
import org.junit.jupiter.api.Test;

/**
 * Merging the tuples of an axis asks the running execution every n tuples whether it is cancelled or past its
 * limit; a cancelled query ends there with its cancellation. Whether the limit is passed is the execution's own
 * answer to the same question (exec.abbruchFrist).
 */
class AxisMergeCancelTest {

    private static void merging(FakeExecutionChain chain, int tuples) {
        ExecutionContext scope = ExecutionContext.root(Optional.empty(), ExecutionMetadata.empty());
        scope.setExecution(chain.execution());
        AxisMemberList list = new AxisMemberList(Integer.MAX_VALUE);
        list.countOnly(true);
        ExecutionContext.where(scope, () -> list.mergeTupleList(AxisMemberListTest.axisOf(tuples)));
    }

    private static ExecutionChainBuilder everyHundredTuples() {
        return Fake.evaluator().config("checkCancelOrTimeoutInterval", 100);
    }

    @Test
    void theExecutionIsAskedEveryNTuples() {
        FakeExecutionChain chain = everyHundredTuples().buildChain();
        merging(chain, 250);
        assertThat(chain.checkCount()).as("tuples 0, 100 and 200").isEqualTo(3);
    }

    @Test
    void aCancelledQueryEndsWhileTheAxisIsMerged() {
        FakeExecutionChain chain = everyHundredTuples().cancelAfterChecks(1).buildChain();
        assertThatThrownBy(() -> merging(chain, 250)).isInstanceOf(QueryCanceledException.class);
        assertThat(chain.checkCount()).as("it ends at the second check, tuple 100").isEqualTo(2);
    }
}
