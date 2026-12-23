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
package org.eclipse.daanse.olap.function.def.operators.datetime;

import java.util.List;
import java.util.Optional;

import org.eclipse.daanse.mdx.model.api.expression.operation.InfixOperationAtom;
import org.eclipse.daanse.olap.api.DataType;
import org.eclipse.daanse.olap.api.function.FunctionMetaData;
import org.eclipse.daanse.olap.api.function.FunctionResolutionResult;
import org.eclipse.daanse.olap.api.function.FunctionResolver;
import org.eclipse.daanse.olap.api.query.Validator;
import org.eclipse.daanse.olap.api.query.component.Expression;
import org.eclipse.daanse.olap.api.type.DateTimeType;
import org.eclipse.daanse.olap.function.core.FunctionMetaDataR;
import org.eclipse.daanse.olap.function.core.FunctionParameterR;
import org.eclipse.daanse.olap.function.core.resolver.AbstractFunctionDefinitionMultiResolver;
import org.osgi.service.component.annotations.Component;

/**
 * {@code <DateTime> - <Numeric>}, the date that many days earlier, and {@code <DateTime> - <DateTime>}, the days
 * between, as Analysis Services answers. Resolves only where the first
 * operand is a date.
 */
@Component(service = FunctionResolver.class)
public class MinusDateResolver extends AbstractFunctionDefinitionMultiResolver {

    private static final InfixOperationAtom ATOM = new InfixOperationAtom("-");

    private static final FunctionMetaData DATE_NUMERIC = new FunctionMetaDataR(ATOM,
            "Returns the date a number of days before a date.", DataType.DATE_TIME,
            new FunctionParameterR[] { FunctionParameterR.param(DataType.DATE_TIME, "Date").describedAs("Date"),
                    FunctionParameterR.param(DataType.NUMERIC, "Days").describedAs("Days") })
            .withTextKey("MinusDate.DateTime.Numeric").caption("-");

    private static final FunctionMetaData DATE_DATE = new FunctionMetaDataR(ATOM,
            "Returns the number of days from the second date to the first.", DataType.NUMERIC,
            new FunctionParameterR[] { FunctionParameterR.param(DataType.DATE_TIME, "Date1").describedAs("Later Date"),
                    FunctionParameterR.param(DataType.DATE_TIME, "Date2").describedAs("Earlier Date") })
            .withTextKey("MinusDate.DateTime.DateTime").caption("-");

    public MinusDateResolver() {
        super(List.of(new DateArithmeticFunDef(DATE_NUMERIC, DateArithmeticFunDef.Form.DATE_MINUS_DAYS),
                new DateArithmeticFunDef(DATE_DATE, DateArithmeticFunDef.Form.DATE_MINUS_DATE)));
    }

    @Override
    public Optional<FunctionResolutionResult> resolve(Expression[] args, Validator validator) {
        if (args.length != 2 || !(args[0].getType() instanceof DateTimeType)) {
            return Optional.empty();
        }
        return super.resolve(args, validator);
    }
}
