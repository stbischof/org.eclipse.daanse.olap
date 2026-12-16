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

import org.eclipse.daanse.olap.api.element.Property;
import org.eclipse.daanse.olap.xmla.connector.discover.csdl.DefaultTypeMapper;
import org.eclipse.daanse.olap.xmla.connector.discover.csdl.TypeMapper;
import org.eclipse.daanse.xmla.model.csdl.v2.edm.EdmFactory;
import org.eclipse.daanse.xmla.model.csdl.v2.edm.TEntityProperty;
import org.junit.jupiter.api.Test;

/**
 * What a level of a catalog that is not read from columns contributes to the metadata document: the kind
 * of value its keys hold, not text by assumption.
 */
class LevelKeyTypeInCsdlTest {

    private final TypeMapper types = new DefaultTypeMapper();

    private String typeOf(Property.Datatype keyType) {
        TEntityProperty property = EdmFactory.eINSTANCE.createTEntityProperty();
        types.apply(property, keyType);
        return String.valueOf(property.getType());
    }

    @Test
    void keysThatHoldNumbersAreNotWrittenAsText() {
        assertThat(typeOf(Property.Datatype.TYPE_INTEGER)).isNotEqualTo(typeOf(Property.Datatype.TYPE_STRING));
        assertThat(typeOf(Property.Datatype.TYPE_NUMERIC)).isNotEqualTo(typeOf(Property.Datatype.TYPE_STRING));
    }

    @Test
    void keysThatHoldADateOrATimeSayWhichOne() {
        assertThat(typeOf(Property.Datatype.TYPE_DATE)).isNotEqualTo(typeOf(Property.Datatype.TYPE_STRING));
        assertThat(typeOf(Property.Datatype.TYPE_TIME)).isNotEqualTo(typeOf(Property.Datatype.TYPE_DATE));
    }

    @Test
    void aLevelThatSaysNothingIsWrittenAsText() {
        assertThat(typeOf(Property.Datatype.TYPE_OTHER)).isEqualTo(typeOf(Property.Datatype.TYPE_STRING));
    }
}
