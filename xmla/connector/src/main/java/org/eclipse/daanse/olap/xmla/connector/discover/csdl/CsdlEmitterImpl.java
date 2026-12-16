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

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

import org.eclipse.daanse.olap.api.catalog.CatalogReader;
import org.eclipse.daanse.olap.api.element.Catalog;
import org.eclipse.daanse.olap.api.element.Cube;
import org.eclipse.daanse.olap.api.element.Property;
import org.eclipse.daanse.olap.api.tabular.CubeTable;
import org.eclipse.daanse.olap.api.tabular.CubeTables;
import org.eclipse.daanse.olap.api.tabular.TableColumn;
import org.eclipse.daanse.olap.api.tabular.TableKind;
import org.eclipse.daanse.olap.api.tabular.TableMeasure;
import org.eclipse.daanse.olap.api.tabular.TableRelationship;
import org.eclipse.daanse.xmla.model.csdl.v2.bi.BiFactory;
import org.eclipse.daanse.xmla.model.csdl.v2.bi.BiPackage;
import org.eclipse.daanse.xmla.model.csdl.v2.bi.TEntityContainer;
import org.eclipse.daanse.xmla.model.csdl.v2.bi.TCompareOptions;
import org.eclipse.daanse.xmla.model.csdl.v2.bi.TCrossFilteringWithinTable;
import org.eclipse.daanse.xmla.model.csdl.v2.bi.TEncourageIsEmptyDAXFunctionUsage;
import org.eclipse.daanse.xmla.model.csdl.v2.bi.TEntityType;
import org.eclipse.daanse.xmla.model.csdl.v2.bi.TFiveStateKPIRange;
import org.eclipse.daanse.xmla.model.csdl.v2.bi.TGroupByValidation;
import org.eclipse.daanse.xmla.model.csdl.v2.bi.TMeasure;
import org.eclipse.daanse.xmla.model.csdl.v2.bi.TModelCapabilities;
import org.eclipse.daanse.xmla.model.csdl.v2.bi.TPropertyRefs;
import org.eclipse.daanse.xmla.model.csdl.v2.bi.TQueryAggregateUsage;
import org.eclipse.daanse.xmla.model.csdl.v2.edm.EdmFactory;
import org.eclipse.daanse.xmla.model.csdl.v2.edm.EntityContainerType;
import org.eclipse.daanse.xmla.model.csdl.v2.edm.TEntityKeyElement;
import org.eclipse.daanse.xmla.model.csdl.v2.edm.TEntityProperty;
import org.eclipse.daanse.xmla.model.csdl.v2.edm.TPropertyRef;
import org.eclipse.daanse.xmla.model.csdl.v2.edm.TSchema;
import org.eclipse.emf.ecore.EStructuralFeature;
import org.eclipse.emf.ecore.util.BasicExtendedMetaData;

/**
 * The one implementation of {@link CsdlEmitter}.
 * <p>
 * It writes the tables of the cube in the view of its dimensions ({@link CubeTables}, the names DAX writes too):
 * a dimension's table with its columns and hierarchies, a measure group's with its measures, the relationships of
 * the groups to the dimensions, the KPIs on their measures, with an {@link EmitContext} carrying the shared state.
 */
public class CsdlEmitterImpl implements CsdlEmitter {

    private static EdmFactory edmFactory = EdmFactory.eINSTANCE;

    /**
     * The attribute {@code bi:Version} of the schema, made up once, by metadata of its own: the shared
     * {@code ExtendedMetaData.INSTANCE} registers a package it makes up before it gives it its document root, so an
     * emitter on another thread that asks in between would find a package without one.
     */
    private static final EStructuralFeature VERSION = new BasicExtendedMetaData().demandFeature(BiPackage.eNS_URI,
            "Version", false);
    private static BiFactory biFactory = BiFactory.eINSTANCE;

