/*
 * Copyright (c) 2026 Contributors to the Eclipse Foundation.
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 *
 * Contributors:
 *   Stefan Bischof (bipolis.org) - initial
 */
package org.eclipse.daanse.olap.function.def.excel.acos;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import org.eclipse.daanse.olap.api.type.NumericType;
import org.eclipse.daanse.olap.testkit.core.Calcs;
import org.eclipse.daanse.olap.testkit.core.Fake;
import org.junit.jupiter.api.Test;

/** Acosh far out: a finite, right value for a huge argument -- x + sqrt(x*x - 1) overflows there. */
class AcoshFarOutTest {

    @Test
    void acoshOfAHugeNumber() {
        Double value = new AcoshCalc(NumericType.INSTANCE, Calcs.of(1e200)).evaluate(Fake.evaluator().build());

        assertThat(value).isCloseTo(461.2101657793691, within(1e-9));
    }
}
