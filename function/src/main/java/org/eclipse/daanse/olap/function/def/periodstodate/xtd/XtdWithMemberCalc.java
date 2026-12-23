/*
* Copyright (c) 2024 Contributors to the Eclipse Foundation.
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
package org.eclipse.daanse.olap.function.def.periodstodate.xtd;

import org.eclipse.daanse.olap.api.calc.Calc;
import org.eclipse.daanse.olap.api.calc.MemberCalc;
import org.eclipse.daanse.olap.api.calc.tuple.TupleList;
import org.eclipse.daanse.olap.api.element.Level;
import org.eclipse.daanse.olap.api.element.LevelType;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.evaluator.Evaluator;
import org.eclipse.daanse.olap.api.type.Type;
import org.eclipse.daanse.olap.calc.base.type.tuplebase.AbstractNestedTupleListCalc;
import org.eclipse.daanse.olap.calc.base.type.tuplebase.UnaryTupleList;
import org.eclipse.daanse.olap.fun.DaanseEvaluationException;
import org.eclipse.daanse.olap.fun.MemberNavigation;

class XtdWithMemberCalc extends AbstractNestedTupleListCalc {

	private static final String TIMING_NAME = XtdWithMemberCalc.class.getSimpleName();
	private final Level level;
	private final LevelType levelType;
	private final String functionName;

	public XtdWithMemberCalc(Type type, MemberCalc memberCalc, Level level,
			LevelType levelType, String functionName) {
		super(type, new Calc[] { memberCalc });
		this.level = level;
		this.levelType = levelType;
		this.functionName = functionName;
	}

	/**
	 * The compiled level, or, for a member of another hierarchy (known only at run time), that hierarchy's; null when
	 * the member's hierarchy has no level of the period.
	 */
	private Level levelFor(Member member) {
		if (level != null && (member.isNull() || member.getHierarchy() == level.getHierarchy())) {
			return level;
		}
		for (Level candidate : member.getHierarchy().getLevels()) {
			if (candidate.getLevelType() == levelType) {
				return candidate;
			}
		}
		return level;   // null, or no such level there: periodsToDate finds no ancestor and answers nothing
	}

	@Override
	public TupleList evaluateInternal(Evaluator evaluator) {
		evaluator.getTiming().markStart(XtdWithMemberCalc.TIMING_NAME);
		try {
			MemberCalc memberCalc = getChildCalc(0, MemberCalc.class);
			Member member = memberCalc.evaluate(evaluator);
			Level period = levelFor(member);
			if (period == null) {
				// the cell asking is an error, as in Analysis Services; the query and its other cells answer
				throw new DaanseEvaluationException(XtdFunDef.noPeriodLevel(levelType, functionName,
						member.getHierarchy()));
			}
			return new UnaryTupleList(MemberNavigation.periodsToDate(evaluator, period, member));
		} finally {
			evaluator.getTiming().markEnd(XtdWithMemberCalc.TIMING_NAME);
		}
	}
}