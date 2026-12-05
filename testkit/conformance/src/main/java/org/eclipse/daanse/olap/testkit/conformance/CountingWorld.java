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
package org.eclipse.daanse.olap.testkit.conformance;

/**
 * A world that also counts what the engine asked of whatever holds the data behind it. How the asking
 * happens is the implementation's own business -- a call to a source, a statement against a database --
 * so only the count is shared.
 */
public interface CountingWorld extends ConformanceWorld {

    /** How often the data behind the catalog was asked for cells, counted from now on. */
    int cellsAsked();

    /** Forget the count, so that the next question is measured on its own. */
    void forgetWhatWasAsked();
}
