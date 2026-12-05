/*
 * Copyright (c) 2026 Contributors to the Eclipse Foundation.
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 */
package org.eclipse.daanse.olap.testkit.result;

/**
 * Checks on why a query failed, over the whole chain of causes, for example
 * {@code assertThatMdx(run).failed().timedOut()} or {@code failed().withMessageContaining("Nowhere")}.
 */
public final class FailureAssert {

    private final Checks checks;
    private final QueryOutcome outcome;

    FailureAssert(Checks checks, QueryOutcome outcome) {
        this.checks = checks;
        this.outcome = outcome;
    }

    /**
     * Fails unless a query timeout is in the chain of causes.
     */
    public FailureAssert timedOut() {
        return hasCause(QueryOutcome.TIMEOUT, "a query timeout");
    }

    /**
     * Fails unless a cancel is in the chain of causes.
     */
    public FailureAssert wasCancelled() {
        return hasCause(QueryOutcome.CANCELED, "a cancel");
    }

    /**
     * Fails unless a throwable of this simple class name is in the chain of causes.
     */
    public FailureAssert withCauseNamed(String simpleClassName) {
        return hasCause(simpleClassName, "a " + simpleClassName);
    }

    /**
     * Fails unless the message of the failure or of one of its causes contains the text.
     */
    public FailureAssert withMessageContaining(String part) {
        if (outcome != null && outcome.causes().stream()
                .noneMatch(t -> t.getMessage() != null && t.getMessage().contains(part))) {
            checks.other("expected the failure to say \"" + part + "\", it says:\n  " + outcome.describeFailure(),
                    part, outcome.describeFailure());
        }
        return this;
    }

    private FailureAssert hasCause(String simpleClassName, String what) {
        if (outcome != null && !outcome.hasCauseNamed(simpleClassName)) {
            checks.other("expected the query to end by " + what + ", it failed with:\n  "
                    + outcome.describeFailure(), simpleClassName, outcome.describeFailure());
        }
        return this;
    }
}
