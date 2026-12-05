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

import java.util.List;

/**
 * Something that writes down every time the engine asked whether a set is computed natively.
 *
 * <p>Two things do: a reader put in front of another ({@link NativeSeam}) and the factory a context is
 * given ({@link NativeAnswers}). An assertion about what the engine asked reads them the same way.
 */
public interface NativeAsks {

    /** Every ask since it was built, in the order the functions asked. */
    List<NativeSeam.Ask> asks();

    /** The asks one per line, for a message that shows what the engine wanted. */
    String describe();
}
