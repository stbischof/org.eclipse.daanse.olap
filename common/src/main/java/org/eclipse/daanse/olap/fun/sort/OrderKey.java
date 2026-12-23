/*
 *
 * This software is subject to the terms of the Eclipse Public License v1.0
 * Agreement, available at the following URL:
 * http://www.eclipse.org/legal/epl-v10.html.
 * You must accept the terms of that agreement to use this software.
 *
 * Copyright (C) 2001-2005 Julian Hyde
 * Copyright (C) 2005-2020 Hitachi Vantara and others
 * All Rights Reserved.
 *
 * ---- All changes after Fork in 2023 ------------------------
 *
 * Project: Eclipse daanse
 *
 * Copyright (c) 2023 Contributors to the Eclipse Foundation.
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 *
 * Contributors after Fork in 2023:
 *   SmartCity Jena - initial
 */

package org.eclipse.daanse.olap.fun.sort;

import org.eclipse.daanse.olap.api.element.Member;

public class OrderKey implements Comparable<OrderKey> {

    final Member member;

    public OrderKey(Member member) {
        this.member = member;
    }

    @Override
    @SuppressWarnings({"rawtypes", "unchecked"})
    public int compareTo(OrderKey other) {
        Member otherMember = other.member;
        final boolean thisCalculated = this.member.isCalculatedInQuery();
        final boolean otherCalculated = otherMember.isCalculatedInQuery();
        if (thisCalculated) {
            if (!otherCalculated) {
                return 1;
            }
        } else {
            if (otherCalculated) {
                return -1;
            }
        }
        final Comparable thisKey = this.member.getOrderKey();
        final Comparable otherKey = otherMember.getOrderKey();
        // Keys of different classes (a number and a text, an int and a long) do not compare with each
        // other; they take the same fallback as a missing key instead of a ClassCastException
        //.
        if (thisKey != null && otherKey != null && comparable(thisKey, otherKey)) {
            return thisKey.compareTo(otherKey);
        } else {
            return this.member.compareTo(otherMember);
        }
    }

    private static boolean comparable(Object a, Object b) {
        return a.getClass().isInstance(b) || b.getClass().isInstance(a);
    }
}
