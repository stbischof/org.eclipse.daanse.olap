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
 */
package org.eclipse.daanse.olap.xmla.connector.discover.csdl;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import org.eclipse.daanse.olap.api.element.Catalog;

/**
 * The default name mangling: strip what CSDL forbids and keep a per-document
 * map so the same source name always yields the same identifier, and two
 * different ones never collide.
 */
public class CsdlNamesImpl implements CsdlNames {

    /** The identifier every source name has been given, so that asking twice gives one answer. */
    private final Map<String, String> givenTo = new HashMap<>();

    /** The identifiers already handed out, so that two source names never get the same one. */
    private final Set<String> handedOut = new HashSet<>();

    @Override
    public String namespaceOf(Catalog catalog) {
        return identifierOf(catalog.getName());
    }

    @Override
    public String encode(String rawName) {
        return identifierOf(rawName);
    }

    private String identifierOf(String rawName) {
        return givenTo.computeIfAbsent(rawName, raw -> notHandedOutYet(mangled(raw)));
    }

    /**
     * The wanted identifier, or the next one free: a second source name that mangles to the same
     * text gets a number, so a reference inside the document resolves to the one column it means.
     */
    private String notHandedOutYet(String wanted) {
        String candidate = wanted;
        for (int next = 2; !handedOut.add(candidate); next++) {
            candidate = wanted + "_" + next;
        }
        return candidate;
    }

    /**
     * What CSDL allows: a letter or an underscore, then letters, digits and underscores. Brackets
     * fall away, everything else CSDL does not allow becomes an underscore, and a name that would
     * start with a digit gets one in front of it.
     */
    private static String mangled(String name) {
        StringBuilder text = new StringBuilder(name.length());
        for (int i = 0; i < name.length(); i++) {
            char sign = name.charAt(i);
            if (sign == '[' || sign == ']') {
                continue;
            }
            text.append(isAllowed(sign) ? sign : '_');
        }
        if (text.isEmpty() || Character.isDigit(text.charAt(0))) {
            text.insert(0, '_');
        }
        return text.toString();
    }

    private static boolean isAllowed(char sign) {
        return sign == '_' || sign >= 'a' && sign <= 'z' || sign >= 'A' && sign <= 'Z'
                || sign >= '0' && sign <= '9';
    }
}
