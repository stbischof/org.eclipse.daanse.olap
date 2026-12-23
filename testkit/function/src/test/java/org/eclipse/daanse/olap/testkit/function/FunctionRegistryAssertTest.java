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
package org.eclipse.daanse.olap.testkit.function;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import org.eclipse.daanse.mdx.model.api.expression.operation.FunctionOperationAtom;
import org.eclipse.daanse.olap.api.DataType;
import org.eclipse.daanse.olap.api.function.FunctionMetaData;
import org.eclipse.daanse.olap.api.function.FunctionResolver;
import org.eclipse.daanse.olap.api.function.FunctionService;
import org.eclipse.daanse.olap.function.core.FunctionMetaDataR;
import org.eclipse.daanse.olap.function.core.FunctionParameterR;
import org.junit.jupiter.api.Test;
import org.opentest4j.AssertionFailedError;

/** What the registry checks say about a faulty registry: they name the class, the signature, the atom or the gap. */
class FunctionRegistryAssertTest {

    static FunctionMetaData declaration(String name, String description) {
        return new FunctionMetaDataR(new FunctionOperationAtom(name), description, DataType.NUMERIC,
                new FunctionParameterR[] { FunctionParameterR.param(DataType.NUMERIC) });
    }

    static FunctionResolver resolver(String name, FunctionMetaData... declarations) {
        FunctionResolver resolver = mock(FunctionResolver.class);
        when(resolver.getFunctionAtom()).thenReturn(new FunctionOperationAtom(name));
        when(resolver.getRepresentativeFunctionMetaDatas()).thenReturn(List.of(declarations));
        return resolver;
    }

    static FunctionService service(FunctionResolver... resolvers) {
        FunctionService service = mock(FunctionService.class);
        when(service.getResolvers()).thenReturn(List.of(resolvers));
        List<FunctionMetaData> all = new ArrayList<>();
        for (FunctionResolver resolver : resolvers) {
            all.addAll(resolver.getRepresentativeFunctionMetaDatas());
        }
        when(service.getFunctionMetaDatas()).thenReturn(all);
        return service;
    }

    @Test
    void aResolverClassRegisteredTwiceIsNamed() {
        // two mocks of one interface are two instances of one generated class
        FunctionService twice = service(resolver("F", declaration("F", "d")), resolver("G", declaration("G", "d")));
        AssertionFailedError failed = assertThrows(AssertionFailedError.class,
                () -> new FunctionRegistryAssert(twice).hasNoDuplicateResolverClasses());
        assertTrue(failed.getMessage().contains("registered more than once"), failed.getMessage());
        assertTrue(failed.getMessage().contains("FunctionResolver"), failed.getMessage());
    }

    @Test
    void aSignatureOfferedByTwoResolversIsNamedWithBoth() {
        FunctionService colliding = service(resolver("F", declaration("F", "d")), resolver("F", declaration("F", "e")));
        AssertionFailedError failed = assertThrows(AssertionFailedError.class,
                () -> new FunctionRegistryAssert(colliding).hasNoCollidingSignatures());
        assertTrue(failed.getMessage().contains(SignatureText.ofDeclaration(declaration("F", "d"))), failed.getMessage());
        assertTrue(failed.getActual().getStringRepresentation().contains("1 collision"),
                failed.getActual().getStringRepresentation());
    }

    @Test
    void aBlankDescriptionNamesTheDeclaration() {
        FunctionService blank = service(resolver("F", declaration("F", " ")));
        AssertionFailedError failed = assertThrows(AssertionFailedError.class,
                () -> new FunctionRegistryAssert(blank).hasNoBlankDescriptions());
        assertTrue(failed.getMessage().contains(SignatureText.ofDeclaration(declaration("F", " "))), failed.getMessage());
    }

    @Test
    void twoRegistriesThatDifferNameWhatIsMissingOnEachSide() {
        FunctionService left = service(resolver("F", declaration("F", "d")), resolver("OnlyLeft", declaration("OnlyLeft", "d")));
        FunctionService right = service(resolver("F", declaration("F", "d")), resolver("OnlyRight", declaration("OnlyRight", "d")));
        AssertionFailedError failed = assertThrows(AssertionFailedError.class,
                () -> new FunctionRegistryAssert(left).matches(right));
        assertTrue(failed.getMessage().contains("Missing on the right (1): [OnlyLeft (FunctionOperationAtom)]"),
                failed.getMessage());
        assertTrue(failed.getMessage().contains("Missing on the left  (1): [OnlyRight (FunctionOperationAtom)]"),
                failed.getMessage());
        new FunctionRegistryAssert(left).matches(left);
    }

    @Test
    void anUncoveredAtomAndAStaleAllowListEntryAreBothNamed() {
        FunctionService two = service(resolver("Covered", declaration("Covered", "d")),
                resolver("Uncovered", declaration("Uncovered", "d")));
        // a contract is a record: a real one, every promise waived but the one it keeps
        FunctionContract covered = coveredContract();

        new FunctionRegistryAssert(two).coversAllContracts(List.of(covered), Set.of("Uncovered (FunctionOperationAtom)"));

        AssertionFailedError uncovered = assertThrows(AssertionFailedError.class,
                () -> new FunctionRegistryAssert(two).coversAllContracts(List.of(covered), Set.of()));
        assertTrue(uncovered.getMessage().contains("Uncovered (FunctionOperationAtom)"), uncovered.getMessage());

        AssertionFailedError stale = assertThrows(AssertionFailedError.class, () -> new FunctionRegistryAssert(two)
                .coversAllContracts(List.of(covered), Set.of("Uncovered (FunctionOperationAtom)", "Covered (FunctionOperationAtom)")));
        assertTrue(stale.getMessage().contains("Stale allow-list entries (1)"), stale.getMessage());
    }

    static FunctionContract coveredContract() {
        Builder builder = FunctionContract.of("Covered");
        for (FunctionContract.Promise promise : FunctionContract.Promise.values()) {
            if (promise != FunctionContract.Promise.RESULT) {
                builder.waive(promise, "registry test");
            }
        }
        return builder.value("Covered(1)", "1").build();
    }
}
