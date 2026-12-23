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
package org.eclipse.daanse.olap.function.def.operators.mixed;

import org.eclipse.daanse.olap.api.function.FunctionResolver;
import org.osgi.service.component.annotations.Component;

/** {@code <Value> >= <Value>} between a text and a value of another kind. */
@Component(service = FunctionResolver.class)
public class MixedGreaterOrEqualResolver extends MixedComparisonResolver {

    public MixedGreaterOrEqualResolver() {
        super(">=", "Mixed GreaterOrEqual Operation", c -> c >= 0);
    }
}