    @Override
    public TSchema emit(CatalogReader reader, CsdlRequest req) {
        Optional<String> oPerspective = req.perspective();
        if (oPerspective.isEmpty()) {
            throw new CsdlEmitException("perspective is absent in requers");
        }
        String cubeName = oPerspective.get();
        // PERSPECTIVE_NAME names a cube; the engine knows no perspectives yet
        Optional<Cube> oCube = reader.getCubes().stream().filter(c -> cubeName.equals(c.getName())).findFirst();
        if (oCube.isEmpty()) {
            throw new CsdlEmitException("Cube is absent");
        }
        Catalog catalog = reader.getCatalog();
        Cube cube = oCube.get();
        CsdlNames names = new CsdlNamesImpl();
        TypeMapper types = new DefaultTypeMapper();
        TSchema schema = edmFactory.createTSchema();
        schema.setNamespace(names.namespaceOf(catalog));
        schema.getAnyAttribute().add(VERSION, req.version().number());
        EntityContainerType container = edmFactory.createEntityContainerType();
        container.setName(names.namespaceOf(catalog));
        TEntityContainer biContainer = biFactory.createTEntityContainer();
        // the catalog's own name, as SSAS writes it, not its mangled identifier
        biContainer.setCaption(catalog.getName());
        // The language tag, which is what a culture is; the display name of the locale is prose.
        biContainer.setCulture(req.localePolicy().locale().toLanguageTag());
        // names compare ignoring case, as DAX compares them
        TCompareOptions compare = biFactory.createTCompareOptions();
        compare.setIgnoreCase(true);
        biContainer.setCompareOptions(compare);
        biContainer.setModelCapabilities(capabilities());
        container.setBiEntityContainer(biContainer);
        schema.getEntityContainer().add(container);
        EmitContext ctx = new EmitContext(names, types, req, reader, schema);
        DisplayFolderBuilder folders = new DisplayFolderBuilder();
        HierarchyEmitter hierarchyEmitter = new HierarchyEmitter(ctx, types, folders);
        MeasuryEmiter measuryEmiter = new MeasuryEmiter();
        DimensionEntityEmitter tableEmitter = new DimensionEntityEmitter();
        CubeTables tables = CubeTables.of(reader, cube, req.view());
        List<MeasuresEntity> measureEntities = new ArrayList<>();
        MeasuresEntity measuresTable = null;
        for (CubeTable table : tables.tables()) {
            org.eclipse.daanse.xmla.model.csdl.v2.edm.TEntityType edmEntityType = edmFactory.createTEntityType();
            TEntityType biEntityType = biFactory.createTEntityType();
            edmEntityType.setBiEntityType(biEntityType);
            edmEntityType.setName(table.csdlName());
            emitKey(edmEntityType, table);
            tableEmitter.emitTableEntity(container, table, ctx);
            schema.getEntityType().add(edmEntityType);
            hierarchyEmitter.emitColumns(table, edmEntityType);
            if (table.kind() == TableKind.DIMENSION) {
                hierarchyEmitter.emitDimension(table.dimension().orElseThrow(), table, edmEntityType, biEntityType);
            } else if (table.kind() == TableKind.MEMBER_CLASS) {
                // a class has no hierarchy of its own: its levels are tables of their own
                hierarchyEmitter.emitContents(table.dimension().orElseThrow(), biEntityType);
            } else {
                MeasuresEntity entity = new MeasuresEntity(edmEntityType, biEntityType);
                measuryEmiter.emitMeasures(table, entity, ctx);
                new CalculatedMeasureEmitter(ctx, types, entity, folders).emit(table);
                emitFormatStrings(table, entity, types);
                measureEntities.add(entity);
                if (table.kind() == TableKind.MEASURES) {
                    measuresTable = entity;
                }
            }
        }
        measuryEmiter.emitDefaultMeasure(measureEntities, cube, ctx);
        if (measuresTable != null) {
            new KpiEmitter(ctx, measureEntities, measuresTable, folders).emitKpis(cube);
            new CalculatedMeasureEmitter(ctx, types, measuresTable, folders).noteNamedSets(cube);
        }
        AssociationEmitter associationEmitter = new AssociationEmitter(ctx);
        for (TableRelationship relationship : tables.relationships()) {
            associationEmitter.emit(relationship, tables);
        }
        return schema;
    }

    /**
     * What the model can do, as Analysis Services says it of a multidimensional cube, except that the groups a query
     * asks for are not checked against the attributes' relationships: the server stays permissive there.
     */
    private static TModelCapabilities capabilities() {
        TModelCapabilities capabilities = biFactory.createTModelCapabilities();
        capabilities.setCrossFilteringWithinTable(TCrossFilteringWithinTable.ALWAYS);
        capabilities.setGroupByValidation(TGroupByValidation.RELAXED);
        capabilities.setQueryAggregateUsage(TQueryAggregateUsage.DISCOURAGE);
        capabilities.setFiveStateKPIRange(TFiveStateKPIRange._1);
        capabilities.setEncourageIsEmptyDAXFunctionUsage(TEncourageIsEmptyDAXFunctionUsage.TRUE);
        return capabilities;
    }

    /** A measure with a format is formatted by a hidden measure of its table that gives the format (FormatBy). */
    private static void emitFormatStrings(CubeTable table, MeasuresEntity entity, TypeMapper types) {
        for (TableMeasure measure : table.measures()) {
            if (measure.formatBy().isEmpty()) {
                continue;
            }
            TableMeasure.FormatString format = measure.formatBy().get();
            TEntityProperty companion = edmFactory.createTEntityProperty();
            companion.setName(format.csdlName());
            types.apply(companion, Property.Datatype.TYPE_STRING);
            TMeasure biCompanion = biFactory.createTMeasure();
            biCompanion.setHidden(true);
            biCompanion.setReferenceName(format.name());
            companion.setBiMeasure(biCompanion);
            entity.edmEntityType().getProperty().add(companion);
            entity.propertyOfMeasure(measure.measure().getUniqueName()).map(p -> p.getBiMeasure())
                    .ifPresent(biMeasure -> {
                        TPropertyRefs refs = biFactory.createTPropertyRefs();
                        org.eclipse.daanse.xmla.model.csdl.v2.bi.TPropertyRef ref = biFactory.createTPropertyRef();
                        ref.setName(format.csdlName());
                        refs.getPropertyRef().add(ref);
                        biMeasure.setFormatBy(refs);
                    });
        }
    }

    /** The key of a table's entity: the columns that identify a row. */
    private void emitKey(org.eclipse.daanse.xmla.model.csdl.v2.edm.TEntityType edmEntityType, CubeTable table) {
        Map<String, String> ids = table.columns().stream()
                .collect(Collectors.toMap(TableColumn::name, TableColumn::csdlName));
        TEntityKeyElement key = edmFactory.createTEntityKeyElement();
        for (String column : table.key()) {
            TPropertyRef keyRef = edmFactory.createTPropertyRef();
            keyRef.setName(ids.get(column));
            key.getPropertyRef().add(keyRef);
        }
        edmEntityType.setKey(key);
    }
}
