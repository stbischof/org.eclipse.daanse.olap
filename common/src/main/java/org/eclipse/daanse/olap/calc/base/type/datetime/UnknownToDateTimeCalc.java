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

package org.eclipse.daanse.olap.calc.base.type.datetime;

import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Date;

import org.eclipse.daanse.olap.api.evaluator.Evaluator;
import org.eclipse.daanse.olap.api.result.NotLoaded;
import org.eclipse.daanse.olap.api.calc.Calc;
import org.eclipse.daanse.olap.api.type.Type;
import org.eclipse.daanse.olap.calc.base.nested.AbstractNestedDateTimeCalc;

public class UnknownToDateTimeCalc extends AbstractNestedDateTimeCalc {

	/** The zero of the kind, for the pass whose results are thrown away. */
	private static final LocalDateTime NOT_LOADED_YET = LocalDateTime.of(1970, 1, 1, 0, 0);

	public UnknownToDateTimeCalc(Type type, Calc<?> calc) {
		super(type, calc);
	}

	@Override
	public LocalDateTime evaluateInternal(Evaluator evaluator) {
		Object o = getFirstChildCalc().evaluate(evaluator);
		if (o == null) {
			return null;
		} else if (o == NotLoaded.INSTANCE) {
			// Dirty evaluation pass: the cell is not loaded yet and this pass's results are
			// discarded. Stand in, as the converters of every other kind do.
			return NOT_LOADED_YET;
		} else if (o instanceof LocalDateTime ldt) {
			return ldt;
		} else if (o instanceof Timestamp ts) {
			// A wall clock out of the database carries no zone, so none is applied to it.
			return ts.toLocalDateTime();
		} else if (o instanceof java.sql.Date sd) {
			return sd.toLocalDate().atStartOfDay();
		} else if (o instanceof Date d) {
			// A bare instant, read in UTC: the same moment is the same date and time wherever
			// the machine stands.
			return LocalDateTime.ofInstant(d.toInstant(), ZoneOffset.UTC);
		} else if (o instanceof String s) {
			// a text names a date through the one reader of date texts; a text that names none is an error cell
			return DateTexts.parse(s).orElseThrow(
					() -> evaluator.newEvalException(null, "the text '" + s + "' is not a date: an ISO date or date-time, or a time of day such as 14:30:00"));
		}
		throw evaluator.newEvalException(null, "expected LocalDateTime was " + o);
	}
}