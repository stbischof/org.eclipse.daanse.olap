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

import java.math.BigInteger;
import java.util.Objects;

import org.eclipse.daanse.olap.api.element.Cube;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.tabular.CubeTable;
import org.eclipse.daanse.olap.api.tabular.TableMeasure;
import org.eclipse.daanse.olap.api.element.NamedSet;
import org.eclipse.daanse.olap.common.StandardProperty;
import org.eclipse.daanse.xmla.model.csdl.v2.bi.BiFactory;
import org.eclipse.daanse.xmla.model.csdl.v2.bi.TMeasure;
import org.eclipse.daanse.xmla.model.csdl.v2.edm.EdmFactory;
import org.eclipse.daanse.xmla.model.csdl.v2.edm.TEntityProperty;

/**
 * The calculated measures of a cube, and the named sets it has to leave out.
 * <p>
 * A named set has no CSDL form, so MDSCHEMA_SETS stays the only channel for
 * those.
 */
public final class CalculatedMeasureEmitter {

    private final BiFactory bi = BiFactory.eINSTANCE;
    private final EdmFactory edm = EdmFactory.eINSTANCE;
    private final EmitContext ctx;
    private final TypeMapper typeMapper;
    private final MeasuresEntity measures;
    private final DisplayFolderBuilder folders;

    public CalculatedMeasureEmitter(EmitContext ctx, TypeMapper typeMapper, MeasuresEntity measures,
            DisplayFolderBuilder folders) {
        super();
        this.ctx = ctx;
        this.typeMapper = typeMapper;
        this.measures = measures;
        this.folders = folders;
    }

    /** The calculated measures the table holds. */
    public void emit(CubeTable table) {
        for (TableMeasure measure : table.measures()) {
            if (measure.measure().isCalculated()) {
                emitCalculatedMeasure(measure);
            }
        }
    }

    /** A named set has no CSDL form; MDSCHEMA_SETS stays the channel for them. */
    public void noteNamedSets(Cube cube) {
        NamedSet[] sets = cube.getNamedSets();
        if (sets != null && sets.length > 0) {
            ctx.debug("{} named set(s) have no CSDL form; MDSCHEMA_SETS stays the channel for " + "them", sets.length);
        }
    }

    private void emitCalculatedMeasure(TableMeasure measure) {
        Member member = measure.measure();
        TEntityProperty p = edm.createTEntityProperty();
        p.setName(measure.csdlName());

        Object datatype = member.getPropertyValue(StandardProperty.DATATYPE.getName());
        boolean typed = typeMapper.applyFromDatatypeProperty(p, datatype);

        TMeasure m = bi.createTMeasure();
        m.setIsSimpleMeasure(false);
        if (!typed) {
            p.setType("Decimal");
            p.setPrecision(BigInteger.valueOf(19));
            p.setScale(BigInteger.valueOf(4));
            m.setActualType("Variant");
        }
        m.setReferenceName(member.getName());
        if (!Objects.equals(member.getCaption(), member.getName())) {
            m.setCaption(member.getCaption());
        }
        if (!member.isVisible() || ctx.isHiddenByPerspective(member)) {
            m.setHidden(true);
        }

        p.setBiMeasure(m);
        measures.edmEntityType().getProperty().add(p);
        measures.register(member, p);

        Object folder = member.getPropertyValue(StandardProperty.DISPLAY_FOLDER.getName());
        if (folder instanceof String df && !df.isBlank()) {
            folders.forProperty(measures.biEntityType(), df, p.getName());
        }
    }
}