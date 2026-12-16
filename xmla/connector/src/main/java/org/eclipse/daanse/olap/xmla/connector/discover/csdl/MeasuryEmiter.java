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

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.eclipse.daanse.olap.api.element.Cube;
import org.eclipse.daanse.olap.api.element.Dimension;
import org.eclipse.daanse.olap.api.element.Hierarchy;
import org.eclipse.daanse.olap.api.aggregator.Aggregator;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.element.StoredMeasure;
import org.eclipse.daanse.olap.api.tabular.CubeTable;
import org.eclipse.daanse.olap.api.tabular.TableMeasure;
import org.eclipse.daanse.olap.common.StandardProperty;
import org.eclipse.daanse.olap.xmla.connector.discover.csdl.TypeMapper.EdmType;
import org.eclipse.daanse.olap.xmla.connector.discover.csdl.TypeMapper.EdmType.Facets;
import org.eclipse.daanse.xmla.model.csdl.v2.bi.DefaultMeasureType;
import org.eclipse.daanse.xmla.model.csdl.v2.bi.TDisplayFolder;
import org.eclipse.daanse.xmla.model.csdl.v2.bi.TDisplayFolders;
import org.eclipse.daanse.xmla.model.csdl.v2.bi.TMeasure;
import org.eclipse.daanse.xmla.model.csdl.v2.bi.TMemberRef;
import org.eclipse.daanse.xmla.model.csdl.v2.edm.TDocumentation;
import org.eclipse.daanse.xmla.model.csdl.v2.edm.TEntityProperty;
import org.eclipse.daanse.xmla.model.csdl.v2.edm.TEntityType;
import org.eclipse.daanse.xmla.model.csdl.v2.edm.TText;
import org.eclipse.emf.ecore.util.FeatureMapUtil;

/**
 * The stored measures of a table that holds measures, as its properties.
 */
public class MeasuryEmiter {

    /**
     * The stored measures of the table and the display folders of all its measures; a calculated measure is written
     * by the emitter of the calculated ones, which says what kind of value it actually is.
     */
    public void emitMeasures(CubeTable table, MeasuresEntity entity, EmitContext ctx) {
        for (TableMeasure measure : table.measures()) { // MEA-01
            if (!measure.measure().isCalculated()) {
                entity.register(measure.measure(),
                        emitMeasureProperty(entity.edmEntityType(), measure, MeasureKind.STORED, ctx));
            }
        }
        emitDisplayFolders(entity.edmEntityType(), table, ctx);
    }

    private void emitDisplayFolders(TEntityType measuresType, CubeTable table, EmitContext ctx) {
        TDisplayFolders root = ctx.bi().createTDisplayFolders();
        Map<String, TDisplayFolder> folderByPath = new LinkedHashMap<>();

        for (TableMeasure measure : table.measures()) {
            Member member = measure.measure();
            Object df = member.getPropertyValue(StandardProperty.DISPLAY_FOLDER.getName());
            if (!(df instanceof String path) || path.isBlank()) {
                continue;
            }
            for (String assignment : path.split(";")) {
                TDisplayFolder parent = null;
                StringBuilder walked = new StringBuilder();
                for (String segment : assignment.split("[\\\\/]")) {
                    walked.append('\\').append(segment);
                    TDisplayFolder folder = folderByPath.get(walked.toString());
                    if (folder == null) {
                        folder = ctx.bi().createTDisplayFolder();
                        folder.setName(ctx.names().encode(segment));
                        folder.setCaption(segment);
                        (parent == null ? root.getDisplayFolder() : parent.getDisplayFolder()).add(folder);
                        folderByPath.put(walked.toString(), folder);
                    }
                    parent = folder;
                }
                var ref = ctx.bi().createTPropertyRef();
                ref.setName(measure.csdlName());
                parent.getPropertyRef().add(ref);
            }
        }
        if (!root.getDisplayFolder().isEmpty()) {
            measuresType.getBiEntityType().setDisplayFolders(root);
        }
    }

    /**
     * How the measure rolls up, by the name the model gives it: from the measure itself when it
     * carries an aggregator, otherwise from the property every measure answers. Asked rather than
     * tested for a type, so a client reads the same answer whoever built the catalog.
     */
    private static Optional<String> aggregateFunctionOf(Member member) {
        if (member instanceof StoredMeasure sm && sm.getAggregateFunction() != null) {
            return Optional.of(sm.getAggregateFunction());
        }
        Object value = member.getPropertyValue(StandardProperty.AGGREGATION_TYPE.getName());
        return value instanceof Aggregator found ? Optional.of(found.getName()) : Optional.empty();
    }

