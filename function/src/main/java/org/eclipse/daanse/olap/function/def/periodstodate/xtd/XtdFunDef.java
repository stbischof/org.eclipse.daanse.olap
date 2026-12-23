/*
 * This software is subject to the terms of the Eclipse Public License v1.0
 * Agreement, available at the following URL:
 * http://www.eclipse.org/legal/epl-v10.html.
 * You must accept the terms of that agreement to use this software.
 *
 * Copyright (c) 2002-2017 Hitachi Vantara..  All rights reserved.
 *
 * For more information please visit the Project: Hitachi Vantara - Mondrian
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

package org.eclipse.daanse.olap.function.def.periodstodate.xtd;

import java.text.MessageFormat;
import java.util.List;
import java.util.ArrayList;

import org.eclipse.daanse.olap.api.calc.Calc;
import org.eclipse.daanse.olap.api.calc.MemberCalc;
import org.eclipse.daanse.olap.api.calc.compiler.ExpressionCompiler;
import org.eclipse.daanse.olap.api.element.Cube;
import org.eclipse.daanse.olap.api.element.Dimension;
import org.eclipse.daanse.olap.api.element.DimensionType;
import org.eclipse.daanse.olap.api.element.Hierarchy;
import org.eclipse.daanse.olap.api.element.Level;
import org.eclipse.daanse.olap.api.element.LevelType;
import org.eclipse.daanse.olap.api.evaluator.Evaluator;
import org.eclipse.daanse.olap.api.exception.OlapRuntimeException;
import org.eclipse.daanse.olap.api.function.FunctionMetaData;
import org.eclipse.daanse.olap.api.query.Validator;
import org.eclipse.daanse.olap.api.query.component.Expression;
import org.eclipse.daanse.olap.api.query.component.ResolvedFunCall;
import org.eclipse.daanse.olap.api.type.MemberType;
import org.eclipse.daanse.olap.api.type.NullType;
import org.eclipse.daanse.olap.api.type.SetType;
import org.eclipse.daanse.olap.api.type.Type;
import org.eclipse.daanse.olap.function.core.AbstractFunctionDefinition;

public class XtdFunDef extends AbstractFunctionDefinition {
	
	private final LevelType levelType;


	public XtdFunDef(FunctionMetaData functionMetaData, LevelType levelType) {
		super(functionMetaData);
		this.levelType = levelType;
	}

	@Override
	public Type getResultType(Validator validator, Expression[] args) {
		if (args.length == 0) {
			Hierarchy defaultTimeHierarchy = validator.getQuery().getCube()
					.getTimeHierarchy(getFunctionMetaData().operationAtom().name());
			return new SetType(MemberType.forHierarchy(defaultTimeHierarchy));
		}
		final Type type = args[0].getType();
		if (type instanceof NullType) {
			throw new OlapRuntimeException(MessageFormat.format("Function ''{0}'' does not support a NULL member",
					getFunctionMetaData().operationAtom().name()));
		}
		// a member outside a time hierarchy is no error of the query: Analysis Services answers the cells that ask for
		// its periods with an error ("By default, a year level was expected. No such level was found in the cube.")
		// and every other cell -- a script may ask Ytd of a date dimension that has no year level
		return super.getResultType(validator, args);
	}

	/**
	 * The period level is looked for in the hierarchy the member comes from, not in the cube's first time
	 * hierarchy, as Analysis Services does: a time dimension with two hierarchies that both have a year level
	 * answers Ytd of a member of the second one with that hierarchy's periods. Without a member, the level is
	 * chosen at evaluation among the time hierarchies that have one: the hierarchy whose context member is not
	 * its default member, else the cube's first.
	 */
	@Override
	public Calc<?> compileCall(ResolvedFunCall call, ExpressionCompiler compiler) {
		Evaluator evaluator = compiler.getEvaluator();
		Cube cube = evaluator.getCube();
		final String name = getFunctionMetaData().operationAtom().name();
		switch (call.getArgCount()) {
		case 0:
			return new XtdWithoutMemberCalc(call.getType(), timeLevels(cube, levelType, name));
		default:
			final MemberCalc memberCalc = compiler.compileMember(call.getArg(0));
			final Hierarchy hierarchy = call.getArg(0).getType().getHierarchy();
			final Level level = hierarchy != null ? levelOrNull(hierarchy, levelType) : timeLevels(cube, levelType, name).get(0);
			return new XtdWithMemberCalc(call.getType(), memberCalc, level, levelType, name);
		}
	}

	/** The level of this type in the hierarchy, null when it has none. */
	static Level levelOrNull(Hierarchy hierarchy, LevelType levelType) {
		for (Level level : hierarchy.getLevels()) {
			if (level.getLevelType() == levelType) {
				return level;
			}
		}
		return null;
	}

	/**
	 * Analysis Services' words for a period function over a hierarchy without the level of its period, and the function
	 * and hierarchy besides.
	 */
	static String noPeriodLevel(LevelType levelType, String functionName, Hierarchy hierarchy) {
		return "By default, a " + describe(levelType) + " level was expected. No such level was found in the cube. ("
				+ functionName + " of a member of " + hierarchy.getUniqueName() + ")";
	}

	/** The level of this type in the hierarchy, or a message naming function, level type and hierarchy. */
	static Level levelOf(Hierarchy hierarchy, LevelType levelType, String functionName) {
		for (Level level : hierarchy.getLevels()) {
			if (level.getLevelType() == levelType) {
				return level;
			}
		}
		throw new OlapRuntimeException(MessageFormat.format(
				"Function ''{0}'' needs a {1} level ({2}) in hierarchy {3}, and there is none",
				functionName, describe(levelType), levelType, hierarchy.getUniqueName()));
	}

	private static String describe(LevelType levelType) {
		return switch (levelType) {
		case TIME_YEARS -> "year";
		case TIME_HALF_YEARS -> "half-year";
		case TIME_QUARTERS -> "quarter";
		case TIME_MONTHS -> "month";
		case TIME_WEEKS -> "week";
		case TIME_DAYS -> "day";
		default -> levelType.name().toLowerCase();
		};
	}

	/** One level per time hierarchy of the cube that has this level type, in the cube's order; none is a message. */
	private static List<Level> timeLevels(Cube cube, LevelType levelType, String functionName) {
		List<Level> levels = new ArrayList<>();
		Hierarchy first = null;
		for (Dimension dimension : cube.getDimensions()) {
			if (dimension.getDimensionType() == DimensionType.TIME_DIMENSION) {
				for (Hierarchy hierarchy : dimension.getHierarchies()) {
					if (first == null) {
						first = hierarchy;
					}
					for (Level level : hierarchy.getLevels()) {
						if (level.getLevelType() == levelType) {
							levels.add(level);
						}
					}
				}
			}
		}
		if (levels.isEmpty()) {
			if (first == null) {
				// in the words the relational way uses
				throw new OlapRuntimeException(MessageFormat.format(
						"Cannot use the function ''{0}'', no time dimension is available for this cube.", functionName));
			}
			levelOf(first, levelType, functionName);   // throws, naming the level type and the hierarchy
		}
		return levels;
	}
}

