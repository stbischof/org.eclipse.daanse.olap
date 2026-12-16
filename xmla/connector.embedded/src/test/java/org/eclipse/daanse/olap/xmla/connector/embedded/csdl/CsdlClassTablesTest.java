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
package org.eclipse.daanse.olap.xmla.connector.embedded.csdl;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Locale;
import java.util.Optional;

import org.eclipse.daanse.olap.api.tabular.TableView;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.testkit.world.World;
import org.eclipse.daanse.olap.xmla.connector.discover.csdl.CsdlEmitterImpl;
import org.eclipse.daanse.olap.xmla.connector.discover.csdl.CsdlRequest;
import org.eclipse.daanse.olap.xmla.connector.discover.csdl.CsdlVersion;
import org.eclipse.daanse.olap.xmla.connector.discover.csdl.LocalePolicy;
import org.eclipse.daanse.xmla.model.csdl.v2.edm.EntitySetType;
import org.eclipse.daanse.xmla.model.csdl.v2.edm.TAssociation;
import org.eclipse.daanse.xmla.model.csdl.v2.edm.TEntityType;
import org.eclipse.daanse.xmla.model.csdl.v2.edm.TSchema;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * The document of a cube shown as a table per member class: the oyster beds of the Sylt shallows, each bed of a
 * shallow, the shallows a table of their own.
 */
class CsdlClassTablesTest {

    private static World beds;

    @BeforeAll
    static void start() {
        beds = World.of(Olap.catalog("Sylt").cube("Oysters", c -> c
                .dimension("Bed", d -> d.hierarchy(h -> h.level("Shallow").level("Bed")))
                .measure("Dozens"))
                .build(), store -> store
                        .fact("Oysters").at("Bed", "Königshafen", "List Nord").value("Dozens", 120).add()
                        .fact("Oysters").at("Bed", "Rantumbecken", "Rantum Süd").value("Dozens", 45).add());
    }

    @AfterAll
    static void stop() {
        beds.close();
    }

    private static TSchema emitted(TableView view) {
        return new CsdlEmitterImpl().emit(beds.reader(), new CsdlRequest(CsdlVersion.V2_0, Optional.of("Oysters"),
                new LocalePolicy.FromConnection(Locale.US), view));
    }

    private static TEntityType entity(TSchema schema, String name) {
        return schema.getEntityType().stream().filter(type -> name.equals(type.getName())).findFirst()
                .orElseThrow(() -> new AssertionError("no entity " + name));
    }

    @Test
    void aClassIsAnEntityOfItsOwnWithoutHierarchiesAndRefersToTheClassAboveIt() {
        TSchema schema = emitted(TableView.CLASS_TABLES);
        assertThat(schema.getEntityContainer().get(0).getEntitySet()).extracting(EntitySetType::getName)
                .containsExactly("Shallow", "Bed", "Oysters", "Measures");
        TEntityType bed = entity(schema, "Bed");
        assertThat(bed.getProperty()).extracting(p -> p.getName()).containsExactly("Bed2", "UniqueName", "Shallow");
        assertThat(bed.getBiEntityType() == null ? null : bed.getBiEntityType().getHierarchy()).isNullOrEmpty();
        TAssociation reference = schema.getAssociation().stream()
                .filter(a -> a.getReferentialConstraint() != null).findFirst().orElseThrow();
        assertThat(reference.getReferentialConstraint().getDependent().getPropertyRef().get(0).getName())
                .isEqualTo("Shallow");
        assertThat(reference.getReferentialConstraint().getPrincipal().getPropertyRef().get(0).getName())
                .isEqualTo("Shallow2");
        assertThat(bed.getNavigationProperty()).hasSize(1);
    }

    @Test
    void theViewsAreNeverMixedInOneDocument() {
        assertThat(emitted(TableView.DIMENSION_TABLES).getEntityContainer().get(0).getEntitySet())
                .extracting(EntitySetType::getName).containsExactly("Bed", "Oysters", "Measures");
    }
}
