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
package org.eclipse.daanse.olap.function.def.vba.cint;

import org.eclipse.daanse.olap.api.calc.Calc;
import org.eclipse.daanse.olap.api.type.Type;

/** The calc of CLng: CInt's, in CLng's name. */
public final class CLngCalcs {

    private CLngCalcs() {
    }

    public static Calc<?> of(Type type, Calc<?> argument) {
        return new CIntCalc(type, argument, "CLng");
    }
}
