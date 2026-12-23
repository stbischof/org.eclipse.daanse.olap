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

import java.util.List;

import org.eclipse.daanse.olap.api.calc.Calc;
import org.eclipse.daanse.olap.api.calc.tuple.TupleList;
import org.eclipse.daanse.olap.api.element.DimensionType;
import org.eclipse.daanse.olap.api.element.Hierarchy;
import org.eclipse.daanse.olap.api.element.Level;
import org.eclipse.daanse.olap.api.evaluator.Evaluator;
import org.eclipse.daanse.olap.api.type.Type;
import org.eclipse.daanse.olap.calc.base.type.tuplebase.AbstractNestedTupleListCalc;
import org.eclipse.daanse.olap.calc.base.type.tuplebase.UnaryTupleList;
import org.eclipse.daanse.olap.fun.MemberNavigation;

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
public class XtdWithoutMemberCalc extends AbstractNestedTupleListCalc {
	private static final String TIMING_NAME = XtdWithoutMemberCalc.class.getSimpleName();

	private final List<Level> levels;

	/** One level per time hierarchy that has the period level, the cube's first time hierarchy first. */
	public XtdWithoutMemberCalc(Type type, List<Level> levels) {
		super(type, new Calc[0]);
		this.levels = levels;
	}

	/**
	 * The hierarchy to read from: the one whose context member is not its default member (a member of a
	 * second time hierarchy on the axis, in the slicer or in Generate), else the first (SSAS).
	 */
	private Level choose(Evaluator evaluator) {
		for (Level candidate : levels) {
			Hierarchy hierarchy = candidate.getHierarchy();
			if (evaluator.getContext(hierarchy) != hierarchy.getDefaultMember()) {
				return candidate;
			}
		}
		return levels.get(0);
	}

	@Override
	public TupleList evaluateInternal(Evaluator evaluator) {
		evaluator.getTiming().markStart(XtdWithoutMemberCalc.TIMING_NAME);
		try {
			return new UnaryTupleList(MemberNavigation.periodsToDate(evaluator, choose(evaluator), null));
		} finally {
			evaluator.getTiming().markEnd(XtdWithoutMemberCalc.TIMING_NAME);
		}
	}

	@Override
	public boolean dependsOn(Hierarchy hierarchy) {
		return hierarchy.getDimension().getDimensionType() == DimensionType.TIME_DIMENSION;
	}
}
