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
package org.eclipse.daanse.olap.xmla.connector.csdl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;

import org.eclipse.daanse.olap.api.element.Catalog;
import org.eclipse.daanse.olap.xmla.connector.discover.csdl.CsdlNames;
import org.eclipse.daanse.olap.xmla.connector.discover.csdl.CsdlNamesImpl;
import org.junit.jupiter.api.Test;

/** How a name of the model becomes an identifier a CSDL document may carry. */
class CsdlNameTest {

    /** What CSDL allows as a simple identifier: a letter or underscore, then letters, digits or underscores. */
    private static final String A_CSDL_IDENTIFIER = "[A-Za-z_][A-Za-z0-9_]*";

    private final CsdlNames names = new CsdlNamesImpl();

    @Test
    void bracketsFallAwayAndADotOrASpaceBecomesAnUnderscore() {
        assertThat(names.encode("[Store].[City]")).isEqualTo("Store_City");
        assertThat(names.encode("[Unit Count]")).isEqualTo("Unit_Count");
        assertThat(names.encode("plain")).isEqualTo("plain");
    }

    @Test
    void theNamespaceIsTheCatalog() {
        Catalog catalog = mock(Catalog.class);
        when(catalog.getName()).thenReturn("Shop");

        assertThat(names.namespaceOf(catalog)).isEqualTo("Shop");
    }

    @Test
    void twoNamesThatDifferGiveTwoIdentifiersThatDiffer() {
        List<String> encoded = List.of(names.encode("[A.B]"), names.encode("[A_B]"), names.encode("[A B]"));

        assertThat(encoded).doesNotHaveDuplicates();
    }

    @Test
    void everyIdentifierIsOneCsdlAccepts() {
        assertThat(names.encode("[1x]")).matches(A_CSDL_IDENTIFIER);
        assertThat(names.encode("[a-b]")).matches(A_CSDL_IDENTIFIER);
        assertThat(names.encode("[Maß]")).matches(A_CSDL_IDENTIFIER);
    }
}
