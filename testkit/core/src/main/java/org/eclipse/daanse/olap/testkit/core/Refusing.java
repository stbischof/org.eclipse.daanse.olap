/*
 * Copyright (c) 2026 Contributors to the Eclipse Foundation.
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 */
package org.eclipse.daanse.olap.testkit.core;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.Map;

/**
 * An interface implementation that answers the named methods and refuses every other one with
 * an {@link UnsupportedOperationException} naming the method, for example
 * {@code Refusing.proxy(Statement.class, "fake statement", Map.of("getId", args -> 1L))}.
 */
final class Refusing {

    @FunctionalInterface
    interface Answer {
        Object answer(Object[] args) throws Throwable;
    }

    private Refusing() {
    }

    static <T> T proxy(Class<T> type, String label, Map<String, Answer> answers) {
        InvocationHandler handler = (proxy, method, args) -> {
            Object[] arguments = args == null ? new Object[0] : args;
            if (method.getDeclaringClass() == Object.class) {
                return objectMethod(proxy, method, arguments, label);
            }
            Answer answer = answers.get(method.getName());
            if (answer != null) {
                return answer.answer(arguments);
            }
            if (method.isDefault()) {
                return InvocationHandler.invokeDefault(proxy, method, args);
            }
            throw refused(type, method.getName(), label);
        };
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] { type }, handler));
    }

    static UnsupportedOperationException refused(Class<?> type, String method, String label) {
        return new UnsupportedOperationException(type.getSimpleName() + "." + method + " is not answered by " + label);
    }

    private static Object objectMethod(Object proxy, Method method, Object[] args, String label) {
        return switch (method.getName()) {
        case "equals" -> proxy == args[0];
        case "hashCode" -> System.identityHashCode(proxy);
        default -> label;
        };
    }
}
