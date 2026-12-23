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
import java.io.StringWriter;

import org.eclipse.daanse.olap.api.query.component.DrillThrough;
import org.eclipse.daanse.olap.api.query.component.Explain;
import org.eclipse.daanse.olap.api.query.component.Query;
import org.eclipse.daanse.olap.api.query.component.QueryComponent;
import org.eclipse.daanse.olap.common.AbstractQueryPart;

/**
 * Explain statement.
 *
 * @author jhyde
 */
public class ExplainImpl extends AbstractQueryPart implements Explain {
    private final QueryComponent query;

    /**
     * Creates an Explain statement.
     *
     * @param query Query (SELECT or DRILLTHROUGH)
     */
    public ExplainImpl(
        QueryComponent query)
    {
        if (query == null) {
            throw new IllegalArgumentException("EXPLAIN PLAN FOR needs a statement");
        }
        if (!(query instanceof Query) && !(query instanceof DrillThrough)) {
            // A refusal, not an assertion: without -ea an assert lets the statement pass.
            throw new IllegalArgumentException(
                "EXPLAIN PLAN FOR takes a SELECT or a DRILLTHROUGH statement, not: " + unparsed(query));
        }
        this.query = query;
    }

    private static String unparsed(QueryComponent component) {
        final StringWriter text = new StringWriter();
        try (PrintWriter writer = new PrintWriter(text)) {
            component.unparse(writer);
        }
        return text.toString();
    }

    @Override
    public void unparse(PrintWriter pw) {
        pw.print("EXPLAIN PLAN FOR ");
        query.unparse(pw);
    }

    @Override
    public Object[] getChildren() {
        return new Object[] {query};
    }

    public QueryComponent getQuery() {
        return query;
    }
}
