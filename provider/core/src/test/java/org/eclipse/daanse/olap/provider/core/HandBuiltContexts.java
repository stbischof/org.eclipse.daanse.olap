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
package org.eclipse.daanse.olap.provider.core;

import org.eclipse.daanse.olap.runtime.RuntimeCatalog;

/** A context over a catalog a test of the runtime built by hand, for tests outside this package. */
public final class HandBuiltContexts {

    private HandBuiltContexts() {
    }

    public static ProviderContext over(RuntimeCatalog catalog) {
        return ProviderContext.over(catalog, null, null);
    }
}
