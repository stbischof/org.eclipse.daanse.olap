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
package org.eclipse.daanse.olap.metadata.builder;

import java.util.LinkedHashMap;
import java.util.Map;
import org.eclipse.daanse.olap.metadata.model.ElementInfo;
import org.eclipse.daanse.olap.metadata.model.UsageHierarchy;

/**
 * What a usage of a shared dimension says of itself: a caption, a description, its visibility. The
 * dimension shows these instead of the shared dimension's own.
 */
public final class UsageBuilder extends ElementBuilder<UsageBuilder> {

    UsageBuilder(String usageName) {
        super(usageName);
    }

    ElementInfo described() {
        return info();
    }

    private final Map<String, UsageHierarchy> hierarchies =
            new LinkedHashMap<>();

    /** Hides a hierarchy of the dimension in this cube: no client is shown it, MDX still finds it. */
    public UsageBuilder hideHierarchy(String hierarchyName) {
        hierarchies.put(hierarchyName, said(hierarchyName).hidden());
        return this;
    }

    /** Leaves a hierarchy of the dimension out of this cube: no rowset lists it, no MDX finds it. */
    public UsageBuilder disableHierarchy(String hierarchyName) {
        hierarchies.put(hierarchyName, said(hierarchyName).disabled());
        return this;
    }

    /**
     * Stands this cube at a member of a hierarchy of the dimension, instead of the hierarchy's own default (SSAS:
     * {@code ALTER CUBE CURRENTCUBE UPDATE DIMENSION ..., DEFAULT_MEMBER = ...}); another cube over the dimension
     * keeps the hierarchy's.
     *
     * @param hierarchyName the hierarchy, by its name in the dimension
     * @param member        the member, as MDX
     */
    public UsageBuilder defaultMember(String hierarchyName, String member) {
        hierarchies.put(hierarchyName, said(hierarchyName).standingAt(member));
        return this;
    }

    private UsageHierarchy said(String hierarchyName) {
        return hierarchies.getOrDefault(hierarchyName, UsageHierarchy.AS_IT_IS);
    }

    Map<String, UsageHierarchy> hierarchies() {
        return hierarchies;
    }
}
