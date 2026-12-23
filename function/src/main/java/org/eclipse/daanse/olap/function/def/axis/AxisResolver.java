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
package org.eclipse.daanse.olap.function.def.axis;

import java.util.List;

import org.eclipse.daanse.mdx.model.api.expression.operation.FunctionOperationAtom;
import org.eclipse.daanse.olap.api.DataType;
import org.eclipse.daanse.olap.api.function.FunctionMetaData;
import org.eclipse.daanse.olap.api.function.FunctionResolver;
import org.eclipse.daanse.olap.function.core.FunctionMetaDataR;
import org.eclipse.daanse.olap.function.core.FunctionParameterR;
import org.eclipse.daanse.olap.function.core.resolver.AbstractFunctionDefinitionMultiResolver;
import org.osgi.service.component.annotations.Component;

/**
 * {@code Axis(n)}: the set of tuples on axis n of the running query, as SSAS has it (Mondrian does not). The index may
 * be an expression ({@code Axis(3 - 2)}); an axis that names itself is refused as a cyclic dependency.
 */
@Component(service = FunctionResolver.class)
public class AxisResolver extends AbstractFunctionDefinitionMultiResolver {
    private static FunctionOperationAtom atom = new FunctionOperationAtom("Axis");
    private static String DESCRIPTION = "Returns the set of tuples on a given axis of the query.";

    private static FunctionMetaData functionMetaData = new FunctionMetaDataR(atom, DESCRIPTION, DataType.SET,
            new FunctionParameterR[] { FunctionParameterR.param(DataType.NUMERIC, "Axis")
                    .describedAs("The number of the axis, 0 for COLUMNS") })
            .withTextKey("Axis.Function").caption("Axis Function");

    public AxisResolver() {
        super(List.of(new AxisFunDef(functionMetaData)));
    }
}
