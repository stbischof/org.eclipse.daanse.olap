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

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Supplier;

import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.execution.ExecutionContext;
import org.eclipse.daanse.olap.api.execution.QueryCanceledException;
import org.eclipse.daanse.olap.api.execution.QueryTimeoutException;
import org.eclipse.daanse.olap.element.MemberBase;
import org.eclipse.daanse.olap.exceptions.ResultLimitExceededException;
import org.eclipse.daanse.olap.metadata.model.LevelDef;
import org.eclipse.daanse.olap.metadata.model.ValueKind;
import org.eclipse.daanse.olap.api.element.Level;
import org.eclipse.daanse.olap.provider.api.spi.ContextHint;
import org.eclipse.daanse.olap.provider.api.spi.HierarchyRef;
import org.eclipse.daanse.olap.provider.api.spi.LevelRef;
import org.eclipse.daanse.olap.provider.api.spi.MemberRef;
import org.eclipse.daanse.olap.provider.api.spi.MemberSource;
import org.eclipse.daanse.olap.provider.api.spi.MemberKeys;
import org.eclipse.daanse.olap.provider.api.spi.MemberSpec;
import org.eclipse.daanse.olap.provider.api.spi.QueryContext;

/**
 * Reads the members of one hierarchy from a {@link MemberSource} when they are first asked for.
 *
 * <p>The tree of members is the cache: the children of a member are read once and then hang on
 * it. That is what makes a member one stable object, which the engine relies on when it compares
 * members with {@code ==}.
 */
public class MemberLoader {

    private final RuntimeHierarchy hierarchy;
    private final HierarchyRef ref;
    private final MemberSource source;
    private final Supplier<QueryContext> queryContext;

    /**
     * One load at a time; a query that waits for another query's load looks at its own cancel while it waits,
     * so it can be cancelled there.
     */
    private final ReentrantLock lock = new ReentrantLock();

    private MemberBudget budget;

    /** Joins the budget of the catalog. */
    void budget(MemberBudget value) {
        this.budget = value;
        value.register(this);
    }

    /** The members read so far. */
    int loaded() {
        return byKeyPath.size();
    }

    String hierarchyName() {
        return hierarchy.getUniqueName();
    }

    /** Forgets what was read unless a load is running right now; whether it forgot. */
    boolean tryForget() {
        if (!lock.tryLock()) {
            return false;
        }
        try {
            forgetHeld();
            return true;
        } finally {
            lock.unlock();
        }
    }

