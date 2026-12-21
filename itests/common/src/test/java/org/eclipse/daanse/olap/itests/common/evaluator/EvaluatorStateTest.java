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
 *   SmartCity Jena - initial
 *   Stefan Bischof (bipolis.org) - initial
 */
package org.eclipse.daanse.olap.itests.common.evaluator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;

import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.evaluator.Evaluator;
import org.eclipse.daanse.olap.evaluator.EvaluatorImpl;
import org.eclipse.daanse.olap.evaluator.EvaluatorRoot;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;

/** What the evaluator remembers and restores: context, flags, savepoints, push and the parents' context. */
class EvaluatorStateTest {

    @Test
    void restoreAfterNestedSavepointsBringsEverythingBack() {
        ContextStack stack = ContextStack.of("Geo", "Time");
        EvaluatorImpl evaluator = stack.evaluator();
        evaluator.setContext(stack.leaf("Geo", 0));
        boolean nonEmpty = evaluator.isNonEmpty();
        boolean nativeEnabled = evaluator.nativeEnabled();
        boolean evalAxes = evaluator.isEvalAxes();
        int iterationLength = evaluator.getIterationLength();

        int outer = evaluator.savepoint();
        evaluator.setContext(stack.leaf("Time", 1));
        evaluator.setNonEmpty(!nonEmpty);
        evaluator.setNativeEnabled(!nativeEnabled);
        evaluator.setEvalAxes(!evalAxes);
        evaluator.setIterationLength(iterationLength + 7);
        int inner = evaluator.savepoint();
        evaluator.setContext(stack.leaf("Geo", 1));
        evaluator.setContext(stack.all("Time"));
        evaluator.restore(inner);
        assertThat(evaluator.getContext(stack.hierarchy("Geo"))).isEqualTo(stack.leaf("Geo", 0));
        assertThat(evaluator.getContext(stack.hierarchy("Time"))).isEqualTo(stack.leaf("Time", 1));
        assertThat(evaluator.isNonEmpty()).isEqualTo(!nonEmpty);
        evaluator.restore(outer);
        assertThat(evaluator.getContext(stack.hierarchy("Time"))).isEqualTo(stack.all("Time"));
        assertThat(evaluator.isNonEmpty()).isEqualTo(nonEmpty);
        assertThat(evaluator.nativeEnabled()).isEqualTo(nativeEnabled);
        assertThat(evaluator.isEvalAxes()).isEqualTo(evalAxes);
        assertThat(evaluator.getIterationLength()).isEqualTo(iterationLength);
    }

    @Test
    void withinASavepointOnlyTheFirstChangePerHierarchyIsRemembered() {
        ContextStack stack = ContextStack.of("Geo");
        EvaluatorImpl evaluator = stack.evaluator();
        int before = evaluator.savepoint();
        evaluator.setContext(stack.leaf("Geo", 0));
        int afterFirst = evaluator.savepoint();
        evaluator.setContext(stack.leaf("Geo", 1));
        evaluator.setContext(stack.leaf("Geo", 0));
        assertThat(afterFirst - before).describedAs("one command for the first change").isPositive();
        evaluator.restore(before);
        assertThat(evaluator.getContext(stack.hierarchy("Geo"))).isEqualTo(stack.all("Geo"));
    }

    @Test
    void unsafeSettingIsNotRememberedForRestore() {
        ContextStack stack = ContextStack.of("Geo");
        EvaluatorImpl evaluator = stack.evaluator();
        int savepoint = evaluator.savepoint();
        evaluator.setContext(stack.leaf("Geo", 1), false);
        assertThat(evaluator.savepoint()).describedAs("no command recorded").isEqualTo(savepoint);
        evaluator.restore(savepoint);
        assertThat(evaluator.getContext(stack.hierarchy("Geo"))).isEqualTo(stack.leaf("Geo", 1));   // an unsafe change survives a restore
    }

