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
package org.eclipse.daanse.olap.function.def.tuplecount;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.eclipse.daanse.mdx.model.api.expression.operation.OperationAtom;
import org.eclipse.daanse.olap.api.function.FunctionMetaData;
import org.eclipse.daanse.olap.api.function.FunctionResolutionResult;
import org.eclipse.daanse.olap.api.function.FunctionResolver;
import org.eclipse.daanse.olap.api.query.Validator;
import org.eclipse.daanse.olap.api.query.component.Expression;
import org.eclipse.daanse.olap.api.type.TupleType;
import org.eclipse.daanse.olap.function.core.resolver.FunctionResolutionResultR;
import org.eclipse.daanse.olap.function.core.resolver.NoExpressionRequiredFunctionResolver;
import org.osgi.service.component.annotations.Component;

/** Resolves .Count for an argument that is a tuple by its type; a set, member or level keeps the set's Count. */
@Component(service = FunctionResolver.class)
public class TupleCountResolver extends NoExpressionRequiredFunctionResolver {

    @Override
    public OperationAtom getFunctionAtom() {
        return TupleCountFunDef.ATOM;
    }

    @Override
    public Optional<FunctionResolutionResult> resolve(Expression[] args, Validator validator) {
        if (args.length != 1 || !(args[0].getType() instanceof TupleType)) {
            return Optional.empty();
        }
        return Optional.of(FunctionResolutionResultR.of(new TupleCountFunDef(), new ArrayList<>()).boundTo(args));
    }

    @Override
    public List<FunctionMetaData> getRepresentativeFunctionMetaDatas() {
        return List.of(TupleCountFunDef.METADATA);
    }
}
