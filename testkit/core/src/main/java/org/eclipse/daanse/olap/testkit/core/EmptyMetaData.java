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

import java.util.Locale;
import java.util.Optional;

import org.eclipse.daanse.olap.api.element.MetaData;
import org.eclipse.daanse.olap.api.element.OlapElement.LocalizedProperty;

/**
 * Metadata without any entry, carried by every fake element, for example {@code EmptyMetaData.INSTANCE.size()}.
 */
final class EmptyMetaData implements MetaData {

    static final EmptyMetaData INSTANCE = new EmptyMetaData();

    private EmptyMetaData() {
    }

    @Override
    public Optional<String> getLocalized(LocalizedProperty prop, Locale locale) {
        return Optional.empty();
    }

    @Override
    public Object get(String key) {
        return null;
    }

    @Override
    public Integer size() {
        return 0;
    }
}
