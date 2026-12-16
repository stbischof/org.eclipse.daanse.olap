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
import java.util.Map;
import java.util.Optional;

import org.eclipse.daanse.olap.api.element.Member;

import org.eclipse.daanse.xmla.model.csdl.v2.edm.EdmFactory;
import org.eclipse.daanse.xmla.model.csdl.v2.edm.TDocumentation;
import org.eclipse.daanse.xmla.model.csdl.v2.edm.TEntityProperty;
import org.eclipse.daanse.xmla.model.csdl.v2.edm.TEntityType;
import org.eclipse.daanse.xmla.model.csdl.v2.edm.TText;
import org.eclipse.emf.ecore.util.FeatureMapUtil;

/**
 * An entity type that holds measures (a measure group's table or the table of the measures), and the lookup from a
 * measure back to the property that carries it.
 * <p>
 * KPIs need that lookup: a KPI's value is a measure, and it must attach to the
 * property that measure became.
 */
public class MeasuresEntity {

    private static EdmFactory edmFactory = EdmFactory.eINSTANCE;

    private final TEntityType edmEntityType;
    private final org.eclipse.daanse.xmla.model.csdl.v2.bi.TEntityType biEntityType;
    private final Map<String, TEntityProperty> byMeasure = new HashMap<>();

    public MeasuresEntity(TEntityType edmEntityType,
            org.eclipse.daanse.xmla.model.csdl.v2.bi.TEntityType biEntityType) {
        this.edmEntityType = edmEntityType;
        this.biEntityType = biEntityType;
    }

    /** Notes that {@code property} carries {@code measure}. */
    public void register(Member measure, TEntityProperty property) {
        byMeasure.put(measure.getUniqueName(), property);
    }

    /** The property that carries the measure of that unique name, as MDX writes it. */
    public Optional<TEntityProperty> propertyOfMeasure(String uniqueName) {
        return Optional.ofNullable(byMeasure.get(uniqueName));
    }

    public Optional<TEntityProperty> resolveMeasureProperty(String value) {
        return edmEntityType.getProperty().stream().filter(p -> p.getName().equals(value)).findAny();
    }
    public void setEdmDocumentation(TEntityProperty anchor, String description) {
        TDocumentation documentation = edmFactory.createTDocumentation();
        TText summary = edmFactory.createTText();
        summary.getMixed().add(FeatureMapUtil.createRawTextEntry(description));
        documentation.setSummary(summary);
        anchor.setDocumentation(documentation);
    }

    public org.eclipse.daanse.xmla.model.csdl.v2.bi.TEntityType biEntityType() {
        return biEntityType;
    }

    public TEntityType edmEntityType() {
        return edmEntityType;
    }

}
