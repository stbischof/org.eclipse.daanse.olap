/*
 * Copyright (c) 2022 Contributors to the Eclipse Foundation.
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
package org.eclipse.daanse.olap.query.component;

import java.io.PrintWriter;

import org.eclipse.daanse.olap.api.DataType;
import org.eclipse.daanse.olap.api.calc.Calc;
import org.eclipse.daanse.olap.api.calc.compiler.ExpressionCompiler;
import org.eclipse.daanse.olap.api.query.component.StringLiteral;
import org.eclipse.daanse.olap.api.query.component.visit.QueryComponentVisitor;
import org.eclipse.daanse.olap.api.type.StringType;
import org.eclipse.daanse.olap.api.type.Type;
import org.eclipse.daanse.olap.calc.base.constant.ConstantStringCalc;
import org.eclipse.daanse.olap.common.Util;

public class StringLiteralImpl extends AbstractLiteralImpl<String> implements StringLiteral {
    public static final StringLiteralImpl EMPTY_STRING_LITERAL = new StringLiteralImpl("");
    private static final StringType TYPE=StringType.INSTANCE;
	protected StringLiteralImpl(String text) {
		super(text);
	}

	public static StringLiteralImpl create(String text) {
		if (text == null) {
			// Turned down at the door: a literal without a text fails at its first unparse.
			throw new IllegalArgumentException("a string literal needs a text");
		}
		return ("".equals(text)) ? EMPTY_STRING_LITERAL : new StringLiteralImpl(text);
	}

	@Override
	public Object accept(QueryComponentVisitor visitor) {
		return visitor.visitLiteral(this);
	}

	@Override
	public DataType getCategory() {
		return DataType.STRING;
	}

	@Override
	public Type getType() {
		return TYPE;
	}

	@Override
	public void unparse(PrintWriter pw) {
		pw.print(Util.quoteForMdx(getValue()));
	}

	@Override
	public Calc<String> accept(ExpressionCompiler compiler) {
		return new ConstantStringCalc(TYPE, getValue());
	}

}
