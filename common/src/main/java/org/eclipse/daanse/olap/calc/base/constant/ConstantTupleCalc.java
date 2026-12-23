/*
* Copyright (c) 2023 Contributors to the Eclipse Foundation.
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

import org.eclipse.daanse.olap.api.calc.TupleCalc;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.type.TupleType;
import org.eclipse.daanse.olap.calc.base.AbstractConstantCalc;

/**
 * A tuple that never changes, as the null tuple of a CASE whose branches are tuples and that has no ELSE: its members
 * are the null members of the tuple's hierarchies, and a tuple with a null member reads an empty cell.
 */
public class ConstantTupleCalc extends AbstractConstantCalc<Member[]> implements TupleCalc {

	public ConstantTupleCalc(TupleType type, Member[] value) {
		super(value, type);
	}
}
