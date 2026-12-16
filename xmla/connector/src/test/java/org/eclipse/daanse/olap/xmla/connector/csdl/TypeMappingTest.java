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

import java.util.Optional;

import org.eclipse.daanse.olap.aggregator.AvgAggregator;
import org.eclipse.daanse.olap.aggregator.CountAggregator;
import org.eclipse.daanse.olap.aggregator.DistinctCountAggregator;
import org.eclipse.daanse.olap.aggregator.MaxAggregator;
import org.eclipse.daanse.olap.aggregator.MinAggregator;
import org.eclipse.daanse.olap.aggregator.SumAggregator;
import org.eclipse.daanse.olap.api.DataTypeJdbc;
import org.eclipse.daanse.olap.api.element.Property;
import org.eclipse.daanse.olap.xmla.connector.discover.csdl.DefaultTypeMapper;
import org.eclipse.daanse.olap.xmla.connector.discover.csdl.TypeMapper;
import org.eclipse.daanse.xmla.model.csdl.v2.edm.EDMSimpleType;
import org.eclipse.daanse.xmla.model.csdl.v2.edm.EdmFactory;
import org.eclipse.daanse.xmla.model.csdl.v2.edm.TEntityProperty;
import org.junit.jupiter.api.Test;

/** Which type a client is told to read a column or a measure as. */
class TypeMappingTest {

    private final TypeMapper types = new DefaultTypeMapper();

    private String memberPropertyType(Property.Datatype datatype) {
        TEntityProperty property = EdmFactory.eINSTANCE.createTEntityProperty();
        types.apply(property, datatype);
        return String.valueOf(property.getType());
    }

    @Test
    void aMemberPropertyBecomesTheEdmTypeThatHoldsIt() {
        assertThat(memberPropertyType(Property.Datatype.TYPE_STRING))
                .isEqualTo("String");
        assertThat(memberPropertyType(Property.Datatype.TYPE_NUMERIC))
                .isEqualTo("Decimal");
        assertThat(memberPropertyType(Property.Datatype.TYPE_INTEGER))
                .isEqualTo("Int64");
        assertThat(memberPropertyType(Property.Datatype.TYPE_LONG))
                .isEqualTo("Int64");
        assertThat(memberPropertyType(Property.Datatype.TYPE_BOOLEAN))
                .isEqualTo("Boolean");
        assertThat(memberPropertyType(Property.Datatype.TYPE_DATE))
                .isEqualTo("DateTime");
    }

    @Test
    void theTextOfADeclaredDatatypeNamesAnEdmTypeOrNoneAtAll() {
        assertThat(types.stringEdmType("Integer")).get().extracting(TypeMapper.EdmType::type)
                .isEqualTo(EDMSimpleType.INT64);
        assertThat(types.stringEdmType("NUMERIC")).get().extracting(TypeMapper.EdmType::type)
                .isEqualTo(EDMSimpleType.DECIMAL);
        assertThat(types.stringEdmType("String")).get().extracting(TypeMapper.EdmType::type)
                .isEqualTo(EDMSimpleType.STRING);
        assertThat(types.stringEdmType("Wombat")).isEmpty();
        assertThat(types.stringEdmType(null)).isEmpty();
    }

    @Test
    void howAMeasureRollsUpDecidesWhatItIsWorthReadingAs() {
        assertThat(types.measureType("count", Optional.empty()).type()).isEqualTo(EDMSimpleType.INT64);
        assertThat(types.measureType("distinct-count", Optional.empty()).type()).isEqualTo(EDMSimpleType.INT64);
        assertThat(types.measureType("sum", Optional.empty()).type()).isEqualTo(EDMSimpleType.DECIMAL);
        assertThat(types.measureType("listagg", Optional.empty()).type()).isEqualTo(EDMSimpleType.STRING);
    }

    @Test
    void anAverageIsExactOnlyWhereItsSourceIsExact() {
        TypeMapper.EdmType exact = types.stringEdmType("NUMERIC").orElseThrow();
        TypeMapper.EdmType whole = types.stringEdmType("Integer").orElseThrow();

        assertThat(types.measureType("avg", Optional.of(exact)).type()).isEqualTo(EDMSimpleType.DECIMAL);
        assertThat(types.measureType("avg", Optional.of(whole)).type()).isEqualTo(EDMSimpleType.DOUBLE);
        assertThat(types.measureType("avg", Optional.empty()).type()).isEqualTo(EDMSimpleType.DOUBLE);
    }

    @Test
    void theSmallestAndLargestValueKeepTheTypeOfTheirSource() {
        TypeMapper.EdmType date = types.stringEdmType("Date").orElseThrow();

        assertThat(types.measureType("min", Optional.of(date)).type()).isEqualTo(EDMSimpleType.DATE_TIME);
        assertThat(types.measureType("max", Optional.of(date)).type()).isEqualTo(EDMSimpleType.DATE_TIME);
        assertThat(types.measureType("min", Optional.empty()).type()).isEqualTo(EDMSimpleType.DECIMAL);
    }

    @Test
    void everyAggregatorOfTheEngineIsKnownByTheNameItCarries() {
        assertThat(types.measureType(SumAggregator.INSTANCE.getName(), Optional.empty()).type())
                .isEqualTo(EDMSimpleType.DECIMAL);
        assertThat(types.measureType(CountAggregator.INSTANCE.getName(), Optional.empty()).type())
                .isEqualTo(EDMSimpleType.INT64);
        assertThat(types.measureType(DistinctCountAggregator.INSTANCE.getName(), Optional.empty()).type())
                .isEqualTo(EDMSimpleType.INT64);
        assertThat(types.measureType(AvgAggregator.INSTANCE.getName(), Optional.empty()).type())
                .isEqualTo(EDMSimpleType.DOUBLE);
        assertThat(types.measureType(MinAggregator.INSTANCE.getName(), Optional.empty()).type())
                .isEqualTo(EDMSimpleType.DECIMAL);
        assertThat(types.measureType(MaxAggregator.INSTANCE.getName(), Optional.empty()).type())
                .isEqualTo(EDMSimpleType.DECIMAL);
    }

    @Test
    void sayingTheTypeWasSetMeansTheTypeWasSet() {
        TEntityProperty property = EdmFactory.eINSTANCE.createTEntityProperty();

        assertThat(types.applyFromDatatypeProperty(property, "Integer")).isTrue();
        assertThat(property.getType()).isNotNull();
    }

    @Test
    void aTextThatNamesNoTypeSetsNoneAndSaysSo() {
        TEntityProperty property = EdmFactory.eINSTANCE.createTEntityProperty();

        assertThat(types.applyFromDatatypeProperty(property, "Wombat")).isFalse();
        assertThat(types.applyFromDatatypeProperty(property, Integer.valueOf(3))).isFalse();
        assertThat(property.getType()).isNull();
    }

    @Test
    void aMeasureReadFromAColumnTakesTheTypeOfThatColumn() {
        assertThat(types.forMeasure(Optional.of(DataTypeJdbc.VARCHAR)).orElseThrow().type())
                .isEqualTo(EDMSimpleType.STRING);
        assertThat(types.forMeasure(Optional.of(DataTypeJdbc.INTEGER)).orElseThrow().type())
                .isEqualTo(EDMSimpleType.INT64);
        assertThat(types.forMeasure(Optional.empty())).isEmpty();
    }
}
