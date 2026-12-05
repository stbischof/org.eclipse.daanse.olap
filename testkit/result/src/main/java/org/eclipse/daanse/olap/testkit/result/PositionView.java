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

import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * One position of an axis: a tuple of members of several hierarchies, for example
 * {@code view.rows().position(1).names()} is {@code "Berlin / 2024"} after a CrossJoin.
 *
 * @param members the members of the tuple, in the order of the axis' hierarchies
 */
public record PositionView(List<MemberView> members) {

    static final String TUPLE_SEPARATOR = " / ";

    public PositionView {
        members = List.copyOf(members);
    }

    /**
     * @return the names of the members, joined by {@code " / "}
     */
    public String names() {
        return members.stream().map(MemberView::name).collect(Collectors.joining(TUPLE_SEPARATOR));
    }

    /**
     * @return the unique names of the members, joined by {@code " / "}
     */
    public String uniqueNames() {
        return members.stream().map(MemberView::uniqueName).collect(Collectors.joining(TUPLE_SEPARATOR));
    }

    /**
     * @return the member of the hierarchy with this unique name, name or dimension name
     */
    public Optional<MemberView> member(String hierarchy) {
        for (HierarchyMatch match : HierarchyMatch.values()) {
            List<MemberView> found = members.stream().filter(m -> match.matches(m, hierarchy)).toList();
            if (found.size() == 1) {
                return Optional.of(found.get(0));
            }
        }
        return Optional.empty();
    }

    boolean isCalled(String text) {
        return text.equals(names()) || text.equals(uniqueNames())
                || (members.size() == 1 && members.get(0).isCalled(text));
    }

    @Override
    public String toString() {
        return names();
    }
}
