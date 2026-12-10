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
package org.eclipse.daanse.olap.access;

import org.eclipse.daanse.olap.api.DataType;
import org.eclipse.daanse.olap.api.catalog.CatalogReader;
import org.eclipse.daanse.olap.api.element.Cube;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.element.OlapElement;
import org.eclipse.daanse.olap.common.Util;
import org.eclipse.daanse.olap.knowledge.CatalogKnowledge;

/**
 * Whether a reader's role sees the element a piece of knowledge is about: the catalog, and what belongs to no cube,
 * whoever opens the catalog; a cube where the role lists it; an element of a cube where the cube is seen, the element
 * is found in it and the role may access it. A calculated member a statement defines is not there to look up and
 * counts as seen with its cube.
 */
public final class KnowledgeSight {

    private KnowledgeSight() {
    }

    public static boolean sees(CatalogReader reader, CatalogKnowledge.Target target) {
        if (target.cube() == null) {
            return true;
        }
        Cube cube = reader.getCubes().stream().filter(c -> c.getName().equalsIgnoreCase(target.cube())).findFirst()
                .orElse(null);
        if (cube == null) {
            return false;
        }
        if (target.uniqueName() == null || target.type() == CatalogKnowledge.ElementType.CUBE) {
            return true;
        }
        OlapElement element;
        try {
            element = reader.lookupCompound(cube, Util.parseIdentifier(target.uniqueName()), false, DataType.UNKNOWN);
        } catch (RuntimeException notFound) {
            element = null;
        }
        if (element == null) {
            return target.type() == CatalogKnowledge.ElementType.CALCULATED_MEMBER;
        }
        if (element instanceof Member member) {
            return reader.isVisible(member) && reader.getRole().canAccess(member);
        }
        return reader.getRole().canAccess(element);
    }
}
