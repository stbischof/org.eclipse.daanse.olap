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
package org.eclipse.daanse.olap.common;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.eclipse.daanse.olap.api.ContextConfig;
import org.eclipse.daanse.olap.api.tabular.TableView;
import org.junit.jupiter.api.Test;

/**
 * Every getter of the configuration reads the key ConfigConstants gives it, with that key's default, and asks
 * the supplier anew on every call.
 */
class ConfigGettersTest {

    static String constantOf(String getter) {
        return getter.replaceAll("([a-z0-9])([A-Z])", "$1_$2").toUpperCase(Locale.ROOT);
    }

    static Object constant(String name) throws ReflectiveOperationException {
        Field field = ConfigConstants.class.getField(name);
        return field.get(null);
    }

    static List<Method> getters() {
        List<Method> getters = new ArrayList<>();
        for (Method method : ContextConfig.class.getMethods()) {
            if (method.getParameterCount() == 0 && method.getDeclaringClass() == ContextConfig.class) {
                getters.add(method);
            }
        }
        return getters;
    }

    @Test
    void eachGetterReadsItsOwnKeyAndAnswersItsOwnDefault() throws Exception {
        List<String> asked = new ArrayList<>();
        Map<String, Object> recording = new HashMap<>() {
            @Override
            public Object get(Object key) {
                asked.add(String.valueOf(key));
                return null;
            }
        };
        ContextConfig config = new MapContextConfig(() -> recording);

        List<Method> getters = getters();
        assertThat(getters).isNotEmpty();
        for (Method getter : getters) {
            asked.clear();
            Object answer = getter.invoke(config);
            String constant = constantOf(getter.getName());
            assertThat(asked).as("key read by %s", getter.getName()).containsExactly((String) constant(constant));
            Object dflt = constant(constant + "_DEFAULT_VALUE");
            // an enum default (a TimeUnit) is kept as its constant's name, the table view as its setting's value
            Object shown = answer instanceof TableView view ? view.settingValue()
                    : answer instanceof Enum<?> e && dflt instanceof String ? e.name() : answer;
            assertThat(shown).as("default of %s", getter.getName()).isEqualTo(dflt);
        }
    }

    @Test
    void theSupplierIsAskedOnEveryCallSoAChangeWorksAtOnce() {
        @SuppressWarnings("unchecked")
        Map<String, Object>[] current = new Map[] { Map.of() };
        int[] calls = { 0 };
        ContextConfig config = new MapContextConfig(() -> {
            calls[0]++;
            return current[0];
        });

        assertThat(config.caseSensitive()).isEqualTo(ConfigConstants.CASE_SENSITIVE_DEFAULT_VALUE);
        current[0] = Map.of(ConfigConstants.CASE_SENSITIVE, !ConfigConstants.CASE_SENSITIVE_DEFAULT_VALUE);
        assertThat(config.caseSensitive()).isEqualTo(!ConfigConstants.CASE_SENSITIVE_DEFAULT_VALUE);
        assertThat(calls[0]).isEqualTo(2);
    }
}
