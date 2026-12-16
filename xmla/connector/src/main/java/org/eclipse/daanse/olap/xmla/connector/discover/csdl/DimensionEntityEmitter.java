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

import java.util.Optional;
import java.util.function.Consumer;

import org.eclipse.daanse.olap.api.tabular.CubeTable;
import org.eclipse.daanse.olap.api.element.Dimension;
import org.eclipse.daanse.olap.api.element.OlapElement;
import org.eclipse.daanse.xmla.model.csdl.v2.bi.TEntitySet;
import org.eclipse.daanse.xmla.model.csdl.v2.edm.EntityContainerType;
import org.eclipse.daanse.xmla.model.csdl.v2.edm.EntitySetType;
import org.eclipse.daanse.xmla.model.csdl.v2.edm.TDocumentation;
import org.eclipse.daanse.xmla.model.csdl.v2.edm.TText;
import org.eclipse.emf.ecore.util.FeatureMapUtil;

/**
 * The EDM entity set of each table of a cube: a dimension's or a measure group's.
 */
public class DimensionEntityEmitter {

    void emitTableEntity(EntityContainerType container, CubeTable table, EmitContext ctx) {
        EntitySetType entitySet = ctx.edm().createEntitySetType();
        entitySet.setName(table.csdlName());
        entitySet.setEntityType(ctx.qualified(table.csdlName()));
        TEntitySet biEntitySet = ctx.bi().createTEntitySet();
        Optional<Dimension> dimension = table.dimension();
        if (table.hidden() || dimension.map(ctx::isHiddenByPerspective).orElse(false)) {
            biEntitySet.setHidden(true);
        }
        if (table.memberClass().isPresent()) {
            // a class's table is named for the class, with the dimension where another one has a class of the name
            attachDocumentation(entitySet::setDocumentation, table.memberClass().get(), ctx);
            if (!table.csdlName().equals(table.name())) {
                biEntitySet.setCaption(table.name());
            }
        } else if (dimension.isPresent()) {
            attachDocumentation(entitySet::setDocumentation, dimension.get(), ctx);
            // The words the model chose, as every other caption of this connector is read: the identifier is not
            // something to show a client.
            Dimension dim = dimension.get();
            biEntitySet.setCaption(dim.getCaption() == null ? table.name() : dim.getCaption());
        } else if (table.measureGroup().isPresent()) {
            biEntitySet.setCaption(table.measureGroup().get().getCaption());
        } else if (!table.csdlName().equals(table.name())) {
            biEntitySet.setCaption(table.name());
        }
        // the name DAX writes as the reference a client keeps, beside the caption it shows, as SSAS writes both
        if (!table.csdlName().equals(table.name()) || dimension.isPresent()) {
            biEntitySet.setReferenceName(table.name());
        }
        entitySet.setBiEntitySet(biEntitySet);
        container.getEntitySet().add(entitySet);
    }

    void attachDocumentation(Consumer<TDocumentation> slot, OlapElement el, EmitContext ctx) {
        String desc = el.getDescription();
        if (desc == null || desc.isBlank()) {
            return;
        }
        TDocumentation doc = ctx.edm().createTDocumentation();
        TText summary = ctx.edm().createTText();
        summary.getMixed().add(FeatureMapUtil.createRawTextEntry(firstLine(desc)));
        doc.setSummary(summary);
        if (!firstLine(desc).equals(desc.strip())) {
            TText longDesc = ctx.edm().createTText();
            longDesc.getMixed().add(FeatureMapUtil.createRawTextEntry(desc));
            doc.setLongDescription(longDesc);
        }
        slot.accept(doc);
    }

    private String firstLine(String desc) {
        if (desc == null)
            return null;
        return desc.split("\n", 2)[0];
    }
}
