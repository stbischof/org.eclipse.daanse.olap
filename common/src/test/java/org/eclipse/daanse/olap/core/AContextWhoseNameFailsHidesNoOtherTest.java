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
package org.eclipse.daanse.olap.core;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import org.eclipse.daanse.olap.api.Context;
import org.junit.jupiter.api.Test;

/**
 * A context whose name cannot be read, as one whose catalog the model refuses,
 * is not served, and the contexts bound before and after it still are. It used
 * to make every later rebuild of the valid list throw, which hid all the
 * catalogs bound after it.
 */
class AContextWhoseNameFailsHidesNoOtherTest {

    @Test
    void theContextsBoundAroundABrokenOneAreServed() {
        BasicContextGroup group = new BasicContextGroup();
        Context<?> before = named("Before");
        Context<?> broken = mock(Context.class);
        when(broken.getName()).thenThrow(new IllegalStateException("the catalog is refused"));
        Context<?> after = named("FoodMart");

        group.bindContext(before);
        group.bindContext(broken);
        group.bindContext(after);

        assertThat(group.getValidContexts()).containsExactly(before, after);
    }

    @Test
    void contextsOfOneNameAreNotServedButTheOthersAre() {
        BasicContextGroup group = new BasicContextGroup();
        Context<?> first = named("Accounting");
        Context<?> second = named("Accounting");
        Context<?> other = named("FoodMart");

        group.bindContext(first);
        group.bindContext(second);
        group.bindContext(other);

        assertThat(group.getValidContexts()).containsExactly(other);
    }

    @Test
    void aContextWithoutANameIsNotServed() {
        BasicContextGroup group = new BasicContextGroup();
        Context<?> nameless = named(null);
        Context<?> other = named("FoodMart");

        group.bindContext(nameless);
        group.bindContext(other);

        assertThat(group.getValidContexts()).containsExactly(other);
    }

    private static Context<?> named(String name) {
        Context<?> context = mock(Context.class);
        when(context.getName()).thenReturn(name);
        return context;
    }
}
