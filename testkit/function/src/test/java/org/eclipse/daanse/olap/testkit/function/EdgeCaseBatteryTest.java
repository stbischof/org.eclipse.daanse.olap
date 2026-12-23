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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.eclipse.daanse.mdx.model.api.expression.operation.FunctionOperationAtom;
import org.eclipse.daanse.olap.api.DataType;
import org.eclipse.daanse.olap.api.function.FunctionMetaData;
import org.eclipse.daanse.olap.function.core.FunctionMetaDataR;
import org.eclipse.daanse.olap.function.core.FunctionParameterR;
import org.junit.jupiter.api.Test;

/**
 * The probes the battery makes for a known overload: per position NULL and the fixed foreign categories, one probe
 * below minArity when there is a minimum, one above maxArity when the arity is bounded.
 */
class EdgeCaseBatteryTest {

    static List<String> labels(FunctionMetaData metaData) {
        return EdgeCaseBattery.forMetaData(metaData).stream().map(EdgeCaseBattery.Probe::label).toList();
    }

    @Test
    void eachPositionGetsNullAndItsForeignCategories() {
        FunctionMetaData f = FunctionMetaDataR.of(new FunctionOperationAtom("F"), "d", DataType.NUMERIC,
                FunctionParameterR.param(DataType.SET), FunctionParameterR.param(DataType.NUMERIC));
        List<String> labels = labels(f);

        assertTrue(labels.containsAll(List.of("arg#0 = <" + DataType.NULL.getPrettyName() + ">",
                "arg#0 = <" + DataType.MEMBER.getPrettyName() + ">", "arg#0 = <" + DataType.TUPLE.getPrettyName() + ">",
                "arg#1 = <" + DataType.NULL.getPrettyName() + ">", "arg#1 = <" + DataType.STRING.getPrettyName() + ">",
                "arg#1 = <" + DataType.SET.getPrettyName() + ">")), labels.toString());
        assertTrue(labels.contains("arity 1 (one below minArity)"), labels.toString());
        assertTrue(labels.contains("arity 3 (one above maxArity)"), labels.toString());
        assertEquals(8, labels.size(), labels.toString());
    }

    @Test
    void noProbeBelowAMinimumOfZeroAndAnOptionalParameterStillBoundsTheArity() {
        FunctionMetaData optional = FunctionMetaDataR.of(new FunctionOperationAtom("G"), "d", DataType.NUMERIC,
                FunctionParameterR.param(DataType.NUMERIC).asOptional());
        List<String> labels = labels(optional);
        assertTrue(labels.stream().noneMatch(label -> label.contains("below minArity")), labels.toString());
        assertTrue(labels.contains("arity 2 (one above maxArity)"), labels.toString());
    }

    @Test
    void anUnboundedArityHasNoProbeAboveIt() {
        FunctionMetaData repeated = FunctionMetaDataR.of(new FunctionOperationAtom("H"), "d", DataType.NUMERIC,
                FunctionParameterR.param(DataType.NUMERIC).repeatable(1));
        List<String> labels = labels(repeated);
        assertTrue(labels.stream().noneMatch(label -> label.contains("above maxArity")), labels.toString());
        assertEquals(1, EdgeCaseBattery.arityViolations(repeated).size());
    }
}
