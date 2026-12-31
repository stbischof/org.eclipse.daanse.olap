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
package org.eclipse.daanse.olap.itests.provider.core.parameter;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;

import org.eclipse.daanse.olap.api.Parameter;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.model.ValueKind;
import org.eclipse.daanse.olap.testkit.world.OlapExtension;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/**
 * A parameter of the catalog has a default, may be set when it is modifiable, and is read from MDX.
 *
 * <pre>
 * Product    Revenue   Cost
 * ├─ Tea       100       60
 * └─ Mug        40        -
 * Threshold = 50, modifiable;  Fixed = [Measures].[Cost] * 2, not modifiable
 * Over = IIf(Revenue &gt; ParamRef("Threshold"), 1, 0)
 * </pre>
 */
class CatalogParameterTest {

    static final String OVER = "WITH MEMBER [Measures].[Over]"
            + " AS IIf([Measures].[Revenue] > ParamRef(\"Threshold\"), 1, 0) "
            + "SELECT {[Measures].[Over]} ON 0, [Product].[Product].[Product].Members ON 1 FROM [Sales]";

    @RegisterExtension
    static OlapExtension olap = OlapExtension.of(World.of(Olap.catalog("Shop")
            .parameter("Threshold", ValueKind.NUMERIC, "50", true)
            .parameter("Fixed", ValueKind.NUMERIC, "[Measures].[Cost] * 2", false)
            .cube("Sales", c -> c
                    .dimension("Product", d -> d.hierarchy(h -> h.level("Product")))
                    .measure("Revenue").measure("Cost"))
            .build(), store -> store
                    .fact("Sales").at("Product", "Tea").value("Revenue", 100).value("Cost", 60).add()
                    .fact("Sales").at("Product", "Mug").value("Revenue", 40).add()));

    static Parameter parameter(World world, String name) {
        for (Parameter parameter : world.connection().getCatalog().getParameters()) {
            if (parameter.getName().equals(name)) {
                return parameter;
            }
        }
        throw new IllegalArgumentException("No parameter " + name);
    }

    @Test
    void theDefaultAppliesUntilTheParameterIsSet(World world) {
        Parameter threshold = parameter(world, "Threshold");

        assertThatMdx(world.run(OVER)).cell("Mug", "Over").hasValue(0);
        threshold.setValue(30);
        try {
            assertThatMdx(world.run(OVER)).cell("Mug", "Over").hasValue(1);
        } finally {
            threshold.unsetValue();
        }
    }

    @Test
    void aParameterThatIsNotModifiableRefusesAValueNamingItself(World world) {
        Parameter fixed = parameter(world, "Fixed");

        assertThatThrownBy(() -> fixed.setValue(1)).hasMessageContaining("Fixed");
    }
}
