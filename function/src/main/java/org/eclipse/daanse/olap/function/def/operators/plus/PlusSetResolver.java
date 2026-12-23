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
package org.eclipse.daanse.olap.function.def.operators.plus;

import java.util.List;
import java.util.Optional;

import org.eclipse.daanse.mdx.model.api.expression.operation.InfixOperationAtom;
import org.eclipse.daanse.olap.api.DataType;
import org.eclipse.daanse.olap.api.function.FunctionMetaData;
import org.eclipse.daanse.olap.api.function.FunctionResolutionResult;
import org.eclipse.daanse.olap.api.function.FunctionResolver;
import org.eclipse.daanse.olap.api.query.Validator;
import org.eclipse.daanse.olap.api.query.component.Expression;
import org.eclipse.daanse.olap.api.type.SetType;
import org.eclipse.daanse.olap.function.core.FunctionMetaDataR;
import org.eclipse.daanse.olap.function.core.FunctionParameterR;
import org.eclipse.daanse.olap.function.core.resolver.AbstractFunctionDefinitionMultiResolver;
import org.eclipse.daanse.olap.function.def.union.UnionFunDef;
import org.osgi.service.component.annotations.Component;

/**
 * {@code <Set> + <Set>}: the union of two sets without duplicates, as Analysis Services reads it --
 * {@code {A, B} + {A}} counts 2, {@code {A, B} + {C}} 3. Only two sets
 * resolve here; a number or a text beside a set stays with the numeric and the text {@code +}.
 */
@Component(service = FunctionResolver.class)
public class PlusSetResolver extends AbstractFunctionDefinitionMultiResolver {

    static final InfixOperationAtom ATOM = new InfixOperationAtom("+");

    static final FunctionMetaData PLUS_SET_SET = new FunctionMetaDataR(ATOM,
            "Returns the union of two sets without duplicates.", DataType.SET,
            new FunctionParameterR[] { FunctionParameterR.param(DataType.SET, "Set1").describedAs("First Set"),
                    FunctionParameterR.param(DataType.SET, "Set2").describedAs("Second Set") })
            .withTextKey("PlusSet.Set.Set").caption("+");

    public PlusSetResolver() {
        super(List.of(new UnionFunDef(PLUS_SET_SET)));
    }

    @Override
    public Optional<FunctionResolutionResult> resolve(Expression[] args, Validator validator) {
        if (args.length != 2 || !(args[0].getType() instanceof SetType) || !(args[1].getType() instanceof SetType)) {
            return Optional.empty();
        }
        return super.resolve(args, validator);
    }
}