    @Test
    void aNullInAMemberListIsRefusedWithAMessage() {
        ContextStack stack = ContextStack.of("Geo");
        List<Member> withANull = new ArrayList<>();
        withANull.add(stack.leaf("Geo", 0));
        withANull.add(null);
        assertThatThrownBy(() -> stack.evaluator().setContext(withANull)).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("null");
    }

    @Test
    void pushInheritsTheStateAndKeepsTheParentUntouched() {
        ContextStack stack = ContextStack.of("Geo", "Time");
        EvaluatorImpl evaluator = stack.evaluator();
        evaluator.setContext(stack.leaf("Geo", 1));
        evaluator.setNonEmpty(true);
        Evaluator child = evaluator.push();
        assertThat(child.getContext(stack.hierarchy("Geo"))).isEqualTo(stack.leaf("Geo", 1));
        assertThat(child.isNonEmpty()).isTrue();
        child.setContext(stack.leaf("Time", 0));
        assertThat(evaluator.getContext(stack.hierarchy("Time"))).isEqualTo(stack.all("Time"));
    }

    @Test
    @Disabled("fixture: the fake hierarchy's All member is no calculable member, and pushAggregation puts it into the context")
    void pushAggregationGivesAChildThatLeavesTheParentUntouched() {
        // the fake hierarchy's All member is no calculable member, so the All on the aggregated hierarchy
        // cannot be asserted here; what can: the child is a new evaluator and the parent keeps its members
        ContextStack stack = ContextStack.of("Geo", "Time");
        EvaluatorImpl evaluator = stack.evaluator();
        evaluator.setContext(stack.leaf("Geo", 1));
        evaluator.setContext(stack.leaf("Time", 1));
        Evaluator aggregating = evaluator.pushAggregation(List.of(List.of(stack.leaf("Time", 0)), List.of(stack.leaf("Time", 1))));
        assertThat(aggregating).isNotSameAs(evaluator);
        assertThat(aggregating.getContext(stack.hierarchy("Geo"))).isEqualTo(stack.leaf("Geo", 1));
        assertThat(evaluator.getContext(stack.hierarchy("Time"))).isEqualTo(stack.leaf("Time", 1));
    }

    @Test
    void pushChecksForCancellation() {
        ContextStack stack = ContextStack.cancellingAfter(1, "Geo");
        EvaluatorImpl evaluator = stack.evaluator();
        assertThatThrownBy(() -> {
            for (int i = 0; i < 10; i++) {
                evaluator.push();
            }
        }).isInstanceOf(RuntimeException.class);
    }

    @Test
    void thePreviousContextIsFoundAcrossParentEvaluators() {
        ContextStack stack = ContextStack.of("Geo");
        EvaluatorImpl evaluator = stack.evaluator();
        evaluator.setContext(stack.leaf("Geo", 0));
        Evaluator child = evaluator.push();
        // the child has set nothing itself: the previous member of Geo is what the parent replaced, the All member
        assertThat(child.getPreviousContext(stack.hierarchy("Geo"))).isEqualTo(stack.all("Geo"));
        child.setContext(stack.leaf("Geo", 1));
        assertThat(child.getPreviousContext(stack.hierarchy("Geo"))).isEqualTo(stack.leaf("Geo", 0));
    }

    @Test
    void anEvaluatorOfAnArtOfItsOwnStaysOneAfterPush() {
        ContextStack stack = ContextStack.of("Geo");
        OwnArtEvaluator evaluator = new OwnArtEvaluator(stack.root());
        assertThat(evaluator.push()).isInstanceOf(OwnArtEvaluator.class);
    }

    /** An evaluator of an art of its own: the push has to hand back the same art. */
    static final class OwnArtEvaluator extends EvaluatorImpl {
        OwnArtEvaluator(EvaluatorRoot root) {
            super(root);
        }

        private OwnArtEvaluator(EvaluatorRoot root, OwnArtEvaluator parent,
                List<List<Member>> aggregationList) {
            super(root, parent, aggregationList);
        }

        @Override
        protected EvaluatorImpl pushClone(List<List<Member>> aggregationList) {
            return new OwnArtEvaluator(root, this, aggregationList);
        }
    }
}
