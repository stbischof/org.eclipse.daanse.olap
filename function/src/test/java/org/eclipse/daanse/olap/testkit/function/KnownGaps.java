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
package org.eclipse.daanse.olap.testkit.function;

import java.util.Set;

/**
 * Registered functions that are allowed to have no contract. The coverage meta test fails
 * when a registered function has neither a contract nor an entry here, and when an entry
 * here has a contract. That test is disabled at present, so neither is reported.
 */
public final class KnownGaps {

    /** Keys in the form of {@code FunctionContract.key()}: {@code "Name (AtomClassSimpleName)"}. */
    public static final Set<String> ALLOWED = Set.of(
            // no entries
    );

    private KnownGaps() {
    }
}