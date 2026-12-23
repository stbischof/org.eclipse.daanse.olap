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

import java.time.LocalDateTime;

import org.eclipse.daanse.olap.api.calc.DateTimeCalc;
import org.eclipse.daanse.olap.api.type.DateTimeType;
import org.eclipse.daanse.olap.calc.base.AbstractConstantCalc;

/** A date and time that is always the same, also no value at all (the null of a CASE without ELSE). */
public class ConstantDateTimeCalc extends AbstractConstantCalc<LocalDateTime> implements DateTimeCalc {

	public ConstantDateTimeCalc(DateTimeType type, LocalDateTime value) {
		super(value, type);
	}

}
