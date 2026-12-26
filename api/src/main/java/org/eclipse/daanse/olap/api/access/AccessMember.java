/*
* Copyright (c) 2025 Contributors to the Eclipse Foundation.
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
package org.eclipse.daanse.olap.api.access;

import java.util.EnumSet;
import java.util.Set;

/**
 * What a role grants on a member.
 *
 * <p>The constants are declared from least to most generous, and that order is load-bearing: a union of
 * roles takes, for each member, the most generous answer any of its roles gives, and it finds that answer
 * by comparing where the constants stand. A constant in the wrong place makes a union answer less than one
 * of its roles, and answer differently depending on which role was named first.
 */
public enum AccessMember {

    /** No access to an object and its children. */
    NONE,

    /**
     * A grant that covers none of the children unless explicitly granted.
     */
    CUSTOM,

    /**
     * Grant that covers all children except those denied. (internal use only)
     */
    RESTRICTED,

    /** All access to an object and its children. */
    ALL;

    @Override
    public String toString() {
        return this.name();
    }

    public static final Set<AccessMember> ALLOWED_SET = EnumSet.of(AccessMember.NONE, AccessMember.ALL);

}
