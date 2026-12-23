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

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.eclipse.daanse.mdx.model.api.expression.operation.CaseOperationAtom;
import org.eclipse.daanse.mdx.model.api.expression.operation.FunctionOperationAtom;
import org.eclipse.daanse.mdx.model.api.expression.operation.InfixOperationAtom;
import org.eclipse.daanse.mdx.model.api.expression.operation.MethodOperationAtom;
import org.eclipse.daanse.mdx.model.api.expression.operation.PlainPropertyOperationAtom;
import org.eclipse.daanse.mdx.model.api.expression.operation.PrefixOperationAtom;
import org.eclipse.daanse.olap.api.DataType;
import org.eclipse.daanse.olap.api.function.FunctionMetaData;
import org.eclipse.daanse.olap.function.core.FunctionMetaDataR;
import org.eclipse.daanse.olap.function.core.FunctionParameterR;
import org.eclipse.daanse.olap.function.core.FunctionPrinter;
import org.junit.jupiter.api.Test;

/** The example calls the kit makes up and the texts it writes for calls and declarations. */
class GeneratorAndTextTest {

    static FunctionMetaData function(String name, FunctionParameterR... parameters) {
        return FunctionMetaDataR.of(new FunctionOperationAtom(name), "d", DataType.NUMERIC, parameters);
    }

    @Test
    void requiredParametersComeInOrderTrailingOptionalsStayOutARepeatGroupComesWholeTwice() {
        FunctionMetaData plain = function("F", FunctionParameterR.param(DataType.SET),
                FunctionParameterR.param(DataType.NUMERIC), FunctionParameterR.param(DataType.STRING).asOptional());
        assertArrayEquals(new DataType[] { DataType.SET, DataType.NUMERIC }, ExampleCallGenerator.argumentsFor(plain));

        FunctionMetaData grouped = function("G", FunctionParameterR.param(DataType.LOGICAL).repeatable(1),
                FunctionParameterR.param(DataType.NUMERIC).repeatable(1));
        assertArrayEquals(new DataType[] { DataType.LOGICAL, DataType.NUMERIC, DataType.LOGICAL, DataType.NUMERIC },
                ExampleCallGenerator.argumentsFor(grouped));
    }

    @Test
    void eachKindOfAtomHasItsCallShape() {
        assertEquals("F(a, b)", ExampleCallGenerator.mdxShapeOf(function("F"), "a", "b"));
        assertEquals("a.M(b)", ExampleCallGenerator.mdxShapeOf(
                FunctionMetaDataR.of(new MethodOperationAtom("M"), "d", DataType.NUMERIC), "a", "b"));
        assertEquals("a.P", ExampleCallGenerator.mdxShapeOf(
                FunctionMetaDataR.of(new PlainPropertyOperationAtom("P"), "d", DataType.NUMERIC), "a"));
        assertEquals("a + b", ExampleCallGenerator.mdxShapeOf(
                FunctionMetaDataR.of(new InfixOperationAtom("+"), "d", DataType.NUMERIC), "a", "b"));
        assertEquals("- a", ExampleCallGenerator.mdxShapeOf(
                FunctionMetaDataR.of(new PrefixOperationAtom("-"), "d", DataType.NUMERIC), "a"));
        IllegalArgumentException refused = assertThrows(IllegalArgumentException.class,
                () -> ExampleCallGenerator.mdxShapeOf(
                        FunctionMetaDataR.of(new CaseOperationAtom("_CaseTest"), "d", DataType.NUMERIC), "a"));
        assertTrue(refused.getMessage().contains("hand-written contract"));
    }

    @Test
    void callsAndDeclarationsReadAsThePrinterWritesThemSortedOnePerLine() {
        FunctionMetaData f = function("F", FunctionParameterR.param(DataType.SET));
        FunctionMetaData g = function("A", FunctionParameterR.param(DataType.NUMERIC));
        assertEquals(FunctionPrinter.getSignature(f), SignatureText.ofDeclaration(f));
        assertEquals(FunctionPrinter.getSignature(new FunctionOperationAtom("F"), DataType.UNKNOWN,
                new DataType[] { DataType.SET }), SignatureText.ofCall(new FunctionOperationAtom("F"),
                        new DataType[] { DataType.SET }));

        String both = SignatureText.ofDeclarations(List.of(f, g));
        assertEquals(List.of(SignatureText.ofDeclaration(g), SignatureText.ofDeclaration(f)),
                List.of(both.split(System.lineSeparator())));
        assertEquals("a" + System.lineSeparator() + "b", SignatureText.lines(List.of("b", "a")));
        assertEquals("", SignatureText.ofDeclarations(List.of()));
    }

    @Test
    void anAtomIsNamedWithItsKind() {
        assertEquals("F (FunctionOperationAtom)", SignatureText.ofAtom(new FunctionOperationAtom("F")));
        assertEquals("M (MethodOperationAtom)", SignatureText.ofAtom(new MethodOperationAtom("M")));
        assertEquals("P (PlainPropertyOperationAtom)", SignatureText.ofAtom(new PlainPropertyOperationAtom("P")));
        assertEquals("+ (InfixOperationAtom)", SignatureText.ofAtom(new InfixOperationAtom("+")));
    }
}
