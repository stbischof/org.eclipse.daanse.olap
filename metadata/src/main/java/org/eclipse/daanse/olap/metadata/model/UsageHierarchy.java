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
package org.eclipse.daanse.olap.metadata.model;

/**
 * What a cube's use of a dimension says about one of its hierarchies, apart from the hierarchy itself (Analysis
 * Services: a cube dimension's hierarchies, each visible or not, enabled or not).
 *
 * @param visible       whether a client is shown the hierarchy in this cube; a hidden one still answers MDX
 * @param enabled       whether the hierarchy is part of the cube at all; a disabled one is in no rowset and no MDX
 *                      finds it
 * @param defaultMember the member the cube stands at in the hierarchy, as MDX, instead of the hierarchy's own default
 *                      (SSAS: {@code ALTER CUBE CURRENTCUBE UPDATE DIMENSION ..., DEFAULT_MEMBER = ...} in the cube's
 *                      script); {@code null} where the hierarchy's own holds
 */
public record UsageHierarchy(boolean visible, boolean enabled, String defaultMember) {

    /** Shown as the hierarchy is, at its own default. */
    public static final UsageHierarchy AS_IT_IS = new UsageHierarchy(true, true, null);

    /** Hidden from clients, still there for MDX. */
    public static final UsageHierarchy HIDDEN = new UsageHierarchy(false, true);

    /** Not part of the cube. */
    public static final UsageHierarchy DISABLED = new UsageHierarchy(false, false);

    /** Shown or not, part of the cube or not, at the hierarchy's own default. */
    public UsageHierarchy(boolean visible, boolean enabled) {
        this(visible, enabled, null);
    }

    /** The same, hidden from clients. */
    public UsageHierarchy hidden() {
        return new UsageHierarchy(false, enabled, defaultMember);
    }

    /** The same, left out of the cube. */
    public UsageHierarchy disabled() {
        return new UsageHierarchy(false, false, defaultMember);
    }

    /** The same, standing at that member, as MDX. */
    public UsageHierarchy standingAt(String member) {
        return new UsageHierarchy(visible, enabled, member);
    }
}
