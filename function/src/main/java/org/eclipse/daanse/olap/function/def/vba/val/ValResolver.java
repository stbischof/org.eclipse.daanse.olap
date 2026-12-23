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
package org.eclipse.daanse.olap.function.def.vba.val;

import java.util.List;

import org.eclipse.daanse.olap.api.function.FunctionResolver;
import org.eclipse.daanse.olap.function.core.resolver.AbstractFunctionDefinitionMultiResolver;
import org.osgi.service.component.annotations.Component;

// one Val with two overloads, text (VBA) and number, resolved alike in test and at runtime
@Component(service = FunctionResolver.class)
public class ValResolver extends AbstractFunctionDefinitionMultiResolver {

    public ValResolver() {
        super(List.of(new ValFunDef(), new ValNumberFunDef()));
    }
}
