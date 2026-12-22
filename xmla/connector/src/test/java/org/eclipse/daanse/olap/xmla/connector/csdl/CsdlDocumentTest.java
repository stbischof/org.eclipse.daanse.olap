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

import org.eclipse.daanse.olap.xmla.connector.discover.csdl.CsdlDocuments;
import org.eclipse.daanse.xmla.model.csdl.v2.bi.BiFactory;
import org.eclipse.daanse.xmla.model.csdl.v2.bi.BiPackage;
import org.eclipse.daanse.xmla.model.csdl.v2.bi.TEntityContainer;
import org.eclipse.daanse.xmla.model.csdl.v2.edm.EdmFactory;
import org.eclipse.daanse.xmla.model.csdl.v2.edm.EdmPackage;
import org.eclipse.daanse.xmla.model.csdl.v2.edm.EntityContainerType;
import org.eclipse.daanse.xmla.model.csdl.v2.edm.TEntityType;
import org.eclipse.daanse.xmla.model.csdl.v2.edm.TSchema;
import org.junit.jupiter.api.Test;

/**
 * Turning a schema into the document that travels inside one column of a rowset row.
 */
class CsdlDocumentTest {

    /** A catalog whose name carries a letter no plain byte holds. */
    private static final String CATALOG = "Maß";

    private static TSchema schema() {
        TSchema schema = EdmFactory.eINSTANCE.createTSchema();
        schema.setNamespace(CATALOG);
        EntityContainerType container = EdmFactory.eINSTANCE.createEntityContainerType();
        container.setName(CATALOG);
        TEntityContainer bi = BiFactory.eINSTANCE.createTEntityContainer();
        bi.setCaption("Sales");
        container.setBiEntityContainer(bi);
        schema.getEntityContainer().add(container);
        TEntityType entityType = EdmFactory.eINSTANCE.createTEntityType();
        entityType.setName("Store");
        schema.getEntityType().add(entityType);
        return schema;
    }

    @Test
    void theDocumentCarriesNoDeclarationOfItsOwn() {
        assertThat(CsdlDocuments.asString(schema())).doesNotContain("<?xml");
    }

    @Test
    void bothVocabulariesAreDeclaredInTheDocument() {
        String document = CsdlDocuments.asString(schema());

        assertThat(document).contains(EdmPackage.eNS_URI).contains(BiPackage.eNS_URI);
    }

    /** DAX Studio compares the names of the entity types and keys with their prefix. */
    @Test
    void theElementsOfEdmCarryNoPrefixAndThoseOfBiKeepTheirs() {
        String document = CsdlDocuments.asString(schema());

        assertThat(document).contains("<Schema ").contains("xmlns=\"" + EdmPackage.eNS_URI + "\"")
                .contains("<EntityType Name=\"Store\"").contains("<bi:EntityContainer Caption=\"Sales\"")
                .doesNotContain("edm:");
    }

    @Test
    void aLetterOutsidePlainTextSurvivesTheWriting() {
        assertThat(CsdlDocuments.asString(schema())).contains(CATALOG);
    }

    @Test
    void writingTheSameSchemaTwiceGivesTheSameDocument() {
        TSchema schema = schema();

        assertThat(CsdlDocuments.asString(schema)).isEqualTo(CsdlDocuments.asString(schema));
    }
}
