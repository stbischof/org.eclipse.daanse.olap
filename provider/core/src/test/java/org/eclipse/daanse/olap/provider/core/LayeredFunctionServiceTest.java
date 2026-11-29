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
 *   SmartCity Jena - initial
 *   Stefan Bischof (bipolis.org) - initial
 */
package org.eclipse.daanse.olap.provider.core;

import org.eclipse.daanse.olap.runtime.LayeredFunctionService;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Optional;

import org.eclipse.daanse.mdx.model.api.expression.operation.FunctionOperationAtom;
import org.eclipse.daanse.mdx.model.api.expression.operation.OperationAtom;
import org.eclipse.daanse.olap.api.DataType;
import org.eclipse.daanse.olap.api.function.FunctionMetaData;
import org.eclipse.daanse.olap.api.function.FunctionResolutionResult;
import org.eclipse.daanse.olap.api.function.FunctionResolver;
import org.eclipse.daanse.olap.api.query.Validator;
import org.eclipse.daanse.olap.api.query.component.Expression;
import org.eclipse.daanse.olap.function.core.FunctionMetaDataR;
import org.eclipse.daanse.olap.function.core.FunctionParameterR;
import org.eclipse.daanse.olap.function.core.FunctionServiceImpl;
import org.junit.jupiter.api.Test;

/** A catalog's own functions change only its layer over the shared service. */
class LayeredFunctionServiceTest {

    private static FunctionResolver resolver(String name, List<String> reserved) {
        FunctionOperationAtom atom = new FunctionOperationAtom(name);
        FunctionMetaData metaData = new FunctionMetaDataR(atom, "d", DataType.NUMERIC, new FunctionParameterR[] {});
        return new FunctionResolver() {
            @Override
            public OperationAtom getFunctionAtom() {
                return atom;
            }

            @Override
            public Optional<FunctionResolutionResult> resolve(Expression[] args, Validator validator) {
                return Optional.empty();
            }

            @Override
            public boolean requiresScalarExpressionOnArgument(int positionOfArgument) {
                return false;
            }

            @Override
            public List<String> getReservedWords() {
                return reserved;
            }

            @Override
            public List<FunctionMetaData> getRepresentativeFunctionMetaDatas() {
                return List.of(metaData);
            }
        };
    }

    @Test
    void ownResolversComeBeforeSharedOnesOfTheSameNameWithoutDuplicates() {
        FunctionServiceImpl shared = new FunctionServiceImpl();
        FunctionResolver sharedFoo = resolver("Foo", List.of());
        shared.addResolver(sharedFoo);
        LayeredFunctionService layer = new LayeredFunctionService(shared);
        FunctionResolver ownFoo = resolver("Foo", List.of());
        layer.addResolver(ownFoo);
        layer.addResolver(ownFoo);

        assertThat(layer.getResolvers(new FunctionOperationAtom("foo"))).containsExactly(ownFoo, sharedFoo);
        assertThat(layer.getResolvers()).startsWith(ownFoo).contains(sharedFoo);
    }

    @Test
    void theMetadataUnitesBothLayers() {
        FunctionServiceImpl shared = new FunctionServiceImpl();
        shared.addResolver(resolver("Shared", List.of()));
        LayeredFunctionService layer = new LayeredFunctionService(shared);
        layer.addResolver(resolver("Own", List.of()));

        assertThat(layer.getFunctionMetaDatas()).extracting(m -> m.operationAtom().name()).contains("Shared", "Own");
        assertThat(shared.getFunctionMetaDatas()).extracting(m -> m.operationAtom().name()).doesNotContain("Own");
    }

    @Test
    void removingWorksOnlyInTheOwnLayer() {
        FunctionServiceImpl shared = new FunctionServiceImpl();
        FunctionResolver sharedFoo = resolver("Foo", List.of());
        shared.addResolver(sharedFoo);
        LayeredFunctionService layer = new LayeredFunctionService(shared);
        FunctionResolver ownFoo = resolver("Foo", List.of());
        layer.addResolver(ownFoo);

        layer.removeResolver(sharedFoo);
        assertThat(shared.getResolvers(new FunctionOperationAtom("Foo"))).containsExactly(sharedFoo);
        layer.removeResolver(ownFoo);
        assertThat(layer.getResolvers(new FunctionOperationAtom("Foo"))).containsExactly(sharedFoo);
    }

    @Test
    void reservedAndPropertyWordsComeFromTheSharedService() {
        FunctionServiceImpl shared = new FunctionServiceImpl();
        shared.addResolver(resolver("Shared", List.of("ALL")));
        LayeredFunctionService layer = new LayeredFunctionService(shared);
        layer.addResolver(resolver("Own", List.of("MINE")));

        assertThat(layer.isReservedWord("all")).isTrue();
        assertThat(layer.isReservedWord("mine")).describedAs("an own reserved word does not reach the parser").isFalse();
        assertThat(layer.getPropertyWords()).isEqualTo(shared.getPropertyWords());
    }

    @Test
    void twoCatalogsOverTheSameSharedServiceDoNotSeeEachOther() {
        FunctionServiceImpl shared = new FunctionServiceImpl();
        LayeredFunctionService north = new LayeredFunctionService(shared);
        LayeredFunctionService south = new LayeredFunctionService(shared);
        north.addResolver(resolver("NorthOnly", List.of()));

        assertThat(north.getResolvers(new FunctionOperationAtom("NorthOnly"))).hasSize(1);
        assertThat(south.getResolvers(new FunctionOperationAtom("NorthOnly"))).isEmpty();
        assertThat(south.getFunctionMetaDatas()).extracting(m -> m.operationAtom().name()).doesNotContain("NorthOnly");
    }
}
