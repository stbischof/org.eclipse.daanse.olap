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
package org.eclipse.daanse.olap.calc.base.constant;

import org.eclipse.daanse.olap.api.calc.Calc;
import org.eclipse.daanse.olap.api.calc.ConstantCalc;
import org.eclipse.daanse.olap.api.element.Hierarchy;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.type.DateTimeType;
import org.eclipse.daanse.olap.api.type.MemberType;
import org.eclipse.daanse.olap.api.type.NullType;
import org.eclipse.daanse.olap.api.type.BooleanType;
import org.eclipse.daanse.olap.api.type.DecimalType;
import org.eclipse.daanse.olap.api.type.NumericType;
import org.eclipse.daanse.olap.api.type.StringType;
import org.eclipse.daanse.olap.api.type.TupleType;
import org.eclipse.daanse.olap.api.type.Type;

public class ConstantCalcs {

	private static boolean namesItsHierarchies(TupleType type) {
		for (Type element : type.elementTypes()) {
			if (element.getHierarchy() == null) {
				return false;
			}
		}
		return true;
	}

	/**
	 * The null of a type, for a CASE without ELSE: an empty value of a scalar type and the null member of a member
	 * type, one for every type.
	 */
	public static ConstantCalc<?> nullCalcOf(Type type) {
		return nullCalcOf(type, new Calc<?>[0]);
	}

	/**
	 * The null of a type as {@link #nullCalcOf(Type)}; a member type that names no hierarchy (the common type of
	 * CASE branches) takes the hierarchy of the first branch that names one, whose null member it is.
	 */
	public static ConstantCalc<?> nullCalcOf(Type type, Calc<?>... branches) {
		if (type instanceof MemberType mt && mt.getHierarchy() == null) {
			for (Calc<?> branch : branches) {
				if (branch != null && branch.getType() instanceof MemberType bt && bt.getHierarchy() != null) {
					return new ConstantMemberCalc(mt, bt.getHierarchy().getNullMember());
				}
			}
		}

		if (type instanceof TupleType tt) {
			// the null members of the tuple's hierarchies, from the first branch whose tuple names them all
			TupleType named = tt;
			for (Calc<?> branch : branches) {
				if (namesItsHierarchies(named)) {
					break;
				}
				if (branch != null && branch.getType() instanceof TupleType bt) {
					named = bt;
				}
			}
			Member[] nulls =
					new Member[named.elementTypes().length];
			for (int i = 0; i < nulls.length; i++) {
				Hierarchy hierarchy = named.elementTypes()[i].getHierarchy();
				nulls[i] = hierarchy == null ? null : hierarchy.getNullMember();
			}
			return new ConstantTupleCalc(tt, nulls);
		}

		if (type instanceof NullType nt) {
			return new ConstantStringCalc(nt, null);

		} else if (type instanceof DateTimeType dt) {
			return new ConstantDateTimeCalc(dt, null);

		} else if (type instanceof MemberType mt) {
			return new ConstantMemberCalc(mt, mt.getHierarchy() == null ? null : mt.getHierarchy().getNullMember());

		} else if (type instanceof StringType st) {
			return new ConstantStringCalc(st, null);

		} else if (type instanceof DecimalType dt) {
			return new ConstantDoubleCalc(dt, null);

		} else if (type instanceof NumericType nt) {
			return new ConstantIntegerCalc(nt, null);

		} else if (type instanceof BooleanType _) {
			return new ConstantBooleanCalc(BooleanType.INSTANCE, null);

		} else {
			throw new RuntimeException(type.toString() + " --- " + type.getClass());
		}

	}
}
