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

import java.util.List;

import org.eclipse.daanse.olap.api.access.HierarchyAccess;
import org.eclipse.daanse.olap.api.calc.Calc;
import org.eclipse.daanse.olap.api.query.component.Expression;
import org.eclipse.daanse.olap.evaluator.EvaluatorRoot;

/**
 * A member above a subselect's members: its cells are the total of the members the subselect keeps below it,
 * the visual totals of a subselect. The expression comes from the result, which knows the subselect; this
 * member only carries it. Public: the result of a relational art makes it as well.
 */
public class RuntimeSubcubeRollupMember extends RuntimeLimitedMember {

    private final Expression exp;

    public RuntimeSubcubeRollupMember(RuntimeMember source, Expression exp, HierarchyAccess access) {
        super(source, access, List::of);
        this.exp = exp;
    }

    @Override
    public Expression getExpression() {
        return exp;
    }

    @Override
    public Calc getCompiledExpression(EvaluatorRoot root) {
        return root.getCompiled(exp, true, null);
    }
}