    private void acquire() {
        if (budget != null) {
            budget.touched(this);
        }
        try {
            while (!lock.tryLock(10, TimeUnit.MILLISECONDS)) {
                if (queryContext.get().isCancelled()) {
                    ExecutionContext running =
                            ExecutionContext.currentOrNull();
                    if (running != null && running.getExecution() != null) {
                        running.getExecution().checkCancelOrTimeout();
                    }
                }
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new QueryCanceledException("Query canceled");
        }
    }
    private final boolean parentChild;
    private List<RuntimeMember> roots;
    /** Every member read so far by its key path, so that no way of reading makes a second object of it. */
    private final Map<List<Object>, RuntimeMember> byKeyPath = new HashMap<>();
    /** In a parent-child hierarchy, every member read so far by its own key, which is unique there. */
    private final Map<Object, RuntimeMember> byKey = new HashMap<>();
    /** Whether a parent-child hierarchy was read in full, so that {@link #byKey} knows every member. */
    private boolean wholeRead;
    /** The members the source counted for a level, by level, forgotten with the members. */
    private final Map<RuntimeLevel, OptionalLong> memberCounts = new ConcurrentHashMap<>();

    MemberLoader(RuntimeHierarchy hierarchy, HierarchyRef ref, MemberSource source, boolean parentChild,
            Supplier<QueryContext> queryContext) {
        this.hierarchy = hierarchy;
        this.ref = ref;
        this.source = source;
        this.parentChild = parentChild;
        this.queryContext = queryContext;
    }

    /**
     * Forgets what was read; the next question goes to the source again. Public for a source family whose
     * cache control flushes members itself.
     */
    public void forget() {
        acquire();
        try {
            forgetHeld();
        } finally {
            lock.unlock();
        }
    }

    /** Drops what was read; the caller holds the lock. */
    private void forgetHeld() {
        roots = null;
        byKeyPath.clear();
        byKey.clear();
        wholeRead = false;
        memberCounts.clear();
        RuntimeMember all = hierarchy.visibleAll();
        if (all != null) {
            all.forgetChildren();
        }
        hierarchy.ownLevels().forEach(RuntimeLevel::forgetMembers);
    }

    public HierarchyRef ref() {
        return ref;
    }

    /** The source the members are read from. */
    MemberSource source() {
        return source;
    }

    public LevelRef ref(RuntimeLevel level) {
        // a source knows the model's levels: a depth level of a parent-child hierarchy is its one level there
        return ref.level(level.def().getName());
    }

    public MemberRef ref(RuntimeMember member) {
        return new MemberRef(ref((RuntimeLevel) member.getLevel()), member.keyPath());
    }

    /** The members of the top level below the All member, or the top level itself without one. */
    List<RuntimeMember> roots() {
        acquire();
        try {
            if (roots == null) {
                RuntimeMember all = hierarchy.visibleAll();
                List<RuntimeMember> created = new ArrayList<>();
                List<MemberSpec> read;
                try {
                    read = source.roots(ref, ContextHint.NONE, queryContext.get());
                } catch (RuntimeException e) {
                    throw named(e);
                }
                for (MemberSpec spec : read) {
                    RuntimeMember root = create(all, spec);
                    // as among children: the open coordinate is the oldest of its siblings
                    if (MemberKeys.MISSING.equals(spec.key())) {
                        created.add(0, root);
                    } else {
                        created.add(root);
                    }
                }
                created = inLevelOrder(created);
                if (all != null) {
                    all.childrenInSourceOrder(created);
                    all.childrenLoaded(true);
                }
                roots = created;
            }
            return roots;
        } finally {
            lock.unlock();
        }
    }

    /** Reads the children of all the parents that do not have theirs yet, in one call. */
    void loadChildren(List<RuntimeMember> parents) {
        acquire();
        try {
            List<RuntimeMember> missing = new ArrayList<>();
            for (RuntimeMember parent : parents) {
                if (parent.childrenLoaded()) {
                    continue;
                }
                if (parent.isAll()) {
                    roots();
                } else if (isBottom(parent)) {
                    parent.childrenLoaded(true);
                } else {
                    missing.add(parent);
                }
            }
            if (missing.isEmpty()) {
                return;
            }
            List<MemberRef> refs = missing.stream().map(this::ref).toList();
            Map<MemberRef, List<MemberSpec>> answer;
            try {
                answer = source.children(refs, ContextHint.NONE, queryContext.get());
            } catch (RuntimeException e) {
                throw named(e);
            }
            for (int i = 0; i < missing.size(); i++) {
                RuntimeMember parent = missing.get(i);
                List<RuntimeMember> read = new ArrayList<>();
                for (MemberSpec spec : answer.getOrDefault(refs.get(i), List.of())) {
                    read.add(create(parent, spec));
                }
                parent.childrenInSourceOrder(inLevelOrder(read));
                parent.childrenLoaded(true);
            }
        } finally {
            lock.unlock();
        }
    }

    /**
     * The members of an ordered level by their order key, the members without one after them; a tie keeps
     * the key order. A level that is not ordered keeps the source's order.
     */
    @SuppressWarnings({ "unchecked", "rawtypes" })
    private static List<RuntimeMember> inLevelOrder(List<RuntimeMember> read) {
        if (read.size() < 2 || !(read.get(0).getLevel() instanceof RuntimeLevel level)
                || !(level.binding() instanceof LevelDef def)
                || !def.ordered() || read.stream().allMatch(m -> m.getOrderKey() == null)) {
            return read;
        }
        List<RuntimeMember> sorted = new ArrayList<>(read);
        // the direction the level gives its order key; members without one come last either way
        Comparator<Comparable> direction = def.descending() ? Comparator.reverseOrder()
                : Comparator.naturalOrder();
        Comparator<RuntimeMember> byOrder = Comparator.comparing(
                m -> m.getOrderKey(), Comparator.nullsLast(direction));
        sorted.sort(byOrder.thenComparing((a, b) -> {
            Object x = a.sourceKey();
            Object y = b.sourceKey();
            return x instanceof Comparable cx && y != null && x.getClass() == y.getClass() ? cx.compareTo(y) : 0;
        }));
        return sorted;
    }

    /** A level list in order: the parents as they come, the members of each parent by {@link #inLevelOrder}. */
    private static List<RuntimeMember> inLevelOrderWithinParents(List<RuntimeMember> read) {
        Map<Object, List<RuntimeMember>> byParent = new LinkedHashMap<>();
        for (RuntimeMember member : read) {
            Object parent = member.getParentMember() == null ? "" : member.getParentMember();
            byParent.computeIfAbsent(Collections.singletonList(parent), k -> new ArrayList<>()).add(member);
        }
        List<RuntimeMember> ordered = new ArrayList<>(read.size());
        byParent.values().forEach(group -> ordered.addAll(inLevelOrder(group)));
        return ordered;
    }

    /**
     * A failure of the source, with the hierarchy it was reading: the query that touched it fails with both,
     * and nothing is marked loaded, so a later query asks again. A cancellation or
     * a limit passes as it is.
     */
    private RuntimeException named(RuntimeException e) {
        if (e instanceof QueryCanceledException
                || e instanceof QueryTimeoutException
                || e instanceof ResultLimitExceededException) {
            return e;
        }
        // a source that gives up because it saw the cancel of its query fails with whatever it throws: the query
        // ends as cancelled (or timed out), as the execution says, not as a failure of the source
        if (queryContext.get().isCancelled()) {
            ExecutionContext running =
                    ExecutionContext.currentOrNull();
            if (running != null && running.getExecution() != null) {
                running.getExecution().checkCancelOrTimeout();
            }
        }
        return new IllegalStateException("The member source failed reading the members of "
                + hierarchy.getUniqueName() + ": " + e.getMessage(), e);
    }

    private boolean isBottom(RuntimeMember member) {
        return !parentChild && ((RuntimeLevel) member.getLevel()).childLevel() == null;
    }

    /**
     * All members of a level in hierarchical order, numbering them on the way. The levels above
     * are read a level at a time, each with one call to the source.
     */
    List<Member> levelMembers(RuntimeLevel level) {
        if (parentChild && level.isDepthLevel()) {
            // the members of one depth, in the order of the whole hierarchy
            List<Member> whole = levelMembers(level.def());
            return whole.stream().filter(member -> member.getLevel() == level).toList();
        }
        acquire();
        try {
            if (!level.isAll()) {
                Optional<List<MemberSource.PlacedMember>> direct = source.levelMembers(ref(level),
                        ContextHint.NONE, queryContext.get());
                if (direct.isPresent()) {
                    List<RuntimeMember> read = new ArrayList<>();
                    for (MemberSource.PlacedMember member : direct.get()) {
                        read.add(place(member));
                    }
                    List<Member> placed = new ArrayList<>();
                    int number = 0;
                    for (RuntimeMember created : inLevelOrderWithinParents(read)) {
                        created.ordinal(number++);
                        placed.add(created);
                    }
                    return List.copyOf(placed);
                }
            }
            List<RuntimeMember> current = new ArrayList<>();
            RuntimeMember all = hierarchy.visibleAll();
            if (all != null) {
                current.add(all);
            } else {
                current.addAll(roots());
            }
            List<RuntimeMember> found = new ArrayList<>();
            if (parentChild) {
                // a parent-child hierarchy is read depth by depth: the children of every member of one depth in
                // one call, so the source can answer a depth in one read (StarMemberSource: parent IN (...));
                // the members are listed in preorder afterwards
                List<RuntimeMember> wave = new ArrayList<>(current);
                while (!wave.isEmpty()) {
                    loadChildren(wave);
                    List<RuntimeMember> next = new ArrayList<>();
                    for (RuntimeMember member : wave) {
                        next.addAll(member.ownChildren());
                    }
                    wave = next;
                }
            }
            collect(current, level, found);
            int ordinal = 0;
            for (RuntimeMember member : found) {
                member.ordinal(ordinal++);
            }
            return List.copyOf(found);
        } finally {
            lock.unlock();
        }
    }

    private void collect(List<RuntimeMember> members, RuntimeLevel target, List<RuntimeMember> found) {
        Set<RuntimeMember> above = Collections.newSetFromMap(new IdentityHashMap<>());
        for (RuntimeMember member : members) {
            if (member.getLevel() == target && !parentChild) {
                continue;
            }
            if (member.getLevel().getDepth() < target.getDepth() || parentChild) {
                above.add(member);
            }
        }
        loadChildren(new ArrayList<>(above));
        for (RuntimeMember member : members) {
            if (member.getLevel() == target
                    || parentChild && !member.isAll() && ((RuntimeLevel) member.getLevel()).def() == target) {
                found.add(member);
            }
            if (above.contains(member)) {
                collect(member.ownChildren(), target, found);
            }
        }
    }

    /** How many members the source counts for a level where its count is the members read; empty elsewhere. */
    OptionalLong memberCount(RuntimeLevel level) {
        if (level.isAll() || parentChild || level.isDepthLevel()) {
            return OptionalLong.empty();
        }
        OptionalLong known = memberCounts.get(level);
        if (known == null) {
            known = source.memberCount(ref(level));
            memberCounts.put(level, known);
        }
        return known;
    }

    /**
     * The members of a level called by the text, by name or by caption, in level order: read without the others where
     * the source can, each placed under its parent; empty to read the level whole.
     */
    Optional<List<RuntimeMember>> levelMembersCalled(RuntimeLevel level, String text, boolean caption) {
        if (level.isAll() || parentChild || level.isDepthLevel()) {
            return Optional.empty();
        }
        acquire();
        try {
            if (level.membersRead()) {
                return Optional.empty();
            }
            Optional<List<MemberSource.PlacedMember>> read;
            try {
                read = source.levelMembersCalled(ref(level), text, caption, queryContext.get());
            } catch (RuntimeException e) {
                throw named(e);
            }
            if (read.isEmpty()) {
                return Optional.empty();
            }
            List<RuntimeMember> found = new ArrayList<>();
            Set<RuntimeMember> seen = Collections.newSetFromMap(new IdentityHashMap<>());
            for (MemberSource.PlacedMember row : read.get()) {
                RuntimeMember created = place(row);
                if (seen.add(created)) {
                    found.add(created);
                }
            }
            return Optional.of(inLevelOrderWithinParents(found));
        } finally {
            lock.unlock();
        }
    }

    int cardinality(RuntimeLevel level) {
        if (level.isAll()) {
            return 1;
        }
        OptionalLong known = source.levelCardinality(ref(level));
        return known.isPresent() ? (int) Math.min(Integer.MAX_VALUE, known.getAsLong()) : level.getMembers().size();
    }

    private RuntimeMember create(RuntimeMember parent, MemberSpec spec) {
        List<Object> keyPath = new ArrayList<>(parent == null || parent.isAll() ? List.of() : parent.keyPath());
        keyPath.add(spec.key());
        RuntimeMember known = byKeyPath.get(keyPath);
        if (known != null) {
            return known;
        }
        RuntimeLevel level = levelOf(parent, spec);
        RuntimeMember member = new RuntimeMember(spec.key(), nameOf(spec, level), level, parent,
                Member.MemberType.REGULAR);
        if (spec.caption() != null) {
            member.setProperty("CAPTION", spec.caption());
            member.setCaption(spec.caption());
        }
        member.orderKey(spec.orderKey());
        spec.properties().forEach((name, value) -> {
            if (value == null) {
                return;
            }
            // a caption or a description in a language (caption.<locale>, as a source reads a caption column of a
            // language beside the name) is the member's metadata, where its caption in the language of a session is
            // looked up (MemberCaptions), no property a client lists
            if (name.startsWith("caption.") || name.startsWith("description.")) {
                member.meta(name, value);
            } else {
                member.setProperty(name, value);
            }
        });
        if (Boolean.TRUE.equals(spec.leaf())) {
            member.childrenLoaded(true);
        }
        byKeyPath.put(List.copyOf(keyPath), member);
        if (parentChild) {
            byKey.putIfAbsent(spec.key(), member);
        }
        return member;
    }

    /**
     * Reads a parent-child hierarchy whole, once: its depths -- and so its levels -- are known only from its
     * members.
     */
    void readWhole(RuntimeLevel level) {
        acquire();
        try {
            if (!wholeRead) {
                levelMembers(level.def());
                wholeRead = true;
            }
        } finally {
            lock.unlock();
        }
    }

    /**
     * The member of a parent-child hierarchy with the given key -- what a source family's own read names when
     * its rows carry a member's key and not the path from the top. The first question reads the hierarchy in
     * full (the path of a member is known only from its ancestors); later ones find the member in what was
     * read.
     */
    public Optional<RuntimeMember> byKey(Level level, Object key) {
        if (!parentChild) {
            throw new IllegalStateException(hierarchy.getUniqueName()
                    + " is not parent-child: a member there is named by its key path (place)");
        }
        acquire();
        try {
            readWhole(((RuntimeLevel) level).def());
            return Optional.ofNullable(byKey.get(key));
        } finally {
            lock.unlock();
        }
    }

    /**
     * Puts members read elsewhere into the tree -- a source family's own reads, such as a native set
     * evaluation or a context-constrained read: each row is the specs of one member from the top level down,
     * so its ancestors are known from the row and nothing is read on the way. A member that is there already
     * (the same key under the same parent) is the one object it was. A placed child does not make its
     * parent's children loaded: {@link #loadChildren} later reads them all and keeps the placed objects
     * ({@code RuntimeMember.childrenInSourceOrder}). Returns the members of the rows' last specs, in row
     * order.
     */
    public List<RuntimeMember> place(List<List<MemberSpec>> rows) {
        acquire();
        try {
            RuntimeMember all = hierarchy.visibleAll();
            List<RuntimeMember> placed = new ArrayList<>(rows.size());
            for (List<MemberSpec> row : rows) {
                RuntimeMember member = all;
                for (MemberSpec spec : row) {
                    member = create(member, spec);
                }
                placed.add(member);
            }
            return placed;
        } finally {
            lock.unlock();
        }
    }

    /** The member a source placed somewhere; the members above it are read on the way when unknown. */
    private RuntimeMember place(MemberSource.PlacedMember placed) {
        return create(byKeyPath(placed.parentKeyPath()), placed.member());
    }

    private RuntimeMember byKeyPath(List<Object> keyPath) {
        if (keyPath.isEmpty()) {
            return hierarchy.visibleAll();
        }
        RuntimeMember known = byKeyPath.get(keyPath);
        if (known != null) {
            return known;
        }
        RuntimeMember parent = byKeyPath(keyPath.subList(0, keyPath.size() - 1));
        List<RuntimeMember> siblings = parent == null ? roots() : parent.ownChildren();
        for (RuntimeMember sibling : siblings) {
            if (sibling.sourceKey().equals(keyPath.get(keyPath.size() - 1))) {
                return sibling;
            }
        }
        throw new IllegalStateException("The member source names the parent " + keyPath + " in "
                + hierarchy.getUniqueName() + ", which it does not deliver");
    }

    /** The member a name path leads to, when the source answers that itself. */
    Optional<RuntimeMember> byNamePath(List<String> namePath) {
        acquire();
        try {
            return source.byNamePath(ref, namePath, queryContext.get()).map(this::place);
        } finally {
            lock.unlock();
        }
    }

    /** The members from one to another, when the source answers that itself. */
    Optional<List<Member>> range(RuntimeMember from, RuntimeMember to) {
        acquire();
        try {
            return source.range(ref(from), ref(to), queryContext.get())
                    .map(list -> list.stream().map(p -> (Member) place(p)).toList());
        } finally {
            lock.unlock();
        }
    }

    /** The member some places after another; the outer Optional is empty when the source leaves it to us. */
    Optional<Optional<RuntimeMember>> lead(RuntimeMember member, int places) {
        acquire();
        try {
            return source.lead(ref(member), places, queryContext.get()).map(answer -> answer.map(this::place));
        } finally {
            lock.unlock();
        }
    }

    /** The name of a member the source did not name: the key as text, by the shared rule. */
    private static String nameOf(MemberSpec spec, RuntimeLevel level) {
        // a truth-value level names its members false and true, whatever the source keys them by: 0/1,
        // "0"/"1" or a Boolean
        if (spec.name() == null && level.binding() instanceof LevelDef def
                && def.keyKind() == ValueKind.BOOLEAN) {
            Object key = spec.key();
            String text = String.valueOf(key).trim();
            if (key instanceof Boolean b) {
                return b.toString();
            }
            if (key instanceof Number n) {
                return n.doubleValue() != 0 ? "true" : "false";
            }
            if (text.equals("0") || text.equalsIgnoreCase("false")) {
                return "false";
            }
            if (text.equals("1") || text.equalsIgnoreCase("true")) {
                return "true";
            }
        }
        // a key of several parts without a name of its own is named by its first part, as the first key column
        // names the member where the name column is that column (LevelColumns#keys)
        Object key = spec.key() instanceof List<?> parts && parts.size() > 1 ? parts.get(0) : spec.key();
        return spec.name() != null ? spec.name()
                : MemberBase.nameOfKey(RuntimeMember.keyForEngine(key));
    }

    private RuntimeLevel levelOf(RuntimeMember parent, MemberSpec spec) {
        if (parentChild) {
            // a parent-child member sits on the level of its depth; the levels come with
            // the members
            return hierarchy.depthLevel(parent == null ? 0 : parent.getDepth() + 1);
        }
        if (spec.level() != null) {
            for (RuntimeLevel level : hierarchy.ownLevels()) {
                if (level.getName().equals(spec.level())) {
                    RuntimeLevel expected = parent == null || parent.isAll() ? hierarchy.ownLevels().get(0)
                            : ((RuntimeLevel) parent.getLevel()).childLevel();
                    if (level != expected && !parentChild) {
                        // a member placed below a level it skips makes the hierarchy ragged
                        hierarchy.raggedBySource();
                    }
                    return level;
                }
            }
            throw new IllegalStateException("The member source put member " + spec.effectiveName() + " on level "
                    + spec.level() + ", which " + hierarchy.getUniqueName() + " does not have");
        }
        if (parent == null) {
            return hierarchy.ownLevels().get(0);
        }
        RuntimeLevel parentLevel = (RuntimeLevel) parent.getLevel();
        if (parentChild && !parent.isAll()) {
            return parentLevel;
        }
        RuntimeLevel below = parentLevel.childLevel();
        if (below == null) {
            throw new IllegalStateException("The member source gave " + parent.getUniqueName()
                    + " a child, but its level is the bottom of " + hierarchy.getUniqueName());
        }
        return below;
    }
}
