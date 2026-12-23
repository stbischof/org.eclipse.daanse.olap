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
package org.eclipse.daanse.olap.result;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import org.eclipse.daanse.olap.api.result.Property;
import org.junit.jupiter.api.Test;

/**
 * The extensions are the standard properties that olap4j does not know, per kind, in the order of their names.
 */
class PropertyImplTest {

    @Test
    void theMemberExtensionsAreSortedAndNoneIsAnOlap4jProperty() {
        List<String> names = new ArrayList<>(PropertyImpl.MEMBER_EXTENSIONS.keySet());
        assertThat(names).isNotEmpty().isSorted();
        for (Property.StandardMemberProperty standard : Property.StandardMemberProperty.values()) {
            assertThat(names).doesNotContain(standard.getName());
        }
        for (Property extension : PropertyImpl.MEMBER_EXTENSIONS.values()) {
            assertThat(extension.getType()).isEqualTo(Property.TypeFlag.MEMBER_TYPE_FLAG);
            assertThat(extension.getDatatype()).isNotNull();
        }
    }

    @Test
    void theCellExtensionsAreSortedAndNoneIsAnOlap4jProperty() {
        List<String> names = new ArrayList<>(PropertyImpl.CELL_EXTENSIONS.keySet());
        assertThat(names).isNotEmpty().isSorted();
        for (Property.StandardCellProperty standard : Property.StandardCellProperty.values()) {
            assertThat(names).doesNotContain(standard.getName());
        }
        for (Property extension : PropertyImpl.CELL_EXTENSIONS.values()) {
            assertThat(extension.getType()).isEqualTo(Property.TypeFlag.CELL_TYPE_FLAG);
            assertThat(extension.getDatatype()).isNotNull();
        }
    }

    @Test
    void anExtensionAnswersWithTheNameOfItsProperty() {
        Set<String> all = PropertyImpl.MEMBER_EXTENSIONS.keySet();
        for (String name : all) {
            assertThat(PropertyImpl.MEMBER_EXTENSIONS.get(name).getName()).isEqualTo(name);
        }
    }
}
