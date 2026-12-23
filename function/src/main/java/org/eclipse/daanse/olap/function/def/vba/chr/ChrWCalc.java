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
package org.eclipse.daanse.olap.function.def.vba.chr;

import org.eclipse.daanse.olap.fun.DaanseEvaluationException;
import org.eclipse.daanse.olap.api.evaluator.Evaluator;
import org.eclipse.daanse.olap.api.calc.IntegerCalc;
import org.eclipse.daanse.olap.api.type.Type;
import org.eclipse.daanse.olap.calc.base.nested.AbstractNestedStringCalc;

public class ChrWCalc extends AbstractNestedStringCalc {

    protected ChrWCalc(Type type, final IntegerCalc charcodeCalc) {
        super(type, charcodeCalc);
    }

    @Override
    public String evaluateInternal(Evaluator evaluator) {
        Integer charCode = getChildCalc(0, IntegerCalc.class).evaluate(evaluator);
        if (charCode == null) {
            return null;   // NULL in, NULL out
        }
        if (charCode < 0 || charCode > 65535) {
            throw new DaanseEvaluationException("ChrW: the character code must be between 0 and 65535, it is " + charCode);
        }
        return new String(Character.toChars(charCode));
    }
}
