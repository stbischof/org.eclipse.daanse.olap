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
package org.eclipse.daanse.olap.action;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.eclipse.daanse.olap.api.calc.Calc;
import org.eclipse.daanse.olap.api.calc.ResultStyle;
import org.eclipse.daanse.olap.api.connection.Connection;
import org.eclipse.daanse.olap.api.element.Cube;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.execution.ExecutionContext;
import org.eclipse.daanse.olap.api.execution.Statement;
import org.eclipse.daanse.olap.api.query.Validator;
import org.eclipse.daanse.olap.api.query.component.Expression;
import org.eclipse.daanse.olap.api.query.component.Query;
import org.eclipse.daanse.olap.api.result.Result;
import org.eclipse.daanse.olap.common.ExecuteDurationUtil;
import org.eclipse.daanse.olap.evaluator.EvaluatorImpl;
import org.eclipse.daanse.olap.execution.ExecutionImpl;
import org.eclipse.daanse.olap.result.ResultImpl;

/**
 * The MDX of an action -- its condition, an MDX caption, its content -- computed at a coordinate. The expressions are
 * compiled once for the coordinate and evaluated on an evaluator whose context is the coordinate's members: the
 * measure of a cell included, the default measure for a member, a level or the cube.
 *
 * <p>Not through a query with the expressions as calculated members and the coordinate in the slicer, as before: a
 * member of [Measures] cannot stand in the slicer beside formulas that are measures themselves, so no action could be
 * offered on a measure or computed on a cell, whose coordinate carries its measure (SSAS offers both). The evaluation
 * loads what it reads as a query does, through {@link ResultImpl#evaluateExp}, and like a query inside an execution of
 * the statement: a relational source reads its cells only within one.
 */
public final class ActionEvaluation {

    private ActionEvaluation() {
    }

    /**
     * The values of the expressions at the coordinate, in their order; nothing when one of them cannot be parsed,
     * resolved or computed, or is an error -- an action that cannot be computed is not offered.
     */
    public static Optional<List<Object>> at(Connection connection, Cube cube, List<Member> coordinate,
            List<String> expressions) {
        if (expressions.isEmpty()) {
            return Optional.of(List.of());
        }
        Query query = connection.parseQuery("SELECT FROM " + cube.getUniqueName());
        Result result;
        try {
            result = connection.execute(query);
        } catch (RuntimeException notExecuted) {
            return Optional.empty();
        }
        try {
            if (!(result instanceof ResultImpl computed) || !(computed.getRootEvaluator() instanceof EvaluatorImpl root)) {
                return Optional.empty();
            }
            Statement statement = query.getStatement();
            ExecutionImpl execution = new ExecutionImpl(statement, ExecuteDurationUtil.budgetOf(statement));
            return ExecutionContext.where(execution.asContext(), () -> {
                statement.start(execution);
                try {
                    return evaluate(connection, query, computed, root, coordinate, expressions);
                } finally {
                    statement.end(execution);
                }
            });
        } catch (RuntimeException notComputed) {
            return Optional.empty();
        } finally {
            result.close();
        }
    }

    private static Optional<List<Object>> evaluate(Connection connection, Query query, ResultImpl computed,
            EvaluatorImpl root, List<Member> coordinate, List<String> expressions) {
        EvaluatorImpl at = root.push();
        for (Member member : coordinate) {
            at.setContext(member);
        }
        Validator validator = query.createValidator();
        List<Object> values = new ArrayList<>(expressions.size());
        for (String mdx : expressions) {
            Expression resolved = validator.validate(connection.parseExpression(mdx), true);
            Calc<?> calc = query.compileExpression(resolved, true, ResultStyle.VALUE);
            Object value = computed.evaluateExp(calc, at, null);
            if (value instanceof Throwable) {
                return Optional.empty();
            }
            values.add(value);
        }
        return Optional.of(values);
    }

    /** Whether a condition's value holds: a number other than zero, or true. */
    public static boolean holds(Object value) {
        return value instanceof Number number ? number.doubleValue() != 0 : Boolean.TRUE.equals(value);
    }

    /** A computed value as text: nothing for an empty one. */
    public static String text(Object value) {
        return value == null ? "" : value.toString();
    }
}
