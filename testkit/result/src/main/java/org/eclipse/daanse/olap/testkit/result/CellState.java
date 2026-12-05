/*
 * Copyright (c) 2026 Contributors to the Eclipse Foundation.
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 */
package org.eclipse.daanse.olap.testkit.result;

/**
 * What a cell holds: a value, nothing (NULL, which the engine does not tell apart from empty) or an evaluation
 * error, for example {@code assertThat(view.cell(Coord.of(0, 1)).state()).isEqualTo(CellState.EMPTY)}.
 */
public enum CellState {
    VALUE, EMPTY, ERROR
}
