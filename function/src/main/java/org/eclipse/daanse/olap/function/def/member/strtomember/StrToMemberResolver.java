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
package org.eclipse.daanse.olap.function.def.member.strtomember;

import java.util.List;

import org.eclipse.daanse.olap.api.function.FunctionResolver;
import org.eclipse.daanse.olap.function.core.resolver.ParametersCheckingFunctionDefinitionResolver;
import org.osgi.service.component.annotations.Component;

/**
 * StrToMember(Member_Name [, CONSTRAINED]) as SSAS knows it (.4, like StrToSet/StrToTuple under): the optional
 * symbol admits CONSTRAINED only; the text keeps its conversions (a value, a member, a tuple read as their string).
 */
@Component(service = FunctionResolver.class)
public class StrToMemberResolver extends ParametersCheckingFunctionDefinitionResolver {

    public StrToMemberResolver() {
        super(new StrToMemberFunDef());
    }

    @Override
    public List<String> getReservedWords() {
        return StrToMemberFunDef.RESERVED_WORDS;
    }
}
