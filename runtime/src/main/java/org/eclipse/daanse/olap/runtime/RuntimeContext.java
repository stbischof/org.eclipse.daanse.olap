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
package org.eclipse.daanse.olap.runtime;

import org.eclipse.daanse.olap.api.Context;
import org.eclipse.daanse.olap.api.element.Cube;
import org.eclipse.daanse.olap.api.execution.Execution;
import org.eclipse.daanse.olap.api.result.CellReader;
import org.eclipse.daanse.olap.evaluator.NativeEvaluatorFactory;
import org.eclipse.daanse.olap.provider.api.spi.CellSource;
import org.eclipse.daanse.olap.provider.api.spi.DrillThroughSource;
import org.eclipse.daanse.olap.provider.api.spi.Invalidation;
import org.eclipse.daanse.olap.provider.api.spi.WritebackSink;

/**
 * What the runtime -- binder, elements, readers, cells -- asks of the context it runs in: the sources a
 * context was given and the reader of an execution. A context that gives none -- a source family brings its
 * own through the cube's family: {@link LoadsCells}, {@link RowsBehindCells}, {@link
 * RuntimeCube.WritesThrough} -- answers with the defaults, and the runtime reads nothing from it.
 */
public interface RuntimeContext {

    /** The context's sources, or none when it is no runtime context. */
    static RuntimeContext of(Context<?> context) {
        return context instanceof RuntimeContext runtime ? runtime : NONE;
    }

    /** A context that gives the runtime nothing. */
    RuntimeContext NONE = new RuntimeContext() {
    };

    /** The reader of one execution over the context's cell source; {@code null} when it has none. */
    default CellReader cellReaderFor(Cube cube, Execution execution) {
        return null;
    }

    /** What the context reads the rows behind a cell from; {@code null} when it has none. */
    default DrillThroughSource drillThroughSource() {
        return null;
    }

    /**
     * Where the cells come from, as the source itself; {@code null} when the context has none. The reader of the
     * rows of a dimension asks it for the facts grouped by the levels when the member source names no rows.
     */
    default CellSource cellSource() {
        return null;
    }

    /** Where written values go; {@code null} when the context was given nowhere to put them. */
    default WritebackSink writebackSink() {
        return null;
    }

    /** Whom to tell that cells changed; {@code null} when nobody keeps them for the context. */
    default Invalidation invalidation() {
        return null;
    }

    /** What evaluates sets natively for the context; {@code null} for none. */
    default NativeEvaluatorFactory nativeEvaluatorFactory() {
        return null;
    }
}
