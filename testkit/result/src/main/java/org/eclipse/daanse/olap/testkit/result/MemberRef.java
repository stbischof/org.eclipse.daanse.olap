/*
 * Copyright (c) 2026 Contributors to the Eclipse Foundation.
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 */
package org.eclipse.daanse.olap.testkit.result;

/**
 * A member named by its hierarchy (unique name, name or dimension name) and its name, unique name or caption, or
 * by its unique name alone, whatever axis it stands on, for example {@code on("Store", "Berlin")} or
 * {@code MemberRef.unique("[Store].[Store].[Berlin]")}.
 *
 * @param hierarchy the hierarchy key, null when the member is named by its unique name
 * @param member    the name, unique name or caption of the member
 */
public record MemberRef(String hierarchy, String member) {

    /**
     * @return the member of this name in the hierarchy of this key
     */
    public static MemberRef on(String hierarchy, String member) {
        return new MemberRef(hierarchy, member);
    }

    /**
     * @return the member of this unique name
     */
    public static MemberRef unique(String uniqueName) {
        return new MemberRef(null, uniqueName);
    }

    boolean isByUniqueName() {
        return hierarchy == null;
    }

    boolean isMatchedBy(MemberView candidate) {
        return isByUniqueName() ? member.equals(candidate.uniqueName()) : candidate.isCalled(member);
    }

    @Override
    public String toString() {
        return isByUniqueName() ? member : hierarchy + "=" + member;
    }
}
