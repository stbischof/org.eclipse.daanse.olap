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
 *   SmartCity Jena, Stefan Bischof - initial
 */
package org.eclipse.daanse.olap.check.runtime.api;

import java.util.List;

import org.eclipse.daanse.olap.api.Context;
import org.eclipse.daanse.olap.check.model.check.CheckExecutionResult;
import org.eclipse.daanse.olap.check.model.check.OlapCheckSuite;
import org.eclipse.daanse.olap.check.runtime.impl.CheckExecutorImpl;

/**
 * Runs an {@link OlapCheckSuite} against a populated {@link Context} without depending on the runtime
 * implementation package.
 *
 * <pre>{@code
 * List<CheckExecutionResult> results = OlapCheckSuiteRunner.run(suite, context);
 * }</pre>
 */
public final class OlapCheckSuiteRunner {

    private OlapCheckSuiteRunner() {
    }

    /**
     * Execute the suite against the context and return the flat list of
     * {@link CheckExecutionResult}s — one per top-level check. Each result
     * contains a tree of child {@code CheckResult}s; callers flatten as
     * needed.
     */
    public static List<CheckExecutionResult> run(OlapCheckSuite suite, Context<?> context) {
        return new CheckExecutorImpl().execute(suite, context);
    }
}
