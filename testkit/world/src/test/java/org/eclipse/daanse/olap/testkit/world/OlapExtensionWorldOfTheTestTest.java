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
package org.eclipse.daanse.olap.testkit.world;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/** The world a test works in is the one the extension started, never the description it was registered with. */
class OlapExtensionWorldOfTheTestTest {

    private static final String TOTAL = "SELECT {[Measures].[Amount]} ON 0 FROM [Sales]";

    private static final World DESCRIPTION = Shop.world();

    @RegisterExtension
    static OlapExtension olap = OlapExtension.of(DESCRIPTION);

    @Test
    void theTestWorksInTheWorldOfTheExtension(World world) {
        assertThat(world).isNotSameAs(DESCRIPTION).isSameAs(olap.world());
        assertThatMdx(world.run(TOTAL)).values(70);
    }

    @Test
    void theDescriptionRefusesToStartAWorldOfItsOwnAndSaysWhereToTakeOne() {
        assertThatIllegalStateException().isThrownBy(() -> DESCRIPTION.run(TOTAL))
                .withMessageContaining("void test(World world)").withMessageContaining("olap.world()");
        assertThatIllegalStateException().isThrownBy(DESCRIPTION::connection);
    }
}
