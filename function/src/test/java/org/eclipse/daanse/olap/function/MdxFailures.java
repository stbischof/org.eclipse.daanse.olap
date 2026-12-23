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
package org.eclipse.daanse.olap.function;

import org.opentest4j.AssertionFailedError;
import org.opentest4j.ValueWrapper;

/**
 * Puts the MDX expression in front of a failed check, keeping expected and actual, for example
 * {@code MdxFailures.naming("Count({})", () -> cell.hasValue(0))}.
 */
final class MdxFailures {

    private MdxFailures() {
    }

    static void naming(String expression, Runnable check) {
        try {
            check.run();
        } catch (AssertionFailedError failed) {
            String message = "MDX expression: " + expression + System.lineSeparator() + failed.getMessage();
            AssertionFailedError named = failed.isExpectedDefined() || failed.isActualDefined()
                    ? new AssertionFailedError(message, valueOf(failed.getExpected()), valueOf(failed.getActual()))
                    : new AssertionFailedError(message);
            named.setStackTrace(failed.getStackTrace());
            throw named;
        }
    }

    private static Object valueOf(ValueWrapper wrapper) {
        return wrapper == null ? null : wrapper.getValue();
    }
}
