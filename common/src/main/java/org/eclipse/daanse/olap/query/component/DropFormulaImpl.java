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
import java.util.List;

import org.eclipse.daanse.olap.api.connection.SessionFormulas;
import org.eclipse.daanse.olap.api.query.component.DropFormula;

/** A DROP MEMBER or DROP SET statement as the engine runs it. */
public record DropFormulaImpl(SessionFormulas.Kind getKind, List<DropFormula.Name> getNames)
        implements DropFormula {

    public DropFormulaImpl {
        getNames = List.copyOf(getNames);
    }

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
