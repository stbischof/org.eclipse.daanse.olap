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
package org.eclipse.daanse.olap.function.def.correlation;

import java.util.List;

import org.eclipse.daanse.mdx.model.api.expression.operation.FunctionOperationAtom;
import org.eclipse.daanse.olap.api.DataType;
import org.eclipse.daanse.olap.api.function.FunctionInterface;
import org.eclipse.daanse.olap.api.function.FunctionMetaData;
import org.eclipse.daanse.olap.api.function.FunctionResolver;
import org.eclipse.daanse.olap.function.core.FunctionMetaDataR;
import org.eclipse.daanse.olap.function.core.FunctionParameterR;
import org.eclipse.daanse.olap.function.core.resolver.AbstractFunctionDefinitionMultiResolver;
import org.osgi.service.component.annotations.Component;

@Component(service = FunctionResolver.class)
public class CorrelationResolver extends AbstractFunctionDefinitionMultiResolver {
    private static FunctionOperationAtom atom = new FunctionOperationAtom("Correlation");
    private static String DESCRIPTION = "Returns the correlation of two series evaluated over a set.";

    private static FunctionMetaData functionMetaData = new FunctionMetaDataR(atom, DESCRIPTION,
            DataType.NUMERIC, new FunctionParameterR[] { FunctionParameterR.param(DataType.SET, "Set").describedAs("Set"),
                    FunctionParameterR.param(DataType.NUMERIC, "Numeric_Expression_y").describedAs("A numeric expression (usually a measure) that provides the Y-axis values"),
                    FunctionParameterR.param(DataType.NUMERIC, "Numeric_Expression_x").asOptional().describedAs("(Optional) A numeric expression that provides the X-axis values. If omitted, the current cell context values are used as X") }).interfaceName(FunctionInterface.STATISTICAL)
            .withTextKey("Correlation").caption("Correlation Function");

    public CorrelationResolver() {
        super(List.of(new CorrelationFunDef(functionMetaData)));
    }
}
