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
package org.eclipse.daanse.olap.metadata;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.eclipse.daanse.olap.findings.FindingException;
import org.eclipse.daanse.olap.knowledge.CatalogKnowledge.ElementType;
import org.eclipse.daanse.olap.knowledge.CatalogKnowledge.Target;
import org.eclipse.daanse.olap.knowledge.CatalogKnowledge.Text;
import org.eclipse.daanse.olap.metadata.model.CatalogDef;
import org.junit.jupiter.api.Test;

/** A catalog carries what is written about it, and its builder checks that the knowledge names its cubes. */
class ACatalogCarriesItsKnowledgeTest {

    static final Target CATALOG = Target.catalog("Schools");

    @Test
    void theCatalogCarriesItsKnowledgeAndChecksItsCubes() {
        CatalogDef catalog = Olap.catalog("Schools").cube("Pupils", c -> c
                .dimension("School", d -> d.hierarchy(h -> h.level("Kind")))
                .measure("Pupils"))
                .knowledge(k -> k.text(new Text("handbook", "Handbook", "chapter", "en", "Figures."), CATALOG))
                .build();

        assertThat(catalog.knowledge().texts()).extracting(Text::id).containsExactly("handbook");
        assertThatThrownBy(() -> Olap.catalog("Schools").cube("Pupils", c -> c
                .dimension("School", d -> d.hierarchy(h -> h.level("Kind")))
                .measure("Pupils"))
                .knowledge(k -> k.text(new Text("note", "Note", null, "en", "x"),
                        Target.in("Teachers", ElementType.MEASURE, "[Measures].[Teachers]")))
                .build()).isInstanceOf(FindingException.class).hasMessageContaining("cube Teachers");
    }
}
