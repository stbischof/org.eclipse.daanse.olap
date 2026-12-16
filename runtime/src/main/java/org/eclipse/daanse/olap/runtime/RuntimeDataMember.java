/*
 * Copyright (c) 2026 Contributors to the Eclipse Foundation.
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 * SPDX-License-Identifier: EPL-2.0
 *
 * Contributors:
 *   Stefan Bischof (bipolis.org) - initial
 */
package org.eclipse.daanse.olap.runtime;

import java.util.List;

import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.metadata.model.ParentChildHierarchyDef;

/**
 * The data member of a parent in a parent-child hierarchy: the facts written to the parent itself, not to its
 * descendants. SSAS answers {@code .DataMember} with it (a leaf one level below the parent, the parent its
 * parent). By default it shows in no list ({@code NonLeafDataHidden}): it is not among its parent's children
 * and not among the level's members, and is reached through {@code .DataMember} only.
 */
public final class RuntimeDataMember extends RuntimeMember {

    private final RuntimeMember owner;

    RuntimeDataMember(RuntimeMember owner, RuntimeLevel level) {
        super(owner.sourceKey(), nameOf(owner), level, owner, Member.MemberType.REGULAR, false);
        this.owner = owner;
    }

    /** A visible data member takes the caption pattern over the parent's name; a hidden one the parent's name. */
    private static String nameOf(RuntimeMember owner) {
        if (owner.dataMembersVisible()
                && ((RuntimeHierarchy) owner.getHierarchy()).binding()
                        instanceof ParentChildHierarchyDef pc
                && pc.dataMemberCaption().isPresent()) {
            return String.format(pc.dataMemberCaption().get(), owner.getName());
        }
        return owner.getName();
    }

    /** As SSAS names it: the parent's unique name with {@code .DATAMEMBER}. */
    @Override
    public String getUniqueName() {
        return owner.getUniqueName() + ".DATAMEMBER";
    }

    /** Hidden by default ({@code NonLeafDataHidden}); a visible one is a child like any other. */
    @Override
    public boolean isHidden() {
        return !owner.dataMembersVisible();
    }

    /** The parent whose own facts this member holds. */
    public RuntimeMember owner() {
        return owner;
    }

    /** The parent's path: its own facts sit there, not below. */
    @Override
    public List<Object> keyPath() {
        return owner.keyPath();
    }

    /** A leaf: the parent's children are not its own, though it shares the parent's path. */
    @Override
    public List<RuntimeMember> childMembers() {
        return List.of();
    }

    @Override
    public boolean isParentChildLeaf() {
        return true;
    }

    @Override
    public Member getDataMember() {
        return this;
    }

    @Override
    public String getCaption() {
        return owner.dataMembersVisible() ? getName() : owner.getCaption();
    }
}
