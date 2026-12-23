/*
 * Copyright (c) 2026 Contributors to the Eclipse Foundation.
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 * SPDX-License-Identifier: EPL-2.0
 *
 * Contributors:
 *   Stefan Bischof (bipolis.org) - initial
 */
package org.eclipse.daanse.olap.function.def.string;

import java.nio.charset.StandardCharsets;

import org.eclipse.daanse.olap.api.calc.StringCalc;
import org.eclipse.daanse.olap.api.evaluator.Evaluator;
import org.eclipse.daanse.olap.api.type.Type;
import org.eclipse.daanse.olap.calc.base.nested.AbstractNestedStringCalc;
import org.eclipse.daanse.olap.fun.DaanseEvaluationException;

public class UrlEscapeFragmentCalc extends AbstractNestedStringCalc {

    /**
     * What Analysis Services leaves as it is: letters, digits and these; everything else, space and non-ASCII
     * included, becomes %xx of its UTF-8 bytes in lower case.
     */
    private static final String SAFE = ":'!*()~-_./";

    protected UrlEscapeFragmentCalc(Type type, final StringCalc calc) {
        super(type, calc);
    }

    @Override
    public String evaluateInternal(Evaluator evaluator) {
        String value = getChildCalc(0, StringCalc.class).evaluate(evaluator);
        if (value == null) {
            // SSAS answers an error cell in these words, not NULL as the other text functions do
            throw new DaanseEvaluationException("The parameter for UrlEscapeFragment should be a string.");
        }
        return escape(value);
    }

    static String escape(String value) {
        StringBuilder escaped = new StringBuilder(value.length());
        for (byte b : value.getBytes(StandardCharsets.UTF_8)) {
            int c = b & 0xff;
            if ((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9') || SAFE.indexOf(c) >= 0) {
                escaped.append((char) c);
            } else {
                escaped.append('%').append(Character.forDigit(c >> 4, 16)).append(Character.forDigit(c & 0xf, 16));
            }
        }
        return escaped.toString();
    }
}
