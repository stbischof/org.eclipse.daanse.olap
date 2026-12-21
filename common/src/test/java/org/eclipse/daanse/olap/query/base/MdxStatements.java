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
package org.eclipse.daanse.olap.query.base;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import org.eclipse.daanse.mdx.model.api.DrillthroughStatement;
import org.eclipse.daanse.mdx.model.api.ExplainStatement;
import org.eclipse.daanse.mdx.model.api.MdxStatement;
import org.eclipse.daanse.mdx.model.api.RefreshStatement;
import org.eclipse.daanse.mdx.model.api.ReturnItem;
import org.eclipse.daanse.mdx.model.api.SelectStatement;
import org.eclipse.daanse.mdx.model.api.TransactionKind;
import org.eclipse.daanse.mdx.model.api.TransactionStatement;
import org.eclipse.daanse.mdx.model.api.UpdateStatement;
import org.eclipse.daanse.mdx.model.api.expression.CallExpression;
import org.eclipse.daanse.mdx.model.api.expression.CompoundId;
import org.eclipse.daanse.mdx.model.api.expression.KeyObjectIdentifier;
import org.eclipse.daanse.mdx.model.api.expression.MdxExpression;
import org.eclipse.daanse.mdx.model.api.expression.NameObjectIdentifier;
import org.eclipse.daanse.mdx.model.api.expression.NullLiteral;
import org.eclipse.daanse.mdx.model.api.expression.NumericLiteral;
import org.eclipse.daanse.mdx.model.api.expression.ObjectIdentifier;
import org.eclipse.daanse.mdx.model.api.expression.StringLiteral;
import org.eclipse.daanse.mdx.model.api.expression.SymbolLiteral;
import org.eclipse.daanse.mdx.model.api.expression.operation.OperationAtom;
import org.eclipse.daanse.mdx.model.api.select.Allocation;
import org.eclipse.daanse.mdx.model.api.select.Axis;
import org.eclipse.daanse.mdx.model.api.select.CreateMemberBodyClause;
import org.eclipse.daanse.mdx.model.api.select.CreateSetBodyClause;
import org.eclipse.daanse.mdx.model.api.select.MemberPropertyDefinition;
import org.eclipse.daanse.mdx.model.api.select.SelectCellPropertyListClause;
import org.eclipse.daanse.mdx.model.api.select.SelectCubeClause;
import org.eclipse.daanse.mdx.model.api.select.SelectCubeClauseName;
import org.eclipse.daanse.mdx.model.api.select.SelectDimensionPropertyListClause;
import org.eclipse.daanse.mdx.model.api.select.SelectQueryAsteriskClause;
import org.eclipse.daanse.mdx.model.api.select.SelectQueryAxesClause;
import org.eclipse.daanse.mdx.model.api.select.SelectQueryAxisClause;
import org.eclipse.daanse.mdx.model.api.select.SelectQueryClause;
import org.eclipse.daanse.mdx.model.api.select.SelectQueryEmptyClause;
import org.eclipse.daanse.mdx.model.api.select.SelectSlicerAxisClause;
import org.eclipse.daanse.mdx.model.api.select.SelectWithClause;
import org.eclipse.daanse.mdx.model.api.select.UpdateClause;

/**
 * Statements of the MDX model written down by hand, the way a parser hands them over, for example
 * {@code new AxisClause(false, id("Measures", "Amount"), ordinal(0), null)}.
 */
public final class MdxStatements {

    private MdxStatements() {
    }

    public record Name(String name, ObjectIdentifier.Quoting quoting) implements NameObjectIdentifier {
    }

    public record Key(List<? extends NameObjectIdentifier> nameObjectIdentifiers) implements KeyObjectIdentifier {

        @Override
        public ObjectIdentifier.Quoting quoting() {
            return ObjectIdentifier.Quoting.KEY;
        }
    }

    public record Compound(List<? extends ObjectIdentifier> objectIdentifiers) implements CompoundId {
    }

