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

import org.eclipse.daanse.olap.api.tabular.Cardinality;
import org.eclipse.daanse.olap.api.tabular.CubeTable;
import org.eclipse.daanse.olap.api.tabular.CubeTables;
import org.eclipse.daanse.olap.api.tabular.TableRelationship;
import org.eclipse.daanse.xmla.model.csdl.v2.bi.BiFactory;
import org.eclipse.daanse.xmla.model.csdl.v2.bi.BiPackage;
import org.eclipse.daanse.xmla.model.csdl.v2.edm.AssociationSetType;
import org.eclipse.daanse.xmla.model.csdl.v2.edm.EdmFactory;
import org.eclipse.daanse.xmla.model.csdl.v2.edm.EndType;
import org.eclipse.daanse.xmla.model.csdl.v2.edm.TAssociation;
import org.eclipse.daanse.xmla.model.csdl.v2.edm.TAssociationEnd;
import org.eclipse.daanse.xmla.model.csdl.v2.edm.TConstraint;
import org.eclipse.daanse.xmla.model.csdl.v2.edm.TMultiplicity;
import org.eclipse.daanse.xmla.model.csdl.v2.edm.TNavigationProperty;
import org.eclipse.daanse.xmla.model.csdl.v2.edm.TPropertyRef;
import org.eclipse.daanse.xmla.model.csdl.v2.edm.TReferentialConstraintRoleElement;

import java.util.HashSet;
import java.util.Set;

/**
 * The associations of the relationships between a cube's tables: a measure group to each dimension it reaches.
 * <p>
 * CSDL expresses a cube's dimensionality as EDM associations with roles and
 * multiplicity; this writes them and the association sets that instantiate
 * them.
 */
public final class AssociationEmitter {

    private static final EdmFactory EDM = EdmFactory.eINSTANCE;
    private static final BiFactory BI = BiFactory.eINSTANCE;

    private final EmitContext ctx;
    private final Set<String> given = new HashSet<>();

    public AssociationEmitter(EmitContext ctx) {
        this.ctx = ctx;
    }

    public void emit(TableRelationship relationship, CubeTables tables) {
        CubeTable from = tables.table(relationship.fromTable()).orElseThrow();
        CubeTable to = tables.table(relationship.toTable()).orElseThrow();
        String factEntity = from.csdlName();
        String dimEntity = to.csdlName();
        String key = to.column(relationship.toColumn()).map(c -> c.csdlName()).orElse(dimEntity);
        String fk = relationship.fromColumn().flatMap(from::column).map(c -> c.csdlName()).orElse(null);
        String assocName = unique(factEntity + "_" + dimEntity + "_" + key);
        String factRole = fk != null ? factEntity + "_" + fk : factEntity + "_" + dimEntity;
        String dimRole = dimEntity + "_" + key;
        TAssociation association = EDM.createTAssociation();
        association.setName(assocName);
        TAssociationEnd factEnd = EDM.createTAssociationEnd();
        factEnd.setRole(factRole);
        factEnd.setType(ctx.qualified(factEntity));
        factEnd.setMultiplicity(TMultiplicity.__); // "*"
        TAssociationEnd dimEnd = EDM.createTAssociationEnd();
        dimEnd.setRole(dimRole);
        dimEnd.setType(ctx.qualified(dimEntity));
        // a group reaching a dimension through a bridge meets many of its members
        dimEnd.setMultiplicity(relationship.cardinality() == Cardinality.MANY_TO_MANY ? TMultiplicity.__
                : TMultiplicity._01);
        association.getEnd().add(factEnd);
        association.getEnd().add(dimEnd);
        if (fk != null) {
            TConstraint constraint = EDM.createTConstraint();
            constraint.setPrincipal(roleElement(dimRole, key));
            constraint.setDependent(roleElement(factRole, fk));
            association.setReferentialConstraint(constraint);
        }
        ctx.schema().getAssociation().add(association);
        AssociationSetType set = EDM.createAssociationSetType();
        set.setName(assocName);
        set.setAssociation(ctx.qualified(assocName));
        EndType factSetEnd = EDM.createEndType();
        factSetEnd.setEntitySet(factEntity);
        factSetEnd.setRole(factRole);
        EndType dimSetEnd = EDM.createEndType();
        dimSetEnd.setEntitySet(dimEntity);
        dimSetEnd.setRole(dimRole);
        set.getEnd().add(factSetEnd);
        set.getEnd().add(dimSetEnd);
        var biSet = BI.createTAssociationSet();
        if (to.hidden() || to.dimension().map(ctx::isHiddenByPerspective).orElse(false)) {
            biSet.setHidden(true);
        }
        set.getAny().add(BiPackage.eINSTANCE.getDocumentRoot_AssociationSet(), biSet);
        ctx.container().getAssociationSet().add(set);
        TNavigationProperty nav = EDM.createTNavigationProperty();
        nav.setName(dimRole);
        nav.setRelationship(ctx.qualified(assocName));
        nav.setFromRole(factRole);
        nav.setToRole(dimRole);
        nav.getAny().add(BiPackage.eINSTANCE.getDocumentRoot_NavigationProperty(), BI.createTNavigationProperty());
        ctx.entityType(factEntity).getNavigationProperty().add(nav);
    }

    private String unique(String wanted) {
        String candidate = wanted;
        for (int next = 2; !given.add(candidate); next++) {
            candidate = wanted + next;
        }
        return candidate;
    }

    private TReferentialConstraintRoleElement roleElement(String role, String property) {
        TReferentialConstraintRoleElement e = EDM.createTReferentialConstraintRoleElement();
        e.setRole(role);
        TPropertyRef ref = EDM.createTPropertyRef();
        ref.setName(property);
        e.getPropertyRef().add(ref);
        return e;
    }
}
