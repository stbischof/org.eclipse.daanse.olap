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
 *   SmartCity Jena - initial
 *   Stefan Bischof (bipolis.org) - initial
 */
package org.eclipse.daanse.olap.xmla.connector.embedded.mdx;

import java.util.Optional;

import org.eclipse.daanse.xmla.model.mddataset.CellType;
import org.eclipse.daanse.xmla.model.mddataset.MdDataset;

/** The first cell of an answer as a client reads it: its value, or the error it carries instead. */
record Cells(String value, String error) {

    static Cells first(MdDataset dataset) {
        if (dataset.getCellData() == null || dataset.getCellData().getCell().isEmpty()) {
            throw new AssertionError("the answer has no cell");
        }
        CellType cell = dataset.getCellData().getCell().getFirst();
        if (cell.getValue() == null) {
            return new Cells(null, null);
        }
        Optional<String> error = cell.getValue().getError().stream().findFirst().map(e -> e.getDescription());
        return new Cells(error.isPresent() ? null : cell.getValue().getValue(), error.orElse(null));
    }
}
