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

import org.eclipse.daanse.olap.api.access.HierarchyAccess;
import org.eclipse.daanse.olap.api.element.Cube;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.execution.Execution;
import org.eclipse.daanse.olap.api.formatter.CellFormatter;
import org.eclipse.daanse.olap.api.query.component.Expression;
import org.eclipse.daanse.olap.api.result.Cell;
import org.eclipse.daanse.olap.api.result.CellReader;
import org.eclipse.daanse.olap.cellformatter.FormatStringCellFormatter;
import org.eclipse.daanse.olap.cellformatter.UserDefinedCellFormatter;
import org.eclipse.daanse.olap.format.FormatterCreateContext;
import org.eclipse.daanse.olap.format.FormatterFactory;
import org.eclipse.daanse.olap.result.CellInfo;
import org.eclipse.daanse.olap.result.ResultImpl;

/**
 * The result of a query against a runtime context ({@link RuntimeContext}).
 *
 * <p>The evaluation is the engine's own, {@link ResultImpl}: slicer and compound slicer, axes,
 * named sets, format strings and cell properties behave as they do for every other provider.
 * This class only says where the cells come from: a reader that answers every cell at once, or a
 * {@link SourceCellReader} that collects the cells of a pass and fetches them in blocks.
 */
public class RuntimeResult extends ResultImpl {

    public RuntimeResult(Execution execution, boolean execute) {
        super(execution, execute);
    }

    private SourceCellReader sourceReader;

    /** A member above the members a subselect keeps becomes a {@link RuntimeSubcubeRollupMember}. */
    @Override
    protected Member limitedRollupMember(Member source,
            Expression exp, HierarchyAccess access) {
        return source instanceof RuntimeMember member && !(source instanceof RuntimeLimitedMember)
                ? new RuntimeSubcubeRollupMember(member, exp, access) : source;
    }

    RuntimeContext context() {
        return RuntimeContext.of(execution.getDaanseStatement().getDaanseConnection().getContext());
    }

    @Override
    protected CellReader createCellReader(Cube cube) {
        CellReader reader = createSourceReader(cube);
        if (reader instanceof SourceCellReader source) {
            sourceReader = source;
        }
        return reader;
    }

    /**
     * The reader of this execution: the context's, over its cell source. A family whose context is not a provider
     * context brings its own reader over its own source here; the loading hooks of this result serve it alike.
     */
    protected CellReader createSourceReader(Cube cube) {
        return context().cellReaderFor(cube, execution);
    }

    /** The settled view of the cell reader: a named set's last evaluation reads what is known and books nothing. */
    @Override
    protected CellReader createAggregatingCellReader() {
        return sourceReader != null ? sourceReader.settled() : super.createAggregatingCellReader();
    }

    /**
     * {@inheritDoc}
     *
     * <p>A stored measure brings its formatter from the catalog; a calculated measure that names a cell formatter
     * class gets an instance of it ({@link #calculatedMeasureFormatter}).
     */
    @Override
    protected FormatStringCellFormatter formatterFor(
            Member measure) {
        // a calculated measure of a query is a RuntimeMeasure too, without a formatter of its own: only a
        // formatter the catalog gave settles it here
        if (measure instanceof RuntimeMeasure providerMeasure && providerMeasure.formatter() != null) {
            return providerMeasure.formatter();
        }
        return calculatedMeasureFormatter(measure);
    }

    @Override
    protected void beforeExecute(Cube cube) {
        super.beforeExecute(cube);
        makeQueryMeasureFormatters();
    }

    @Override
    protected FormatStringCellFormatter cellFormatterNamed(
            Member measure, String className) {
        CellFormatter made = FormatterFactory
                .instance().createCellFormatter(new FormatterCreateContext.Builder(
                        measure.getUniqueName()).formatterAttr(className).build());
        return made == null ? null : new UserDefinedCellFormatter(made);
    }

    @Override
    protected boolean loadPending() {
        return sourceReader != null && sourceReader.loadPending();
    }

    @Override
    protected void markDirty() {
        if (sourceReader != null) {
            sourceReader.markDirty();
        }
    }

    /**
     * Every pass that left cells to fetch is a loading phase, announced with the counters it added; a query
     * without a cell source never has one.
     */
    @Override
    protected void tracePhase() {
        if (sourceReader != null) {
            execution.tracePhase(sourceReader.hitCount(), sourceReader.getMissCount(), sourceReader.pendingCount());
        }
    }

    @Override
    protected void publishCounters() {
        if (sourceReader != null) {
            execution.setCellCacheHitCount(sourceReader.hitCount());
            execution.setCellCacheMissCount(sourceReader.getMissCount());
            execution.setCellCachePendingCount(sourceReader.pendingCount());
        }
    }

    @Override
    protected Cell createCell(int[] pos, CellInfo ci) {
        return new RuntimeCell(this, pos, ci);
    }
}
