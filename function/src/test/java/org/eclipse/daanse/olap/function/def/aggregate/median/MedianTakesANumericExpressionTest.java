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
package org.eclipse.daanse.olap.function.def.aggregate.median;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.eclipse.daanse.mdx.model.api.expression.operation.FunctionOperationAtom;
import org.eclipse.daanse.olap.api.function.FunctionMetaData;
import org.eclipse.daanse.olap.api.function.FunctionResolver;
import org.eclipse.daanse.olap.function.services.standard.StandardFunctions;
import org.junit.jupiter.api.Test;

/** The metadata of Median name its second parameter a numeric expression, not a percentile. */
class MedianTakesANumericExpressionTest {

    @Test
    void theSecondParameterIsANumericExpression() {
        List<FunctionResolver> resolvers = StandardFunctions.standard().getResolvers(new FunctionOperationAtom("Median"));
        assertThat(resolvers).isNotEmpty();
        FunctionMetaData metaData = resolvers.get(0).getRepresentativeFunctionMetaDatas().get(0);

        assertThat(metaData.parameters()).hasSize(2);
        assertThat(metaData.parameters()[1].name()).hasValue("Numeric Expression");
        assertThat(metaData.parameters()[1].description().orElse("")).doesNotContainIgnoringCase("percentile");
    }
}
