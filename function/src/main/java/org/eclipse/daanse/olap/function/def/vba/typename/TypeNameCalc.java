/*
 * Copyright (c) 2025 Contributors to the Eclipse Foundation.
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
package org.eclipse.daanse.olap.function.def.vba.typename;

import java.time.temporal.Temporal;
import java.util.Date;

import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.evaluator.Evaluator;
import org.eclipse.daanse.olap.api.calc.Calc;
import org.eclipse.daanse.olap.api.type.Type;
import org.eclipse.daanse.olap.calc.base.nested.AbstractNestedStringCalc;

public class TypeNameCalc extends AbstractNestedStringCalc {

    protected TypeNameCalc(Type type, final Calc<?> varNameCalc) {
        super(type, varNameCalc);
    }

    @Override
    public String evaluateInternal(Evaluator evaluator) {
        Object value = getChildCalc(0, Calc.class).evaluate(evaluator);
        // VBA's names, never a Java or implementation class name
        if (value == null) {
            return "Null";
        }
        // an integer by its width, as Analysis Services names them: TypeName(5) Short, TypeName(40000) Integer,
        // TypeName(5000000000) Long
        if (value instanceof Short) {
            return "Short";
        }
        if (value instanceof Long) {
            return "Long";
        }
        if (value instanceof Byte) {
            return "Byte";
        }
        if (value instanceof Integer) {
            return "Integer";
        }
        if (value instanceof Number) {
            return "Double";
        }
        if (value instanceof String) {
            return "String";
        }
        if (value instanceof Boolean) {
            return "Boolean";
        }
        if (value instanceof Date || value instanceof Temporal) {
            return "Date";
        }
        if (value instanceof Member) {
            return "Member";
        }
        return "Object";
    }
}
