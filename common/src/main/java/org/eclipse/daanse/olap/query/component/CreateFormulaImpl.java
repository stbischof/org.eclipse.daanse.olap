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
 *   Stefan Bischof (bipolis.org) - initial
 */
package org.eclipse.daanse.olap.query.component;

import java.io.PrintWriter;

import org.eclipse.daanse.mdx.model.api.select.SelectWithClause;
import org.eclipse.daanse.olap.api.query.component.CreateFormula;

/** A CREATE MEMBER or CREATE SET statement as the engine runs it. */
public record CreateFormulaImpl(String getCubeName, SelectWithClause getBody, boolean isHidden, boolean isDynamic)
        implements CreateFormula {

    @Override
    public Object[] getChildren() {
        return new Object[0];
    }

    @Override
    public void unparse(PrintWriter pw) {
        pw.print(toString());
    }

    @Override
    public void explain(PrintWriter pw) {
        pw.print(toString());
    }
}
