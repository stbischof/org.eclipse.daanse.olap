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
package org.eclipse.daanse.olap.function.def.member.relation;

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
 * {@code IsSibling(<Member>, <Member>)}: whether the two members share their parent; a member is its own sibling.
 */
@Component(service = FunctionResolver.class)
public class IsSiblingResolver extends AbstractFunctionDefinitionMultiResolver {

    private static final FunctionOperationAtom ATOM = new FunctionOperationAtom("IsSibling");

    private static final FunctionMetaData METADATA = new FunctionMetaDataR(ATOM,
            "Returns whether two members share their parent.", DataType.LOGICAL,
            new FunctionParameterR[] { FunctionParameterR.param(DataType.MEMBER, "Member1").describedAs("Member"),
                    FunctionParameterR.param(DataType.MEMBER, "Member2").describedAs("Sibling") })
            .withTextKey("IsSibling.Function").caption("IsSibling Function");

    public IsSiblingResolver() {
        super(List.of(new MemberRelationFunDef(METADATA, MemberRelation.SIBLING)));
    }
}
