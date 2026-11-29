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

/**
 * Where the cell values come from.
 *
 * <p>The values are aggregated by the source, with the aggregator of each measure. The source may
 * answer more than was asked, further measures or members the filter excludes; the runtime keeps
 * what it can use. It must not answer less: a cell that is not delivered is empty.
 */
public interface CellSource {

    void fetch(CellQuery query, QueryContext context, CellSink sink);
}
