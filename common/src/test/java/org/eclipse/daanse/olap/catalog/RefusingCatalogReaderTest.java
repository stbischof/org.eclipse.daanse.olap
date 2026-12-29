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
package org.eclipse.daanse.olap.catalog;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Array;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;

import org.eclipse.daanse.olap.api.catalog.CatalogReader;
import org.junit.jupiter.api.Test;

/**
 * A reader that overrides nothing refuses every method of the interface by name, and never answers null.
 */
class RefusingCatalogReaderTest {

    static final class Probe extends AbstractRefusingCatalogReader {
    }

    @Test
    void everyMethodNotOverriddenIsRefusedByNameAndNeverAnswersNull() throws Exception {
        Probe probe = new Probe();
        List<String> wrong = new ArrayList<>();
        int asked = 0;
        for (Method method : CatalogReader.class.getMethods()) {
            if (method.isDefault() || Modifier.isStatic(method.getModifiers())) {
                continue;
            }
            asked++;
            Object[] arguments = new Object[method.getParameterCount()];
            Class<?>[] types = method.getParameterTypes();
            for (int i = 0; i < types.length; i++) {
                // a primitive gets its zero, anything else null
                arguments[i] = types[i].isPrimitive() ? Array.get(Array.newInstance(types[i], 1), 0) : null;
            }
            try {
                Object answer = method.invoke(probe, arguments);
                wrong.add(method.getName() + " answered " + answer);
            } catch (InvocationTargetException e) {
                Throwable cause = e.getCause();
                String expected = "Probe." + method.getName() + " is not implemented by the provider";
                if (!(cause instanceof UnsupportedOperationException) || !expected.equals(cause.getMessage())) {
                    wrong.add(method.getName() + " threw " + cause);
                }
            }
        }
        assertThat(asked).isPositive();
        assertThat(wrong).isEmpty();
    }
}
