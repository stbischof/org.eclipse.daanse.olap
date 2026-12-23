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
package org.eclipse.daanse.olap.function.def.root;

import java.util.ArrayList;
import java.util.List;

import org.eclipse.daanse.olap.api.DataType;
import org.eclipse.daanse.olap.api.calc.Calc;
import org.eclipse.daanse.olap.api.calc.compiler.ExpressionCompiler;
import org.eclipse.daanse.olap.api.element.Dimension;
import org.eclipse.daanse.olap.api.element.Hierarchy;
import org.eclipse.daanse.olap.api.function.FunctionInterface;
import org.eclipse.daanse.olap.api.function.FunctionMetaData;
import org.eclipse.daanse.olap.api.query.Validator;
import org.eclipse.daanse.olap.api.query.component.Expression;
import org.eclipse.daanse.olap.api.query.component.ResolvedFunCall;
import org.eclipse.daanse.olap.api.type.DimensionType;
import org.eclipse.daanse.olap.api.type.MemberType;
import org.eclipse.daanse.olap.api.type.TupleType;
import org.eclipse.daanse.olap.api.type.Type;
import org.eclipse.daanse.olap.function.core.AbstractFunctionDefinition;
import org.eclipse.daanse.olap.function.core.FunctionMetaDataR;
import org.eclipse.daanse.olap.function.core.FunctionParameterR;

/**
 * Root(), Root(Dimension): the tuple of the root member of each hierarchy of the cube or of the dimension --
 * its All member, its default member where it has none. The measures are no part of Root(): it names the
 * coordinates, not what is measured there.
 */
public class RootFunDef extends AbstractFunctionDefinition {

    static final FunctionMetaData OF_CUBE = new FunctionMetaDataR(RootResolver.operationAtom,
            "Returns a tuple of the root member of each hierarchy of the cube: its All member, its default member where it has none.",
            DataType.TUPLE, new FunctionParameterR[0]).interfaceName(FunctionInterface.NAVIGATION)
            .withTextKey("Root.Function").caption("Root() Function");

    static final FunctionMetaData OF_DIMENSION = new FunctionMetaDataR(RootResolver.operationAtom,
            "Returns a tuple of the root member of each hierarchy of a dimension: its All member, its default member where it has none.",
            DataType.TUPLE,
            new FunctionParameterR[] { FunctionParameterR.param(DataType.DIMENSION, "Dimension")
                    .describedAs("The dimension whose hierarchies give their root members") })
            .interfaceName(FunctionInterface.NAVIGATION).withTextKey("Root.Dimension.Function")
            .caption("Root(Dimension) Function");

    public RootFunDef(FunctionMetaData functionMetaData) {
        super(functionMetaData);
    }

    @Override
    public Type getResultType(Validator validator, Expression[] args) {
        List<Hierarchy> hierarchies = new ArrayList<>();
        if (args.length == 0) {
            for (Dimension dimension : validator.getQuery().getCube().getDimensions()) {
                if (!dimension.isMeasures()) {
                    hierarchies.addAll(dimension.getHierarchies());
                }
            }
        } else if (args[0].getType() instanceof DimensionType type && type.getDimension() != null) {
            hierarchies.addAll(type.getDimension().getHierarchies());
        } else {
            throw new IllegalArgumentException("Root needs a dimension it knows before the query runs: " + args[0]);
        }
        return new TupleType(hierarchies.stream().map(MemberType::forHierarchy).toArray(Type[]::new));
    }

    @Override
    public Calc<?> compileCall(ResolvedFunCall call, ExpressionCompiler compiler) {
        TupleType type = (TupleType) call.getType();
        return new RootCalc(type, type.getHierarchies());
    }
}
