/*
 * This software is subject to the terms of the Eclipse Public License v1.0
 * Agreement, available at the following URL:
 * http://www.eclipse.org/legal/epl-v10.html.
 * You must accept the terms of that agreement to use this software.
 *
 * Copyright (c) 2002-2017 Hitachi Vantara..  All rights reserved.
 * 
 * ---- All changes after Fork in 2023 ------------------------
 * 
 * Project: Eclipse daanse
 * 
 * Copyright (c) 2023 Contributors to the Eclipse Foundation.
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 *
 * Contributors after Fork in 2023:
 *   SmartCity Jena - initial
 *   Stefan Bischof (bipolis.org) - initial
 */

package org.eclipse.daanse.olap.query.component;

import java.io.PrintWriter;
import java.util.ArrayList;
import java.util.List;

import org.eclipse.daanse.olap.api.DataType;
import org.eclipse.daanse.olap.api.catalog.CatalogReader;
import org.eclipse.daanse.olap.api.element.OlapElement;
import org.eclipse.daanse.olap.api.query.component.DrillThrough;
import org.eclipse.daanse.olap.api.query.component.Expression;
import org.eclipse.daanse.olap.api.query.component.Query;
import org.eclipse.daanse.olap.common.AbstractQueryPart;
import org.eclipse.daanse.olap.common.Util;

/**
 * Drill through statement.
 *
 * @author jhyde
 */
public class DrillThroughImpl extends AbstractQueryPart implements DrillThrough {
    private final Query query;
    private final int maxRowCount;
    private final int firstRowOrdinal;
    private final List<OlapElement> returnList;

    /**
     * Creates a DrillThrough.
     *
     * @param query Query
     * @param maxRowCount Maximum number of rows to return, or -1
     * @param firstRowOrdinal Ordinal of first row to return, or -1
     * @param returnList List of columns to return
     */
    public DrillThroughImpl(
        Query query,
        int maxRowCount,
        int firstRowOrdinal,
        List<Expression> returnList)
    {
        this.query = query;
        this.maxRowCount = maxRowCount;
        this.firstRowOrdinal = firstRowOrdinal;
        this.returnList = List.copyOf(
            resolveReturnList(returnList));
    }



    @Override
    public void unparse(PrintWriter pw) {
        pw.print("DRILLTHROUGH");
        // No limit and no start are what a statement that names neither means, so neither is written: the
        // text has to read back as the same statement, and a limit of none is how that is said.
        if (maxRowCount > 0) {
            pw.print(" MAXROWS ");
            pw.print(maxRowCount);
        }
        if (firstRowOrdinal > 0) {
            pw.print(" FIRSTROWSET ");
            pw.print(firstRowOrdinal);
        }
        pw.print(" ");
        query.unparse(pw);
        // The fields are elements of the catalog, not expressions over it; they are written by the names
        // they are known under. Naming no field writes no RETURN at all, because an empty one reads back
        // as nothing.
        if (returnList != null && !returnList.isEmpty()) {
            pw.print(" RETURN ");
            for (int i = 0; i < returnList.size(); i++) {
                if (i > 0) {
                    pw.print(", ");
                }
                pw.print(returnList.get(i).getUniqueName());
            }
        }
    }

    @Override
    public Object[] getChildren() {
        return new Object[] {maxRowCount, firstRowOrdinal, query, returnList};
    }

    public Query getQuery() {
        return query;
    }

    public int getMaxRowCount() {
        return maxRowCount;
    }

    public int getFirstRowOrdinal() {
        return firstRowOrdinal;
    }

    public List<OlapElement> getReturnList() {
        return returnList;
    }


    private List<OlapElement> resolveReturnList(List<Expression> returnList) {
        if (returnList == null) {
            return List.of();
        }
        List<OlapElement> returnClauseElements = new ArrayList<>();
        CatalogReader reader = query.getCatalogReader(true);
        for (Expression exp : returnList) {
            final OlapElement olapElement =
                reader.lookupCompound(
                    query.getCube(),
                    Util.parseIdentifier(exp.toString()),
                    true,
                    DataType.UNKNOWN);
            if (olapElement instanceof OlapElement) {
                returnClauseElements.add(olapElement);
            }
        }
        return returnClauseElements;
    }


}
