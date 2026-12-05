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
package org.eclipse.daanse.olap.testkit.world;

import org.junit.platform.engine.TestExecutionResult;
import org.junit.platform.engine.support.descriptor.MethodSource;
import org.junit.platform.launcher.TestExecutionListener;
import org.junit.platform.launcher.TestIdentifier;

/**
 * Tells the {@link WorldLedger} which test a thread runs: JUnit starts and ends a test on the thread that runs it, so
 * the test is set there when it starts and removed when it ends; a container starting on a thread removes what an
 * earlier test or the thread's maker left there. A thread the test starts takes the test along, and the queries it
 * asks are written as the test's, also while other tests run beside it.
 */
public final class TestOfTheThread implements TestExecutionListener {

    @Override
    public void executionStarted(TestIdentifier identifier) {
        if (identifier.isTest() && identifier.getSource().orElse(null) instanceof MethodSource method) {
            WorldLedger.running(new WorldLedger.Asker(method.getClassName(), method.getMethodName(), type(method)));
        } else {
            WorldLedger.running(null);
        }
    }

    @Override
    public void executionFinished(TestIdentifier identifier, TestExecutionResult result) {
        if (identifier.isTest()) {
            WorldLedger.running(null);
        }
    }

    private static Class<?> type(MethodSource method) {
        try {
            return method.getJavaClass();
        } catch (RuntimeException e) {
            return null;
        }
    }
}