    public record Call(OperationAtom operationAtom, List<? extends MdxExpression> expressions)
            implements CallExpression {
    }

    public record Text(String value) implements StringLiteral {
    }

    public record Num(BigDecimal value) implements NumericLiteral {
    }

    public record Symbol(String value) implements SymbolLiteral {
    }

    public record Nothing() implements NullLiteral {
    }

    public record AxisRef(int ordinal, boolean named, String name) implements Axis {
    }

    public record AxisClause(boolean nonEmpty, MdxExpression expression, Axis axis,
            SelectDimensionPropertyListClause selectDimensionPropertyListClause) implements SelectQueryAxisClause {
    }

    public record Axes(List<? extends SelectQueryAxisClause> selectQueryAxisClauses)
            implements SelectQueryAxesClause {
    }

    public record Asterisk() implements SelectQueryAsteriskClause {
    }

    public record NoAxes() implements SelectQueryEmptyClause {
    }

    public record CubeName(NameObjectIdentifier cubeName) implements SelectCubeClauseName {
    }

    public record Slicer(MdxExpression expression) implements SelectSlicerAxisClause {
    }

    public record CellProperties(List<String> properties, boolean cell) implements SelectCellPropertyListClause {
    }

    public record DimensionProperties(List<? extends CompoundId> properties)
            implements SelectDimensionPropertyListClause {
    }

    public record MemberProperty(ObjectIdentifier objectIdentifier, MdxExpression expression)
            implements MemberPropertyDefinition {
    }

    public record MemberBody(CompoundId compoundId, MdxExpression expression,
            List<? extends MemberPropertyDefinition> memberPropertyDefinitions) implements CreateMemberBodyClause {
    }

    public record SetBody(CompoundId compoundId, MdxExpression expression) implements CreateSetBodyClause {
    }

    public record Select(List<? extends SelectWithClause> selectWithClauses, SelectQueryClause selectQueryClause,
            SelectCubeClause selectCubeClause, Optional<SelectSlicerAxisClause> selectSlicerAxisClause,
            Optional<SelectCellPropertyListClause> selectCellPropertyListClause) implements SelectStatement {
    }

    public record Refresh(NameObjectIdentifier cubeName) implements RefreshStatement {
    }

    public record Explain(MdxStatement mdxStatement) implements ExplainStatement {
    }

    public record Return(CompoundId compoundId) implements ReturnItem {
    }

    public record Drillthrough(Optional<Integer> maxRows, Optional<Integer> firstRowSet,
            SelectStatement selectStatement, List<? extends ReturnItem> returnItems)
            implements DrillthroughStatement {
    }

    public record Transaction(TransactionKind kind) implements TransactionStatement {
    }

    public record SetValue(MdxExpression tupleExp, MdxExpression valueExp, Allocation allocation,
            Optional<MdxExpression> weight) implements UpdateClause {
    }

    public record Update(NameObjectIdentifier cubeName, List<? extends UpdateClause> updateClauses)
            implements UpdateStatement {
    }

    /** A name in brackets, the way {@code [Measures]} is written. */
    public static Name quoted(String name) {
        return new Name(name, ObjectIdentifier.Quoting.QUOTED);
    }

    /** A name without brackets. */
    public static Name bare(String name) {
        return new Name(name, ObjectIdentifier.Quoting.UNQUOTED);
    }

    /** An identifier of bracketed parts, the way {@code [Measures].[Amount]} is written. */
    public static Compound id(String... parts) {
        return new Compound(List.of(parts).stream().map(MdxStatements::quoted).toList());
    }

    /** An axis by its number, the way {@code ON 0} is written. */
    public static AxisRef ordinal(int ordinal) {
        return new AxisRef(ordinal, false, "");
    }

    /** A number, the way {@code 42} is written. */
    public static Num number(long value) {
        return new Num(BigDecimal.valueOf(value));
    }
}
