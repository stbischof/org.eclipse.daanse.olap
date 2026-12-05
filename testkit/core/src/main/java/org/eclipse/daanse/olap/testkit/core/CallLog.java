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

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;

import org.eclipse.daanse.olap.api.query.Segment;
import org.eclipse.daanse.olap.api.element.OlapElement;
import org.eclipse.daanse.olap.api.evaluator.Evaluator;

/**
 * Calls written as readable text such as {@code getMemberChildren([Geo].[Geo].[DE])}, for example
 * {@code log.add("getMemberParent", member)}.
 */
final class CallLog {

    private final List<String> calls = Collections.synchronizedList(new ArrayList<>());

    void add(String method, Object... args) {
        calls.add(method + Arrays.stream(args).map(CallLog::render).collect(Collectors.joining(", ", "(", ")")));
    }

    List<String> calls() {
        synchronized (calls) {
            return List.copyOf(calls);
        }
    }

    long count(String method) {
        return calls().stream().filter(call -> call.startsWith(method + "(")).count();
    }

    static String render(Object arg) {
        if (arg == null) {
            return "null";
        }
        if (arg instanceof OlapElement element) {
            return element.getUniqueName();
        }
        if (arg instanceof Segment segment) {
            StringBuilder text = new StringBuilder();
            segment.toString(text);
            return text.toString();
        }
        if (arg instanceof Evaluator) {
            return "evaluator";
        }
        if (arg instanceof Collection<?> collection) {
            return collection.stream().map(CallLog::render).collect(Collectors.joining(", ", "{", "}"));
        }
        if (arg instanceof Object[] array) {
            return Arrays.stream(array).map(CallLog::render).collect(Collectors.joining(", ", "{", "}"));
        }
        return String.valueOf(arg);
    }
}
