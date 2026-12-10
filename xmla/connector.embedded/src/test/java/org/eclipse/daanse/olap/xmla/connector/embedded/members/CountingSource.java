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
 *   SmartCity Jena - initial
 *   Stefan Bischof (bipolis.org) - initial
 */
package org.eclipse.daanse.olap.xmla.connector.embedded.members;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.concurrent.CopyOnWriteArrayList;

import org.eclipse.daanse.olap.provider.api.spi.ContextHint;
import org.eclipse.daanse.olap.provider.api.spi.HierarchyRef;
import org.eclipse.daanse.olap.provider.api.spi.LevelRef;
import org.eclipse.daanse.olap.provider.api.spi.MemberRef;
import org.eclipse.daanse.olap.provider.api.spi.MemberSource;
import org.eclipse.daanse.olap.provider.api.spi.MemberSpec;
import org.eclipse.daanse.olap.provider.api.spi.QueryContext;
import org.eclipse.daanse.olap.xmla.connector.embedded.slicer.ShopWorld;

/**
 * The members of the shop's store, from a source that can count one level, the top level of its hierarchy, and read
 * its members by name or caption. It writes down what the runtime asks: which hierarchies and levels it reads, counts
 * and asks by name, each as {@code Dimension.Hierarchy} or {@code Dimension.Hierarchy.Level}.
 */
final class CountingSource implements MemberSource {

    private final MemberSource store;
    private final String topLevel;
    private final List<String> read = new CopyOnWriteArrayList<>();
    private final List<String> counted = new CopyOnWriteArrayList<>();
    private final List<String> called = new CopyOnWriteArrayList<>();

    /** A source that counts and reads by name {@code topLevel}, given as {@code Dimension.Hierarchy.Level}. */
    CountingSource(MemberSource store, String topLevel) {
        this.store = store;
        this.topLevel = topLevel;
    }

    /** How many reads opening the shop made: a first request reads the default members and what the roles name. */
    int opened(ShopWorld shop) {
        shop.discover("MDSCHEMA_CUBES", Map.of("CATALOG_NAME", ShopWorld.CATALOG));
        return read.size();
    }

    /** The hierarchies whose top level and the levels whose members the runtime read. */
    List<String> read() {
        return List.copyOf(read);
    }

    /** What the runtime read since the first {@code done} reads. */
    List<String> readSince(int done) {
        List<String> all = read();
        return all.subList(Math.min(done, all.size()), all.size());
    }

    /** The levels the runtime asked to count. */
    List<String> counted() {
        return List.copyOf(counted);
    }

    /** The levels the runtime asked by a name or caption, each with the text. */
    List<String> called() {
        return List.copyOf(called);
    }

    @Override
    public List<MemberSpec> roots(HierarchyRef hierarchy, ContextHint hint, QueryContext context) {
        read.add(name(hierarchy));
        return store.roots(hierarchy, hint, context);
    }

    @Override
    public Map<MemberRef, List<MemberSpec>> children(List<MemberRef> parents, ContextHint hint,
            QueryContext context) {
        parents.forEach(parent -> read.add(name(parent.level())));
        return store.children(parents, hint, context);
    }

    @Override
    public Optional<List<PlacedMember>> levelMembers(LevelRef level, ContextHint hint, QueryContext context) {
        read.add(name(level));
        return store.levelMembers(level, hint, context);
    }

    @Override
    public Optional<PlacedMember> byNamePath(HierarchyRef hierarchy, List<String> namePath, QueryContext context) {
        return store.byNamePath(hierarchy, namePath, context);
    }

    @Override
    public Optional<List<PlacedMember>> range(MemberRef from, MemberRef to, QueryContext context) {
        return store.range(from, to, context);
    }

    @Override
    public Optional<Optional<PlacedMember>> lead(MemberRef member, int places, QueryContext context) {
        return store.lead(member, places, context);
    }

    @Override
    public OptionalLong levelCardinality(LevelRef level) {
        return store.levelCardinality(level);
    }

    @Override
    public OptionalLong memberCount(LevelRef level) {
        counted.add(name(level));
        List<MemberSpec> top = top(level, QueryContext.UNBOUNDED);
        return top.isEmpty() ? OptionalLong.empty() : OptionalLong.of(top.size());
    }

    @Override
    public Optional<List<PlacedMember>> levelMembersCalled(LevelRef level, String text, boolean caption,
            QueryContext context) {
        called.add(name(level) + " " + text);
        List<MemberSpec> top = top(level, context);
        if (top.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(top.stream().filter(member -> text.equalsIgnoreCase(called(member, caption)))
                .map(member -> new PlacedMember(List.of(), member)).toList());
    }

    /** What a member is called, as the runtime names it: a member without a name is called by its key. */
    private static String called(MemberSpec member, boolean caption) {
        String name = member.name() != null ? member.name() : String.valueOf(member.key());
        return caption && member.caption() != null ? member.caption() : name;
    }

    /** The members of the level this source can read alone; none for any other. */
    private List<MemberSpec> top(LevelRef level, QueryContext context) {
        if (!topLevel.equals(name(level))) {
            return List.of();
        }
        return store.roots(level.hierarchy(), ContextHint.NONE, context).stream()
                .map(member -> member.onLevel(level.level())).toList();
    }

    private static String name(HierarchyRef hierarchy) {
        return hierarchy.dimension() + "." + hierarchy.hierarchy();
    }

    private static String name(LevelRef level) {
        return name(level.hierarchy()) + "." + level.level();
    }
}
