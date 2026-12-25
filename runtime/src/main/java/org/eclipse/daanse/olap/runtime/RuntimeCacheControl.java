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
package org.eclipse.daanse.olap.runtime;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.eclipse.daanse.olap.api.cache.CacheControl;
import org.eclipse.daanse.olap.api.element.Level;
import org.eclipse.daanse.olap.api.element.Member;

/**
 * The member half of a cache control over the runtime tree, which every source family shares: members are loaded per
 * hierarchy ({@link MemberLoader}), so a set of members names the hierarchies whose members a flush makes the catalog
 * read again; and members change in their source, so they are not edited in the cache. A family adds the cell
 * half (regions, flush of cells, the cache state) and says how the members of one hierarchy are forgotten.
 */
public abstract class RuntimeCacheControl implements CacheControl {

    /** The hierarchies whose members a flush reaches. */
    protected record Members(Set<RuntimeHierarchy> hierarchies) implements MemberSet {
    }

    /**
     * Forgets what the loader of {@code hierarchy} read, so the next question reads the source again.
     *
     * @param hierarchy a hierarchy of the set, one that has a loader
     */
    protected abstract void forgetMembersOf(RuntimeHierarchy hierarchy);

    /** A set of members as this cache control builds it, and not as something else does. */
    protected static Members members(MemberSet set) {
        if (set instanceof Members ours) {
            return ours;
        }
        throw new IllegalArgumentException("A set of members is built by the cache control that flushes it, not "
                + set);
    }

    @Override
    public MemberSet createMemberSet(Member member, boolean descendants) {
        return new Members(member.getHierarchy() instanceof RuntimeHierarchy h ? Set.of(h) : Set.of());
    }

    @Override
    public MemberSet createMemberSet(boolean lowerInclusive, Member lowerMember, boolean upperInclusive,
            Member upperMember, boolean descendants) {
        return createMemberSet(lowerMember != null ? lowerMember : upperMember, descendants);
    }

    @Override
    public MemberSet createUnionSet(MemberSet... sets) {
        Set<RuntimeHierarchy> hierarchies = new LinkedHashSet<>();
        for (MemberSet set : sets) {
            hierarchies.addAll(members(set).hierarchies());
        }
        return new Members(hierarchies);
    }

    /**
     * A set names hierarchies, not members -- forgetting is per hierarchy -- so a level has nothing to narrow. The
     * check is still made, so a set built elsewhere is refused here too.
     */
    @Override
    public MemberSet filter(Level level, MemberSet baseSet) {
        return members(baseSet);
    }

    @Override
    public void flush(MemberSet set) {
        for (RuntimeHierarchy hierarchy : members(set).hierarchies()) {
            if (hierarchy.loader() != null) {
                forgetMembersOf(hierarchy);
            }
        }
    }

    @Override
    public void execute(MemberEditCommand cmd) {
        throw editing();
    }

    @Override
    public MemberEditCommand createCompoundCommand(List<MemberEditCommand> cmds) {
        given(cmds, "the commands to compound");
        throw editing();
    }

    @Override
    public MemberEditCommand createCompoundCommand(MemberEditCommand... cmds) {
        given(cmds, "the commands to compound");
        throw editing();
    }

    @Override
    public MemberEditCommand createDeleteCommand(Member member) {
        given(member, "the member to delete");
        throw editing();
    }

    @Override
    public MemberEditCommand createDeleteCommand(MemberSet memberSet) {
        given(memberSet, "the members to delete");
        throw editing();
    }

    @Override
    public MemberEditCommand createAddCommand(Member member) {
        given(member, "the member to add");
        throw editing();
    }

    @Override
    public MemberEditCommand createMoveCommand(Member member, Member loc) {
        given(member, "the member to move");
        given(loc, "the member to move it under");
        throw editing();
    }

    @Override
    public MemberEditCommand createSetPropertyCommand(Member member, String name, Object value) {
        given(member, "the member whose property is set");
        given(name, "the name of the property");
        throw editing();
    }

    @Override
    public MemberEditCommand createSetPropertyCommand(MemberSet set, Map<String, Object> propertyValues) {
        given(set, "the members whose properties are set");
        throw editing();
    }

    /**
     * An argument that is missing is refused when the command is made, before the editing itself is: the
     * caller learns what is wrong with the call, not only that editing is refused.
     */
    private static void given(Object argument, String what) {
        if (argument == null) {
            throw new IllegalArgumentException(what + " is missing");
        }
    }

    /** Members change in their source, which a member flush reads again; they are not edited in the cache. */
    private static UnsupportedOperationException editing() {
        return new UnsupportedOperationException("Members change in their source, which a member flush reads again;"
                + " they are not edited in the cache");
    }
}
