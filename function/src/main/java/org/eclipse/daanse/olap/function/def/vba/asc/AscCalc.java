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
package org.eclipse.daanse.olap.function.def.vba.asc;

import org.eclipse.daanse.olap.fun.DaanseEvaluationException;
import org.eclipse.daanse.olap.api.evaluator.Evaluator;
import org.eclipse.daanse.olap.api.calc.StringCalc;
import org.eclipse.daanse.olap.api.type.Type;
import org.eclipse.daanse.olap.calc.base.nested.AbstractNestedIntegerCalc;

public class AscCalc extends AbstractNestedIntegerCalc {

    private final String name;

    protected AscCalc(Type type, final StringCalc strCalc) {
        this(type, strCalc, "Asc");
    }

    /** One calc for Asc, AscB and AscW: the name decides what the code is cut to. */
    protected AscCalc(Type type, final StringCalc strCalc, String name) {
        super(type, strCalc);
        this.name = name;
    }

    @Override
    public Integer evaluateInternal(Evaluator evaluator) {
        String string = getChildCalc(0, StringCalc.class).evaluate(evaluator);
        if (string == null) {
            return null;   // NULL in, NULL out
        }
        if (string.isEmpty()) {
            throw new DaanseEvaluationException(name + ": the text must not be empty");
        }
        int code = string.charAt(0);
        return switch (name) {
        case "AscB" -> code & 0xFF;   // the low byte, as VBA
        default -> code;             // Asc and AscW: the UTF-16 code
        };
    }
}
