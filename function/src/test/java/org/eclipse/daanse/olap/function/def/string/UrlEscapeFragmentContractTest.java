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

import org.eclipse.daanse.olap.function.AbstractFunctionTest;
import org.eclipse.daanse.olap.testkit.function.FunctionContract;

class UrlEscapeFragmentContractTest extends AbstractFunctionTest {

    @Override
    protected FunctionContract contract() {
        return UrlEscapeFragmentContract.CONTRACT;
    }
}
