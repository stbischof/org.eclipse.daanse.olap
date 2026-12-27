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
package org.eclipse.daanse.olap.execution;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.lang.reflect.Array;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

import org.eclipse.daanse.olap.api.catalog.CatalogReader;
import org.eclipse.daanse.olap.api.execution.Execution;
import org.eclipse.daanse.olap.api.execution.ExecutionContext;
import org.eclipse.daanse.olap.api.execution.ExecutionMetadata;
import org.junit.jupiter.api.Test;

/**
 * Every method of the catalog reader, called through the wrapper, runs inside the context of the execution and
 * passes its arguments and its answer through untouched - checked over all methods by reflection.
 */
class ExecutionCatalogReaderWrapperTest {

    @Test
    void everyMethodRunsInTheExecutionsContextAndPassesThrough() throws Exception {
        ExecutionContext context = ExecutionContext.root(Optional.empty(), ExecutionMetadata.empty());
        Execution execution = mock(Execution.class);
        when(execution.asContext()).thenReturn(context);
        List<String> outside = new ArrayList<>();
        Object[] lastArgs = new Object[1];
        Object[] lastAnswer = new Object[1];
        CatalogReader delegate = mock(CatalogReader.class, invocation -> {
            if (ExecutionContext.currentOrNull() != context) {
                outside.add(invocation.getMethod().getName());
            }
            lastArgs[0] = invocation.getArguments();
            Object answer = sample(invocation.getMethod().getReturnType());
            lastAnswer[0] = answer;
            return answer;
        });
        CatalogReader wrapper = new ExecutionCatalogReaderWrapper(execution, "test", delegate);

        int called = 0;
        for (Method method : CatalogReader.class.getMethods()) {
            if (Modifier.isStatic(method.getModifiers()) || method.isDefault()) {
                continue;
            }
            Object[] args = Arrays.stream(method.getParameterTypes()).map(ExecutionCatalogReaderWrapperTest::sample)
                    .toArray();
            Object answer;
            try {
                answer = method.invoke(wrapper, args);
            } catch (InvocationTargetException e) {
                throw new AssertionError(method.getName() + " threw", e.getCause());
            }
            called++;
            assertThat((Object[]) lastArgs[0]).as(method.getName() + " arguments").containsExactly(args);
            if (method.getReturnType() != void.class) {
                if (method.getReturnType().isPrimitive()) {
                    assertThat(answer).as(method.getName() + " answer").isEqualTo(lastAnswer[0]);
                } else {
                    assertThat(answer).as(method.getName() + " answer").isSameAs(lastAnswer[0]);
                }
            }
        }
        assertThat(called).isGreaterThan(30);
        assertThat(outside).as("delegate calls outside the execution's context").isEmpty();
    }

    @Test
    void aMissingPartIsRefusedByName() {
        CatalogReader delegate = mock(CatalogReader.class);
        Execution execution = mock(Execution.class);
        assertThatThrownBy(() -> new ExecutionCatalogReaderWrapper(null, "test", delegate))
                .isInstanceOf(NullPointerException.class).hasMessageContaining("execution");
        assertThatThrownBy(() -> new ExecutionCatalogReaderWrapper(execution, "test", null))
                .isInstanceOf(NullPointerException.class).hasMessageContaining("delegate");
    }

    /** A value of the type: a fresh mock for an interface, else something plain. */
    private static Object sample(Class<?> type) {
        if (type == void.class) {
            return null;
        }
        if (type == boolean.class || type == Boolean.class) {
            return true;
        }
        if (type == int.class || type == Integer.class) {
            return 7;
        }
        if (type == long.class || type == Long.class) {
            return 7L;
        }
        if (type == double.class || type == Double.class) {
            return 7.0;
        }
        if (type == String.class) {
            return "seven";
        }
        if (type == Optional.class) {
            return Optional.of("seven");
        }
        if (type == List.class) {
            return new ArrayList<>(List.of("seven"));
        }
        if (type.isArray()) {
            return Array.newInstance(type.getComponentType(), 1);
        }
        if (type.isEnum()) {
            return type.getEnumConstants()[0];
        }
        if (type.isInterface() || !Modifier.isFinal(type.getModifiers())) {
            try {
                return mock(type);
            } catch (RuntimeException e) {
                return null;
            }
        }
        return null;
    }
}
