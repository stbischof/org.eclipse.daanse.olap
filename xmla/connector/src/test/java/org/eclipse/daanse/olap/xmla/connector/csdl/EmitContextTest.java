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
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Locale;
import java.util.Optional;

import org.eclipse.daanse.olap.api.catalog.CatalogReader;
import org.eclipse.daanse.olap.api.element.Catalog;
import org.eclipse.daanse.olap.xmla.connector.discover.csdl.CsdlEmitException;
import org.eclipse.daanse.olap.xmla.connector.discover.csdl.CsdlNamesImpl;
import org.eclipse.daanse.olap.xmla.connector.discover.csdl.CsdlRequest;
import org.eclipse.daanse.olap.xmla.connector.discover.csdl.CsdlVersion;
import org.eclipse.daanse.olap.xmla.connector.discover.csdl.DefaultTypeMapper;
import org.eclipse.daanse.olap.xmla.connector.discover.csdl.EmitContext;
import org.eclipse.daanse.olap.xmla.connector.discover.csdl.LocalePolicy;
import org.eclipse.daanse.olap.xmla.connector.discover.csdl.MeasuresEntity;
import org.eclipse.daanse.xmla.model.csdl.v2.bi.BiFactory;
import org.eclipse.daanse.xmla.model.csdl.v2.edm.EdmFactory;
import org.eclipse.daanse.xmla.model.csdl.v2.edm.TEntityProperty;
import org.eclipse.daanse.xmla.model.csdl.v2.edm.TEntityType;
import org.eclipse.daanse.xmla.model.csdl.v2.edm.TSchema;
import org.junit.jupiter.api.Test;

/** What the emitters share while they fill one document: the names in it and the types already in it. */
class EmitContextTest {

    private static final String ENTITY = "Store";

    private static EmitContext contextOver(TSchema schema) {
        Catalog catalog = mock(Catalog.class);
        when(catalog.getName()).thenReturn("Shop");
        CatalogReader reader = mock(CatalogReader.class);
        when(reader.getCatalog()).thenReturn(catalog);
        CsdlRequest request = new CsdlRequest(CsdlVersion.V2_0, Optional.of("Sales"),
                new LocalePolicy.ServerDefault(Locale.ENGLISH));
        return new EmitContext(new CsdlNamesImpl(), new DefaultTypeMapper(), request, reader, schema);
    }

    private static TSchema schemaWithOneEntityType() {
        TSchema schema = EdmFactory.eINSTANCE.createTSchema();
        schema.setNamespace("Shop");
        TEntityType entityType = EdmFactory.eINSTANCE.createTEntityType();
        entityType.setName(ENTITY);
        schema.getEntityType().add(entityType);
        return schema;
    }

    @Test
    void anEntityTypeAlreadyInTheDocumentIsFoundByItsName() {
        TSchema schema = schemaWithOneEntityType();

        assertThat(contextOver(schema).entityType(ENTITY).getName()).isEqualTo(ENTITY);
    }

    @Test
    void anEntityTypeThatIsNotThereFailsWithAMessageNamingIt() {
        EmitContext context = contextOver(schemaWithOneEntityType());

        assertThatThrownBy(() -> context.entityType("Warehouse")).isInstanceOf(CsdlEmitException.class)
                .hasMessageContaining("Warehouse");
    }

    @Test
    void aQualifiedNameIsTheNamespaceOfTheCatalogAndTheEntity() {
        assertThat(contextOver(schemaWithOneEntityType()).qualified(ENTITY)).isEqualTo("Shop." + ENTITY);
    }

    @Test
    void aMeasurePropertyIsLookedUpExactly() {
        TEntityType measuresType = EdmFactory.eINSTANCE.createTEntityType();
        TEntityProperty amount = EdmFactory.eINSTANCE.createTEntityProperty();
        amount.setName("Measures_Amount");
        measuresType.getProperty().add(amount);
        MeasuresEntity measures = new MeasuresEntity(measuresType, BiFactory.eINSTANCE.createTEntityType());

        assertThat(measures.resolveMeasureProperty("Measures_Amount")).containsSame(amount);
        assertThat(measures.resolveMeasureProperty("measures_amount")).isEmpty();
        assertThat(measures.resolveMeasureProperty("[Measures].[Amount]")).isEmpty();
    }
}
