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
 *   SmartCity Jena - initial
 *   Stefan Bischof (bipolis.org) - initial
 */
package org.eclipse.daanse.olap.function.def.nativizeset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;

import org.eclipse.daanse.olap.api.calc.compiler.ExpressionCompiler;
import org.eclipse.daanse.olap.api.element.Level;
import org.eclipse.daanse.olap.api.element.NamedSet;
import org.eclipse.daanse.olap.api.query.component.Expression;
import org.eclipse.daanse.olap.api.query.component.NamedSetExpression;
import org.eclipse.daanse.olap.api.query.component.Query;
import org.junit.jupiter.api.Test;

/**
 * The placeholder set NativizeSet makes for a level is read back as that level's members, also when a name
 * holds an underscore, which the made-up name cannot tell apart from a dot.
 */
class TransformFromFormulasVisitorTest {

    private final List<String> parsed = new ArrayList<>();

    private Query query() {
        Query query = mock(Query.class, RETURNS_DEEP_STUBS);
        when(query.getConnection().parseExpression(any())).thenAnswer(invocation -> {
            parsed.add(invocation.getArgument(0));
            return mock(Expression.class);
        });
        return query;
    }

    private static ExpressionCompiler compiler() {
        ExpressionCompiler compiler = mock(ExpressionCompiler.class, RETURNS_DEEP_STUBS);
        when(compiler.getValidator().validate(any(Expression.class), anyBoolean()))
                .thenAnswer(invocation -> invocation.getArgument(0));
        return compiler;
    }

    private static Level orderLine() {
        Level level = mock(Level.class);
        when(level.getUniqueName()).thenReturn("[Dim].[Hier].[Order_Line]");
        return level;
    }

    private static NamedSetExpression placeholderFor(Level level) {
        String name = NativizeSetFunDef.setName(level);
        NamedSet set = mock(NamedSet.class);
        when(set.getName()).thenReturn(name);
        NamedSetExpression expression = mock(NamedSetExpression.class);
        when(expression.getNamedSet()).thenReturn(set);
        return expression;
    }

    @Test
    void theLevelOfThePlaceholderIsFoundByItsNameUnderscoreAndAll() {
        Level level = orderLine();
        NamedSetExpression placeholder = placeholderFor(level);

        new TransformFromFormulasVisitor(query(), compiler(), List.of(level)).visitNamedSetExpression(placeholder);

        assertThat(parsed).containsExactly("[Dim].[Hier].[Order_Line].members");
    }

    @Test
    void withoutTheLevelsTheNameIsReadBackAsBeforeAndLosesTheUnderscore() {
        NamedSetExpression placeholder = placeholderFor(orderLine());

        new TransformFromFormulasVisitor(query(), compiler()).visitNamedSetExpression(placeholder);

        assertThat(parsed).containsExactly("[Dim].[Hier].[Order].[Line].members");
    }
}
