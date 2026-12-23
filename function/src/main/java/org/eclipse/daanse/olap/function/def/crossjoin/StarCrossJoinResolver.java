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
package org.eclipse.daanse.olap.function.def.crossjoin;

import static org.eclipse.daanse.olap.function.core.FunctionParameterR.param;

import java.util.List;
import java.util.Optional;

import org.eclipse.daanse.mdx.model.api.expression.operation.InfixOperationAtom;
import org.eclipse.daanse.mdx.model.api.expression.operation.OperationAtom;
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
import org.osgi.service.component.annotations.Component;

@Component(service = FunctionResolver.class)
public class StarCrossJoinResolver extends AbstractFunctionDefinitionMultiResolver {

    static final OperationAtom atom = new InfixOperationAtom("*");

    static final FunctionParameterR[] starCrossJoinSetSetParam = { FunctionParameterR.param(DataType.SET).describedAs("First Set"), FunctionParameterR.param(DataType.SET).describedAs("Second Set") };
    static final FunctionMetaData starCrossJoinSetSet = new FunctionMetaDataR(atom,
            "Returns the cross product of two sets.", DataType.SET,
            starCrossJoinSetSetParam).withTextKey("StarCrossJoin.Set.Set.Operation").caption("Cross Join Operation with Set and Set");

    static final FunctionParameterR[] starCrossJoinSetMemberParam = { FunctionParameterR.param(DataType.SET).describedAs("Set"), FunctionParameterR.param(DataType.MEMBER).describedAs("Member") };
    static final FunctionMetaData starCrossJoinSetMember = new FunctionMetaDataR(atom,
            "Returns the cross product of Set and Member.", DataType.SET,
            starCrossJoinSetMemberParam).withTextKey("StarCrossJoin.Set.Member.Operation").caption("Cross Join Operation with Set and Member");

    static final FunctionParameterR[] starCrossJoinMemberSetParam = { FunctionParameterR.param(DataType.MEMBER).describedAs("Member"), FunctionParameterR.param(DataType.SET).describedAs("Set") };
    static final FunctionMetaData starCrossJoinMemberSet = new FunctionMetaDataR(atom,
            "Returns the cross product of Member and Set.", DataType.SET,
            starCrossJoinMemberSetParam).withTextKey("StarCrossJoin.Member.Set").caption("Cross Join Operation with Member and Set");

    public StarCrossJoinResolver() {
        super(List.of(new CrossJoinFunDef(starCrossJoinSetSet), new CrossJoinFunDef(starCrossJoinSetMember),
                new CrossJoinFunDef(starCrossJoinMemberSet)));
    }

    @Override
    public Optional<FunctionResolutionResult> resolve(Expression[] args, Validator validator) {
        // This function only applies in contexts which require a set.
        // Elsewhere, "*" is the multiplication operator.
        // This means that [Measures].[Unit Sales] * [Gender].[M] is
        // well-defined.
        if (validator.requiresExpression()) {
            return Optional.empty();
        }
        // SSAS: * is a cross join only when an operand is a set; two members or two tuples multiply, also where a set
        // would fit -- in a branch of IIf, which has a set form, the product went into a cross join of two measures.
        // Mondrian crossed two members; SSAS refuses a member times a member on an axis as a number where a set is due.
        if (args.length != 2 || !(args[0].getType() instanceof SetType) && !(args[1].getType() instanceof SetType)) {
            return Optional.empty();
        }
        return super.resolve(args, validator);
    }

    private static final List<FunctionMetaData> REPRESENTATIVE_METADATAS = List.of(
            FunctionMetaDataR.of(atom, "Returns the cross product of two sets.", DataType.SET,
                    param(DataType.SET, "Set1").describedAs("First Set"),
                    param(DataType.SET, "Set2").describedAs("Second Set").repeatable(1)).withTextKey("StarCrossJoin.Set.Set"));

    @Override
    public List<FunctionMetaData> getRepresentativeFunctionMetaDatas() {
        return REPRESENTATIVE_METADATAS;
    }

}
