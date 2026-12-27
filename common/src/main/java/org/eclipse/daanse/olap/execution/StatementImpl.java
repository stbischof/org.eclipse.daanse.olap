/*
 * Copyright (c) 2025 Contributors to the Eclipse Foundation.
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
package org.eclipse.daanse.olap.execution;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.sql.ResultSet;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

import org.eclipse.daanse.olap.action.DrillThroughActions;
import org.eclipse.daanse.olap.api.Context;
import org.eclipse.daanse.olap.api.access.Role;
import org.eclipse.daanse.olap.api.calc.ResultStyle;
import org.eclipse.daanse.olap.api.connection.Connection;
import org.eclipse.daanse.olap.api.element.Cube;
import org.eclipse.daanse.olap.api.element.DrillThroughAction;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.element.OlapElement;
import org.eclipse.daanse.olap.api.exception.OlapRuntimeException;
import org.eclipse.daanse.olap.api.execution.ExecutionContext;
import org.eclipse.daanse.olap.api.execution.QueryCanceledException;
import org.eclipse.daanse.olap.api.execution.QueryTimeoutException;
import org.eclipse.daanse.olap.api.execution.Statement;
import org.eclipse.daanse.olap.api.query.component.DrillThrough;
import org.eclipse.daanse.olap.api.query.component.Explain;
import org.eclipse.daanse.olap.api.query.component.Query;
import org.eclipse.daanse.olap.api.query.component.QueryComponent;
import org.eclipse.daanse.olap.api.result.Cell;
import org.eclipse.daanse.olap.api.result.CellSet;
import org.eclipse.daanse.olap.api.result.DrillThroughRows;
import org.eclipse.daanse.olap.common.ExecuteDurationUtil;
import org.eclipse.daanse.olap.connection.ConnectionBase;
import org.eclipse.daanse.olap.result.CellImpl;
import org.eclipse.daanse.olap.result.CellSetImpl;
import org.eclipse.daanse.olap.result.RowsResultSet;

public class StatementImpl extends AbstractStatement implements Statement {

    private Connection connection;
    private boolean closed;
    protected Context context;

    /**
     * Current cell set, or null if the statement is not executing anything.
     * Any method which modifies this member must synchronize
     * on the MondrianOlap4jStatement.
     */
    CellSetImpl openCellSet;

    public StatementImpl(Connection connection) {
        super(connection.getContext().getConfig().queryTimeout());
        assert connection != null;
        this.connection = connection;
        this.context = connection.getContext();
        this.closed = false;
    }

    @Override
    public Connection getConnection() {
        return connection;
    }

    @Override
    public CellSet executeQuery(String mdx) {
        final Query query = parseQuery(mdx);
        return executeOlapQueryInternal(query);

    }

    @Override
    public CellSet executeQuery(Query query) {
        return executeOlapQueryInternal(query);

    }

    @Override
    public ResultSet executeQuery(
        String mdx,
        Optional<String> tabFields,
        int[] rowCountSlot
    )  {
        QueryComponent parseTree;
        try {
            parseTree =
                connection.parseStatement(mdx);
        } catch (OlapRuntimeException e) {
            throw new RuntimeException(
                "daanse gave exception while parsing query: " + e.getMessage(), e);
        }
        return executeQuery(parseTree, tabFields, rowCountSlot);
    }

    @Override
    public ResultSet executeQuery(
        QueryComponent queryComponent,
        Optional<String> tabFields,
        int[] rowCountSlot
    )  {
        if (queryComponent instanceof DrillThrough drillThrough) {
            final Query query = drillThrough.getQuery();
            query.setResultStyle(ResultStyle.LIST);
            //setQuery(query);
            CellSet cellSet = executeOlapQueryInternal(query);
            final List<Integer> coords = Collections.nCopies(
                cellSet.getAxes().size(), 0);
            final Cell cell =
                cellSet.getCell(coords);

            List<OlapElement> fields = drillThrough.getReturnList();
            if(fields.isEmpty()) {
                Cube rolapCube = cellSet.getMetaData().getCube();


                // the default of the cell's measure group before one on every cell (SSAS MeasureGroupMeasures)
                Member measure = rolapCube.getHierarchies().stream()
                    .filter(h -> h.getDimension().isMeasures()).findFirst()
                    .map(cell::getContextMember).orElse(null);
                DrillThroughAction rolapDrillThroughAction =
                    DrillThroughActions.defaultFor(rolapCube, measure).orElse(null);
                if(rolapDrillThroughAction != null) {
                    // the fallback gives the role no column it hides, as the action's CONTENT in
                    // MDSCHEMA_ACTIONS does not
                    Role role = getConnection().getRole();
                    fields = rolapDrillThroughAction.getOlapElements().stream()
                        .filter(field -> role == null || role.canAccess(field)).toList();
                }
            }

            ResultSet resultSet =
                ((CellImpl)cell).drillThroughInternal(
                    drillThrough.getMaxRowCount(),
                    drillThrough.getFirstRowOrdinal(),
                    fields,
                    true,
                    null,
                    rowCountSlot);
            if (resultSet == null) {
                throw new RuntimeException(
                    "Cannot do DrillThrough operation on the cell");
            }
            return resultSet;
        } else if (queryComponent instanceof Explain explain) {
            // one row with one text column PLAN, as the olap4j statement answered it; it answered null
            final String plan = explainInternal(explain.getQuery());
            return RowsResultSet.over(new DrillThroughRows() {
                private int row = -1;

                @Override
                public List<String> getColumnNames() {
                    return List.of("PLAN");
                }

                @Override
                public boolean next() {
                    return ++row == 0;
                }

                @Override
                public Object getValue(int columnIndex) {
                    return plan;
                }

                @Override
                public void close() {
                    // nothing held
                }
            });

            //    connection,
            //    Collections.singletonList("PLAN"),
            //    Collections.singletonList(
            //        Collections.<Object>singletonList(plan)));
        } else {
            throw new RuntimeException(
                "Query does not have relational result. Use a DRILLTHROUGH query, or execute using the executeOlapQuery method.");
        }
    }

    private String explainInternal(QueryComponent query) {
        final StringWriter sw = new StringWriter();
        final PrintWriter pw = new PrintWriter(sw);
        query.explain(pw);
        pw.flush();
        return sw.toString();
    }

    private CellSet executeOlapQueryInternal(Query query) {
        // This execution's own cell set: the field belongs to whoever ran last, and a close or a second
        // execution from another thread clears or replaces it while this one is still running, so reading it
        // again after the lock handed back null or the other run's result.
        final CellSetImpl cellSet;
        // Close the previous open CellSet, if there is one.
        synchronized (this) {
            if (openCellSet != null) {
                final CellSetImpl cs = openCellSet;
                openCellSet = null;
                try {
                    cs.close();
                } catch (Exception e) {
                    throw new RuntimeException(
                         "Error while closing previous CellSet", e);
                }
            }

            query.setResultStyle(ResultStyle.LIST);
            //}
            this.query = query;
            cellSet = new CellSetImpl(this);
            openCellSet = cellSet;
        }
        // Release the monitor before executing, to give another thread the
        // opportunity to call cancel.
        try {
            cellSet.execute();
        } catch (QueryCanceledException | org.eclipse.daanse.olap.exceptions.QueryCanceledException e) {
            // both kinds of cancel end as one; the common one fell to the general message
            throw new RuntimeException(
                "Query canceled", e);
        } catch (QueryTimeoutException e) {
            throw new RuntimeException(
                e.getMessage(), e);
        } catch (org.eclipse.daanse.olap.exceptions.QueryTimeoutException e) {
            // The engine throws this one -- the one that names the time that ran out -- and only the
            // other class was caught here, so a query that timed out reported "gave exception while
            // executing query" and the time was gone from the message a client reads.
            throw new RuntimeException(
                e.getMessage(), e);
        } catch (OlapRuntimeException e) {
            throw new RuntimeException(
                "daanse gave exception while executing query: " + e.getMessage(), e);
        }
        return cellSet;
    }

    // the outer messages below name the reason of their cause, which stays attached
    private Query parseQuery(String mdx) {
        try {
            // Create a new ExecutionImpl for parsing (similar to LocusImpl.execute(connection, ...))
            final Statement statement = connection.getInternalStatement();
            final ExecutionImpl execution = new ExecutionImpl(statement,
                ExecuteDurationUtil.executeDurationValue(connection.getContext()));

            return ExecutionContext.where(execution.asContext(), () -> {
                final Query query =
                    (Query) ((ConnectionBase)connection).parseStatement(
                        StatementImpl.this,
                        mdx,
                        context.getFunctionService(),
                        false);
                return query;
            });
        } catch (OlapRuntimeException e) {
            throw new RuntimeException(
                "daanse gave exception while parsing query: " + e.getMessage(), e);
        }
    }

    @Override
    public void close() {
        if (!closed) {
            closed = true;
            context.removeStatement(this);
            if (openCellSet != null) {
                CellSetImpl c = openCellSet;
                openCellSet = null;
                c.close();
            }
        }
    }

    @Override
    public Connection getDaanseConnection() {
        return connection;
    }
}
