/*
 * This software is subject to the terms of the Eclipse Public License v1.0
 * Agreement, available at the following URL:
 * http://www.eclipse.org/legal/epl-v10.html.
 * You must accept the terms of that agreement to use this software.
 *
 * Copyright (C) 2000-2005 Julian Hyde
 * Copyright (C) 2005-2017 Hitachi Vantara and others
 * All Rights Reserved.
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
 */


package org.eclipse.daanse.olap.common;

import java.util.List;

import org.eclipse.daanse.olap.api.Parameter;
import org.eclipse.daanse.olap.api.calc.Calc;
import org.eclipse.daanse.olap.api.calc.compiler.CompilableParameter;
import org.eclipse.daanse.olap.api.calc.compiler.ExpressionCompiler;
import org.eclipse.daanse.olap.api.calc.compiler.ParameterSlot;
import org.eclipse.daanse.olap.api.calc.tuple.TupleList;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.evaluator.Evaluator;
import org.eclipse.daanse.olap.api.exception.OlapRuntimeException;
import org.eclipse.daanse.olap.api.query.component.Expression;
import org.eclipse.daanse.olap.api.query.component.Literal;
import org.eclipse.daanse.olap.api.query.component.MemberExpression;
import org.eclipse.daanse.olap.api.type.BooleanType;
import org.eclipse.daanse.olap.api.type.DateTimeType;
import org.eclipse.daanse.olap.api.type.MemberType;
import org.eclipse.daanse.olap.api.type.NumericType;
import org.eclipse.daanse.olap.api.type.SetType;
import org.eclipse.daanse.olap.api.type.StringType;
import org.eclipse.daanse.olap.api.type.Type;
import org.eclipse.daanse.olap.calc.base.nested.AbstractNestedUnknownCalc;
import org.eclipse.daanse.olap.calc.base.type.tuplebase.AbstractNestedTupleListCalc;
import org.eclipse.daanse.olap.calc.base.type.tuplebase.TupleCollections;
import org.eclipse.daanse.olap.query.NamesFromText;

/**
 * Implementation of {@link Parameter}.
 *
 * @author jhyde
 * @since Jul 22, 2006
 */
