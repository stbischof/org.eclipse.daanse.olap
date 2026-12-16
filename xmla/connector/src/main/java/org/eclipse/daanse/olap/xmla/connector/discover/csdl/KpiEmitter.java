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

import java.util.List;
import java.util.Optional;

import org.eclipse.daanse.olap.api.element.Cube;
import org.eclipse.daanse.olap.api.element.KPI;
import org.eclipse.daanse.xmla.model.csdl.v2.bi.BiFactory;
import org.eclipse.daanse.xmla.model.csdl.v2.bi.KpiGoalType;
import org.eclipse.daanse.xmla.model.csdl.v2.bi.KpiStatusType;
import org.eclipse.daanse.xmla.model.csdl.v2.bi.KpiTrendType;
import org.eclipse.daanse.xmla.model.csdl.v2.bi.TDocumentation;
import org.eclipse.daanse.xmla.model.csdl.v2.bi.TKpi;
import org.eclipse.daanse.xmla.model.csdl.v2.bi.TMeasure;
import org.eclipse.daanse.xmla.model.csdl.v2.bi.TPropertyRef;
import org.eclipse.daanse.xmla.model.csdl.v2.edm.EdmFactory;
import org.eclipse.daanse.xmla.model.csdl.v2.edm.TEntityProperty;

/**
 * The KPIs of a cube as bi:Kpi elements on the measures they belong to.
 * <p>
 * CSDLBI requires both a goal and a status, and it allows only one bi:Kpi per
 * measure - so a KPI that has neither stays a plain measure, and a second KPI
 * on the same measure gets a hidden carrier of its own.
 */
public final class KpiEmitter {

    private static final String DEFAULT_STATUS_GRAPHIC = "Three Circles Colored";

    private final BiFactory bi = BiFactory.eINSTANCE;
    private final EdmFactory edm = EdmFactory.eINSTANCE;
    private final EmitContext ctx;
    private final List<MeasuresEntity> entities;
    private final MeasuresEntity fallback;
    private final DisplayFolderBuilder folders;

    /**
     * @param entities the tables that hold measures; a KPI hangs in the one holding its value
     * @param fallback the table a KPI whose value names no measure hangs in
     */
    public KpiEmitter(EmitContext ctx, List<MeasuresEntity> entities, MeasuresEntity fallback,
            DisplayFolderBuilder folders) {
        super();
        this.ctx = ctx;
        this.entities = entities;
        this.fallback = fallback;
        this.folders = folders;
    }

    public void emitKpis(Cube cube) {
        for (KPI kpi : cube.getKPIs()) {
            emitKpi(kpi);
        }
    }

    /** The table holding the measure the text names, as MDX writes its unique name. */
    private Optional<MeasuresEntity> holding(String uniqueName) {
        return uniqueName == null ? Optional.empty()
                : entities.stream().filter(e -> e.propertyOfMeasure(uniqueName.strip()).isPresent()).findFirst();
    }

    private void emitKpi(KPI kpi) {
        // The value of a KPI is an expression; where it is a measure's unique name the KPI hangs on the property of
        // that measure. An expression that names no measure finds none, and the carrier below stands in.
        MeasuresEntity measures = holding(kpi.getValue()).orElse(fallback);
        Optional<TEntityProperty> valueProp = kpi.getValue() == null ? Optional.empty()
                : measures.propertyOfMeasure(kpi.getValue().strip());
        TEntityProperty anchor = valueProp.orElseGet(() -> emitSupportMeasure(measures,
                ctx.mangle("v_" + kpi.getName() + "_Value"), getMeasureName(kpi.getValue()), kpi.getName()));
        TMeasure anchorMeasure = anchor.getBiMeasure();
        anchorMeasure.setHidden(false);
        TKpi tKpi;
        if (anchorMeasure.getKpi() != null) {
            ctx.warn("measure {} already carries a bi:Kpi, so KPI {} gets a hidden carrier of " + "its own",
                    anchor.getName(), kpi.getName());
            tKpi = anchorMeasure.getKpi();
        } else {
            tKpi = bi.createTKpi();
            anchorMeasure.setKpi(tKpi);
        }

        if (isBlank(kpi.getGoal()) || isBlank(kpi.getStatus())) {
            ctx.warn("KPI {} has no goal or status and CSDLBI requires both, so it stays a "
                    + "plain measure here; MDSCHEMA_KPIS still reports it in full", kpi.getName());
            return;
        }

        tKpi.setKpiGoal(goalOf(supportRef(measures, anchor, kpi.getGoal(), "Goal")));
        tKpi.setKpiStatus(statusOf(supportRef(measures, anchor, kpi.getStatus(), "Status")));
        if (!isBlank(kpi.getTrend())) {
            tKpi.setKpiTrend(trendOf(supportRef(measures, anchor, kpi.getTrend(), "Trend")));
            if (!isBlank(kpi.getTrendGraphic())) {
                tKpi.setTrendGraphic(kpi.getTrendGraphic());
            }
        }

        tKpi.setStatusGraphic(isBlank(kpi.getStatusGraphic()) ? DEFAULT_STATUS_GRAPHIC : kpi.getStatusGraphic());

        if (!isBlank(kpi.getDescription())) {
            TDocumentation doc = bi.createTDocumentation();
            doc.setSummary(kpi.getDescription());
            tKpi.setDocumentation(doc);
            measures.setEdmDocumentation(anchor, kpi.getDescription());
        }

        folders.forProperty(measures.biEntityType(), kpi.getDisplayFolder(), anchor.getName());
    }

    private String getMeasureName(String uniqueName) {
        return uniqueName.replaceAll("^.*[\\.\\[]([^\\]\\.]+)\\]?$", "$1");
	}

	private TPropertyRef supportRef(MeasuresEntity measures,
            TEntityProperty anchor, String measureUnicalName, String role) {
        Optional<TEntityProperty> oProp = holding(measureUnicalName)
                .flatMap(entity -> entity.propertyOfMeasure(measureUnicalName.strip()))
                .filter(found -> measures.edmEntityType().getProperty().contains(found));
        TEntityProperty prop = oProp.orElseGet(() -> emitSupportMeasure(measures,
                ctx.mangle("v_" + anchor.getName() + role), getMeasureName(measureUnicalName), role));
        TPropertyRef ref = bi.createTPropertyRef();
        ref.setName(prop.getName());
        return ref;
    }

    private TEntityProperty emitSupportMeasure(MeasuresEntity measures, String name, String referenceName,
            String caption) {
        TEntityProperty p = edm.createTEntityProperty();
        p.setName(name);
        p.setType("Double");
        TMeasure m = bi.createTMeasure();
        //m.setHidden(true);
        m.setReferenceName(referenceName);
        m.setCaption(caption);
        p.setBiMeasure(m);
        measures.edmEntityType().getProperty().add(p);
        return p;
    }

    private KpiGoalType goalOf(TPropertyRef r) {
        KpiGoalType g = bi.createKpiGoalType();
        g.setPropertyRef(r);
        return g;
    }

    private KpiStatusType statusOf(TPropertyRef r) {
        KpiStatusType s = bi.createKpiStatusType();
        s.setPropertyRef(r);
        return s;
    }

    private KpiTrendType trendOf(TPropertyRef r) {
        KpiTrendType t = bi.createKpiTrendType();
        t.setPropertyRef(r);
        return t;
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }
}