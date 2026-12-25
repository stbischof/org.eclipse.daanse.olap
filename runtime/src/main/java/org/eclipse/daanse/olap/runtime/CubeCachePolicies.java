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

import java.util.ArrayList;
import java.util.List;

import org.eclipse.daanse.olap.api.ContextConfig;
import org.eclipse.daanse.olap.api.element.Cube;
import org.eclipse.daanse.olap.api.element.Hierarchy;
import org.eclipse.daanse.olap.api.query.component.Query;
import org.eclipse.daanse.olap.cache.CachePolicy;
import org.eclipse.daanse.olap.metadata.model.CachePolicyDef;
import org.eclipse.daanse.olap.metadata.model.PhysicalCubeDef;

/**
 * What each cube of a bound catalog keeps, for every source family: resolved once when the catalog is bound,
 * and applied when a query ends. The description says it at the cube ({@link CachePolicyDef}), the catalog
 * may say it again as {@code daanse:cache.*} tags, and whoever says off wins -- the same direction the
 * configuration's kill switch takes. Both arts call this.
 */
public final class CubeCachePolicies {

    private CubeCachePolicies() {
    }

    /** Gives every cube of the catalog its policy: the tags over the configuration, narrowed by the description. */
    public static void resolve(RuntimeCatalog catalog, ContextConfig config) {
        for (Cube cube : catalog.getCubes()) {
            if (!(cube instanceof RuntimeCube own)) {
                continue;
            }
            CachePolicy tagged = CachePolicy.resolve(catalog.getMetaData(), own.getMetaData(), config);
            CachePolicyDef declared = own.binding() instanceof PhysicalCubeDef def ? def.cachePolicy()
                    : CachePolicyDef.DEFAULT;
            own.cachePolicy(new CachePolicy(tagged.members() && declared.members(),
                    tagged.cells() && declared.cells(), tagged.nativeSets(), tagged.levelPreCacheThreshold()));
        }
    }

    /**
     * Whether the cube keeps the members of one of its hierarchies: the hierarchy's own {@code daanse:cache.members}
     * tag over the cube's policy.
     */
    public static boolean keepsMembers(RuntimeCube cube, RuntimeHierarchy hierarchy) {
        return CachePolicy.membersFor(hierarchy.getMetaData(), cube.cachePolicy());
    }

    /**
     * When a query has ended, the loaders of the hierarchies its cube does not keep forget what they read, so the
     * next query reads its members again; within one query they stay, so a query sees one consistent set.
     *
     * @return the hierarchies whose loaders forgot, for a family that keeps rows below the loaders
     */
    public static List<RuntimeHierarchy> forgetMembersNotKept(Query query) {
        if (query == null || !(query.getCube() instanceof RuntimeCube cube)) {
            return List.of();
        }
        List<RuntimeHierarchy> forgotten = new ArrayList<>();
        for (Hierarchy hierarchy : cube.getHierarchies()) {
            if (hierarchy instanceof RuntimeHierarchy own && own.loader() != null && !keepsMembers(cube, own)) {
                own.loader().forget();
                forgotten.add(own);
            }
        }
        return forgotten;
    }
}