public class ParameterImpl
    implements Parameter, CompilableParameter {

    private final String name;
    private String description;
    private Expression defaultExp;
    private Type type;
    private ParameterSlot slot = new ParameterSlot() {
        Object value;
        boolean assigned;

        @Override
		public Object getCachedDefaultValue() {
            throw new UnsupportedOperationException();
        }

        @Override
		public Calc getDefaultValueCalc() {
            throw new UnsupportedOperationException();
        }

        @Override
		public int getIndex() {
            throw new UnsupportedOperationException();
        }

        @Override
		public Parameter getParameter() {
            return ParameterImpl.this;
        }

        @Override
		public Object getParameterValue() {
            return value;
        }

        @Override
		public boolean isParameterSet() {
            return assigned;
        }

        @Override
		public void unsetParameterValue() {
            this.assigned = false;
            this.value = null;
        }

        @Override
		public void setCachedDefaultValue(Object value) {
            throw new UnsupportedOperationException();
        }

        @Override
		public void setParameterValue(Object value, boolean assigned) {
            this.assigned = true;
            this.value = value;

            // make sure caller called convert first
            assert !(value instanceof List && !(value instanceof TupleList));
            assert !(value instanceof MemberExpression);
            assert !(value instanceof Literal);
        }
    };

    public ParameterImpl(
        String name,
        Expression defaultExp,
        String description,
        Type type
    ) {
        this.name = name;
        this.defaultExp = defaultExp;
        this.description = description;
        this.type = type;
        assert defaultExp != null;
        assert type instanceof StringType
            || type instanceof NumericType
            || type instanceof MemberType;
    }

    @Override
	public Scope getScope() {
        return Scope.Statement;
    }

    @Override
	public Type getType() {
        return type;
    }

    @Override
	public Expression getDefaultExp() {
        return defaultExp;
    }

    @Override
	public String getName() {
        return name;
    }

    @Override
	public Object getValue() {
        if (slot == null) {
            // query has not been resolved yet, so it's not possible for the
            // parameter to have a value
            return null;
        } else {
            final Object value = slot.getParameterValue();
            return convertBack(value);
        }
    }

    @Override
	public void setValue(Object value) {
        slot.setParameterValue(convert(numberFor(value)), true);
    }

    /**
     * A number parameter takes numbers of any kind, a text that is a number, and null; anything else is
     * refused with the parameter's name and type instead of failing on a cell later.
     */
    private Object numberFor(Object value) {
        if (getType() instanceof MemberType && value != null
                && !(value instanceof Member || value instanceof String
                        || value instanceof MemberExpression)) {
            // a member parameter takes a member, its unique name or null; a number names no member
            throw new IllegalArgumentException("Parameter '" + getName() + "' takes a member of "
                    + getType() + " and does not take '" + value + "' (" + value.getClass().getSimpleName() + ")");
        }
        if (!(getType() instanceof NumericType) || value == null
                || value instanceof Number) {
            return value;
        }
        if (value instanceof String text) {
            try {
                return Double.valueOf(text.trim());
            } catch (NumberFormatException e) {
                // refused below
            }
        }
        throw new IllegalArgumentException("Parameter '" + getName() + "' is of type NUMERIC and does not take '"
                + value + "' (" + value.getClass().getSimpleName() + ")");
    }

    @Override
	public boolean isSet() {
        return slot != null
            && slot.isParameterSet();
    }

    @Override
	public void unsetValue() {
        slot.unsetParameterValue();
    }

    @Override
	public String getDescription() {
        return description;
    }

    // For the purposes of type inference and expression substitution, a
    // parameter is atomic; therefore, we ignore the child member, if any.
    public Object[] getChildren() {
        return null;
    }

    /**
     * Returns whether this parameter is equal to another, based upon name,
     * type and value
     */
    @Override
	public boolean equals(Object other) {
        if (!(other instanceof ParameterImpl that)) {
            return false;
        }
        return that.getName().equals(this.getName())
            && that.defaultExp.equals(this.defaultExp);
    }

    @Override
	public int hashCode() {
        return Util.hash(getName().hashCode(), defaultExp.hashCode());
    }

    /**
     * Returns whether the parameter can be modified.
     */
    @Override
	public boolean isModifiable() {
        return true;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public void setType(Type type) {
        // a parameter holds a value of a scalar type or a member, or a set of members
        assert type instanceof StringType
            || type instanceof NumericType
            || type instanceof BooleanType
            || type instanceof DateTimeType
            || type instanceof MemberType
            || (type instanceof SetType st
            && ((SetType) type).getElementType() instanceof MemberType)
            : type;
        this.type = type;
    }

    public void setDefaultExp(Expression defaultExp) {
        assert defaultExp != null;
        this.defaultExp = defaultExp;
    }

    @Override
	public Calc compile(ExpressionCompiler compiler) {
        final ParameterSlot slot = compiler.registerParameter(this);
        if (this.slot != null) {
            // save previous value
            if (this.slot.isParameterSet()) {
                slot.setParameterValue(
                    this.slot.getParameterValue(),
                    true);
            }
        }
        this.slot = slot;
        if (type instanceof SetType) {
            return new MemberListParameterCalc(slot);
        } else {
            return new ParameterCalc(slot);
        }
    }

    protected Object convert(Object value) {
        // Convert from old-style tuple list (list of member or member[])
        // to new-style list (TupleList).
        if (value instanceof List list && !(value instanceof TupleList)) {
            return TupleCollections.asTupleList(list);
        }
        if (value instanceof MemberExpression memberExpr) {
            return memberExpr.getMember();
        }
        if (value instanceof Literal literal) {
            return literal.getValue();
        }
        return value;
    }

    public static Object convertBack(Object value) {
        if (value instanceof TupleList tupleList) {
            if (tupleList.getArity() == 1) {
                return tupleList.slice(0);
            } else {
                return TupleCollections.asMemberArrayList(tupleList);
            }
        }
        return value;
    }

    /**
     * Compiled expression which yields the value of a scalar, member, level,
     * hierarchy or dimension parameter.
     *
     * It uses a slot which has a unique id within the execution environment.
     *
     * @see MemberListParameterCalc
     */
    private static class ParameterCalc
        extends AbstractNestedUnknownCalc {

        private final ParameterSlot slot;

        /**
         * Creates a ParameterCalc.
         *
         * @param slot Slot
         */
        public ParameterCalc(ParameterSlot slot) {
            super(slot.getParameter().getType(), new Calc[0]);
            this.slot = slot;
        }

        @Override
		public Object evaluateInternal(Evaluator evaluator) {
            Object value = evaluator.getParameterValue(slot);
            if (!slot.isParameterSet()) {
                // save value if not set (setting the default value)
                slot.setParameterValue(value, false);
            }
            if (value instanceof String text
                    && getType() instanceof MemberType memberType) {
                return memberOf(evaluator, text, memberType, slot.getParameter().getName());
            }
            return value;
        }
    }

    /**
     * The member a text names, given to a member parameter from outside: read by the catalog of the query, refused when
     * the cube has no such member, when the member is of another hierarchy or another level than the parameter's type.
     */
    private static Member memberOf(Evaluator evaluator, String text,
            MemberType type, String parameter) {
        Member member =
                NamesFromText.parseMember(evaluator, text, type.getHierarchy());
        if (type.getHierarchy() != null && !type.getHierarchy().equals(member.getHierarchy())
                || type.getLevel() != null && !type.getLevel().equals(member.getLevel())) {
            throw new OlapRuntimeException("Parameter '" + parameter + "' takes a member of "
                    + (type.getLevel() != null ? type.getLevel().getUniqueName() : type.getHierarchy().getUniqueName())
                    + ", not " + member.getUniqueName());
        }
        return member;
    }

    /**
     * Compiled expression which yields the value of parameter whose type is
     * a list of members.
     *
     * It uses a slot which has a unique id within the execution environment.
     *
     * @see ParameterCalc
     */
    private static class MemberListParameterCalc
        extends AbstractNestedTupleListCalc {

        private final ParameterSlot slot;

        /**
         * Creates a MemberListParameterCalc.
         *
         * @param slot Slot
         */
        public MemberListParameterCalc(ParameterSlot slot) {
			super( slot.getParameter().getType(), new Calc[0]);
            this.slot = slot;
        }

        @Override
        public TupleList evaluateInternal(Evaluator evaluator) {
            Object given = evaluator.getParameterValue(slot);
            if (given instanceof String text) {
                // a set written as text, with or without its braces, read as StrToSet reads it
                String set = text.strip().startsWith("{") ? text : "{" + text + "}";
                Type element = ((SetType) getType()).getElementType();
                return TupleCollections.asTupleList(NamesFromText.parseMemberList(evaluator,
                        set, element == null ? null : element.getHierarchy()));
            }
            TupleList value = (TupleList) given;
            if (!slot.isParameterSet()) {
                // save value if not set (setting the default value)
                slot.setParameterValue(value, false);
            }
            return value;
        }
    }
}
