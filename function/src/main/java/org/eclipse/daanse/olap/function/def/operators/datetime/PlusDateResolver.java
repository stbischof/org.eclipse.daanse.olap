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
 * {@code <DateTime> + <Numeric>} and {@code <Numeric> + <DateTime>}: the date that many days later, as Analysis
 * Services answers. Resolves only where an operand is a date, so a
 * text stays a text and a member a number.
 */
@Component(service = FunctionResolver.class)
public class PlusDateResolver extends AbstractFunctionDefinitionMultiResolver {

    private static final InfixOperationAtom ATOM = new InfixOperationAtom("+");

    private static final FunctionMetaData DATE_NUMERIC = new FunctionMetaDataR(ATOM,
            "Returns the date a number of days after a date.", DataType.DATE_TIME,
            new FunctionParameterR[] { FunctionParameterR.param(DataType.DATE_TIME, "Date").describedAs("Date"),
                    FunctionParameterR.param(DataType.NUMERIC, "Days").describedAs("Days") })
            .withTextKey("PlusDate.DateTime.Numeric").caption("+");

    private static final FunctionMetaData NUMERIC_DATE = new FunctionMetaDataR(ATOM,
            "Returns the date a number of days after a date.", DataType.DATE_TIME,
            new FunctionParameterR[] { FunctionParameterR.param(DataType.NUMERIC, "Days").describedAs("Days"),
                    FunctionParameterR.param(DataType.DATE_TIME, "Date").describedAs("Date") })
            .withTextKey("PlusDate.Numeric.DateTime").caption("+");

    public PlusDateResolver() {
        super(List.of(new DateArithmeticFunDef(DATE_NUMERIC, DateArithmeticFunDef.Form.DATE_PLUS_DAYS),
                new DateArithmeticFunDef(NUMERIC_DATE, DateArithmeticFunDef.Form.DAYS_PLUS_DATE)));
    }

    @Override
    public Optional<FunctionResolutionResult> resolve(Expression[] args, Validator validator) {
        if (args.length != 2
                || !(args[0].getType() instanceof DateTimeType) && !(args[1].getType() instanceof DateTimeType)) {
            return Optional.empty();
        }
        return super.resolve(args, validator);
    }
}
