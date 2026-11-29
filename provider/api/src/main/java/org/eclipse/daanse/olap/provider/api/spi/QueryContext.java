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
package org.eclipse.daanse.olap.provider.api.spi;

import java.time.Instant;
import java.util.Optional;

/** The running query, as far as a source needs it: it may be cancelled and it may have a deadline. */
public interface QueryContext {

    /** A query nobody cancels and that has all the time. */
    QueryContext UNBOUNDED = new QueryContext() {
        @Override
        public boolean isCancelled() {
            return false;
        }

        @Override
        public Optional<Instant> deadline() {
            return Optional.empty();
        }
    };

    /** A source that works for long checks this now and then and gives up when it is {@code true}. */
    boolean isCancelled();

    Optional<Instant> deadline();
}