    private TEntityProperty emitMeasureProperty(TEntityType owner, TableMeasure measure, MeasureKind kind,
            EmitContext ctx) {
        Member member = measure.measure();
        TEntityProperty p = ctx.edm().createTEntityProperty();
        p.setName(measure.csdlName());

        Optional<String> aggName = aggregateFunctionOf(member);

        Optional<TypeMapper.EdmType> source = sourceTypeOf(member, ctx); // s. u.
        TypeMapper.EdmType type = ctx.types().measureType(aggName.orElse("None"), source);
        p.setType(type.type().getLiteral());
        applyFacets(p, type.facets());

        TMeasure bi = ctx.bi().createTMeasure();
        bi.setCaption(member.getName());
        bi.setReferenceName(member.getName());
        boolean simple = kind == MeasureKind.STORED && aggName.map(SIMPLE_AGGREGATORS::contains).orElse(false);
        bi.setIsSimpleMeasure(simple);
        if (aggName.isPresent() && !SIMPLE_AGGREGATORS.contains(aggName.get())) {
            attachDocSummary(p, "server-side aggregation: " + aggName.get(), ctx);
        }
        applyVisibility(bi, member, ctx);
        p.setBiMeasure(bi);

        owner.getProperty().add(p);
        return p;
    }

    private void attachDocSummary(TEntityProperty p, String string, EmitContext ctx) {
        TDocumentation documentation = ctx.edm().createTDocumentation();
        TText summary = ctx.edm().createTText();
        summary.getMixed().add(FeatureMapUtil.createRawTextEntry(string));
        documentation.setSummary(summary);
        p.setDocumentation(documentation);
    }

    private void applyFacets(TEntityProperty p, Facets f) {
        if (f != null) {
            p.setMaxLength(f.maxLength());
            p.setNullable(f.nullable());
            p.setPrecision(f.precision());
            p.setScale(f.scale());
            p.setUnicode(f.unicode());
            p.setFixedLength(f.fixedLength());
        }
    }

    /** Marks the measure the cube reads by default on the table that holds it. */
    void emitDefaultMeasure(Collection<MeasuresEntity> entities, Cube cube, EmitContext ctx) {
        Hierarchy measuresHierarchy = cube.getDimensions().stream().filter(Dimension::isMeasures).findFirst()
                .map(d -> d.getHierarchies().getFirst()).orElse(null);
        if (measuresHierarchy == null) {
            return;
        }
        Member def = ctx.perspectiveDefaultMeasure().orElse(measuresHierarchy.getDefaultMember());
        if (def == null || !isEmittedVisibleMeasure(def, ctx)) {
            return;
        }
        for (MeasuresEntity entity : entities) {
            Optional<TEntityProperty> property = entity.propertyOfMeasure(def.getUniqueName());
            if (property.isPresent()) {
                DefaultMeasureType dm = ctx.bi().createDefaultMeasureType();
                TMemberRef ref = ctx.bi().createTMemberRef();
                ref.setName(property.get().getName());
                dm.setMemberRef(ref);
                entity.biEntityType().setDefaultMeasure(dm);
                return;
            }
        }
    }

    private boolean isEmittedVisibleMeasure(Member def, EmitContext ctx) {
        return !def.isHidden();
    }

    private void applyVisibility(TMeasure bi, Member member, EmitContext ctx) {
        // the format travels by the hidden companion the measure is formatted by (FormatBy), as Analysis Services
        // gives it
        if (!member.isVisible() || ctx.isHiddenByPerspective(member)) {
            bi.setHidden(true);
        }
    }

    private static final Set<String> SIMPLE_AGGREGATORS = Set.of("sum", "count", "avg", "min", "max", "distinct-count");

    Optional<TypeMapper.EdmType> sourceTypeOf(Member member, EmitContext ctx) {
        Object dt = member.getPropertyValue(StandardProperty.DATATYPE.getName());
        if (dt instanceof String s) {
            return dataTypeLiteralToEdm(s, ctx);
        }
        if (member instanceof StoredMeasure sm) {
            return ctx.types().forMeasure(sm.getDataType());
        }

        return Optional.empty();
    }

    private Optional<EdmType> dataTypeLiteralToEdm(String s, EmitContext ctx) {
        return ctx.types().stringEdmType(s);
    }

    enum MeasureKind {
        STORED, CALCULATED
    }
}
