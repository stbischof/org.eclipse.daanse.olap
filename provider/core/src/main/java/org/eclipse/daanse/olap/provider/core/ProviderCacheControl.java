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
package org.eclipse.daanse.olap.provider.core;

import org.eclipse.daanse.olap.runtime.RuntimeCellCache;
import org.eclipse.daanse.olap.runtime.RuntimeCube;
import org.eclipse.daanse.olap.runtime.RuntimeHierarchy;
import org.eclipse.daanse.olap.runtime.RuntimeMeasure;
import org.eclipse.daanse.olap.runtime.RuntimeMember;

import java.io.PrintWriter;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.eclipse.daanse.olap.api.cache.CacheControl;
import org.eclipse.daanse.olap.api.element.Cube;
import org.eclipse.daanse.olap.api.element.Level;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.cache.region.CellRegionShape;
import org.eclipse.daanse.olap.cache.region.CellRegionVisitor;
import org.eclipse.daanse.olap.cache.region.CrossjoinRegion;
import org.eclipse.daanse.olap.cache.region.EmptyRegion;
import org.eclipse.daanse.olap.cache.region.MemberRegion;
import org.eclipse.daanse.olap.cache.region.UnionRegion;

/**
 * Flushes what a provider context keeps. A region of cells is built from the shared shapes, so a
 * crossing means the cells both sides name and a union means the cells either names; a kept cell is
 * shown to the region with its measure and its members together. Editing members in place is not
 * offered; members change in their source, which says so through
 * {@link org.eclipse.daanse.olap.provider.api.spi.Invalidation}.
 */
public class ProviderCacheControl implements CacheControl {

    /** The hierarchies whose members a flush reaches. */
    private record Members(Set<RuntimeHierarchy> hierarchies) implements MemberSet {
    }

    private final ProviderContext context;
    private final PrintWriter trace;

    ProviderCacheControl(ProviderContext context, PrintWriter trace) {
        this.context = context;
        this.trace = trace;
    }

    private static CellRegionShape shape(CellRegion region) {
        if (region instanceof CellRegionShape shape) {
            return shape;
        }
        throw new IllegalArgumentException("A region of this provider is built by this provider, not " + region);
    }

    private static List<CellRegionShape> shapes(CellRegion... regions) {
        List<CellRegionShape> shapes = new ArrayList<>();
        for (CellRegion region : regions) {
            shapes.add(shape(region));
        }
        return shapes;
    }

    @Override
    public CellRegion createMemberRegion(Member member, boolean descendants) {
        return new MemberRegion(List.of(member), descendants);
    }

    /**
     * The members of one level between two bounds. The provider knows its levels, so the range is named
     * member by member rather than kept as a rule.
     */
    @Override
    public CellRegion createMemberRegion(boolean lowerInclusive, Member lowerMember, boolean upperInclusive,
            Member upperMember, boolean descendants) {
        Member any = lowerMember != null ? lowerMember : upperMember;
        if (any == null) {
            return new EmptyRegion();
        }
        List<Member> within = new ArrayList<>();
        for (Member member : any.getLevel().getMembers()) {
            if (isAbove(lowerMember, lowerInclusive, member) && isBelow(upperMember, upperInclusive, member)) {
                within.add(member);
            }
        }
        return within.isEmpty() ? new EmptyRegion() : new MemberRegion(within, descendants);
    }

    /** Whether the member is at or after the lower bound; a {@code null} bound lets every member through. */
    private static boolean isAbove(Member bound, boolean inclusive, Member member) {
        if (bound == null) {
            return true;
        }
        int order = Integer.compare(member.getOrdinal(), bound.getOrdinal());
        return inclusive ? order >= 0 : order > 0;
    }

    /** Whether the member is at or before the upper bound, as {@link #isAbove}. */
    private static boolean isBelow(Member bound, boolean inclusive, Member member) {
        if (bound == null) {
            return true;
        }
        int order = Integer.compare(member.getOrdinal(), bound.getOrdinal());
        return inclusive ? order <= 0 : order < 0;
    }

    @Override
    public CellRegion createCrossjoinRegion(CellRegion... regions) {
        return new CrossjoinRegion(shapes(regions));
    }

    @Override
    public CellRegion createUnionRegion(CellRegion... regions) {
        return new UnionRegion(shapes(regions));
    }

    /** Every measure of the cube: that is what a region of measures names. */
    @Override
    public CellRegion createMeasuresRegion(Cube cube) {
        List<Member> measures = cube.getMeasures();
        return measures.isEmpty() ? new EmptyRegion() : new MemberRegion(measures, false);
    }

    /** Forgets the cells the region reaches, and only those. */
    @Override
    public void flush(CellRegion region) {
        CellRegionShape shape = shape(region);
        List<Member> named = membersOf(shape);
        if (named.stream().noneMatch(ProviderCacheControl::isMeasure)) {
            // The same refusal the relational side gives: a flush is about cells, and a region
            // without measures names none.
            throw new IllegalArgumentException("Region of cells to be flushed must contain measures.");
        }
        RuntimeCellCache cache = context.cellCache();
        if (cache == null) {
            return;
        }
        for (RuntimeCube cube : cubesOf(named)) {
            // Asked the other question: not whether the region reaches a cell, but whether the cell was
            // worked out from anything the region names. A cell above the region sums facts inside it, and
            // keeping it would leave a total standing on numbers that are gone.
            cache.invalidate(cube, (measure, coordinate) -> shape.touches(withMeasure(coordinate, measure)));
        }
    }

    /** The members a region names, whatever shape it has. */
    private static List<Member> membersOf(CellRegionShape shape) {
        List<Member> named = new ArrayList<>();
        shape.accept(new CellRegionVisitor() {
            @Override
            public void visit(MemberRegion region) {
                named.addAll(region.getMembers());
            }

            @Override
            public void visit(EmptyRegion region) {
                // names nothing
            }

            @Override
            public void visit(CrossjoinRegion region) {
                // its components are visited too
            }

            @Override
            public void visit(UnionRegion region) {
                // its regions are visited too
            }
        });
        return named;
    }

    private static boolean isMeasure(Member member) {
        return member.getDimension().isMeasures();
    }

    /** The cubes the named members belong to. */
    private static Set<RuntimeCube> cubesOf(List<Member> named) {
        Set<RuntimeCube> cubes = new LinkedHashSet<>();
        for (Member member : named) {
            if (member.getDimension().getCube() instanceof RuntimeCube cube) {
                cubes.add(cube);
            }
        }
        return cubes;
    }

    private static List<Member> withMeasure(List<RuntimeMember> coordinate, RuntimeMeasure measure) {
        List<Member> all = new ArrayList<>(coordinate);
        all.add(measure);
        return all;
    }

    @Override
    public void printCacheState(PrintWriter pw, CellRegion region) {
        RuntimeCellCache cache = context.cellCache();
        pw.println(cache == null ? "no cells are kept"
                : cache.size() + " cells kept, " + cache.hits() + " hits, " + cache.misses() + " misses");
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

    @Override
    public MemberSet filter(Level level, MemberSet baseSet) {
        // A set of this provider names the hierarchies whose members are forgotten, not the members
        // themselves -- forgetting is per hierarchy. There is nothing a level could narrow, so the set
        // stands as it is. The check is still made, so a set built elsewhere is refused here too.
        return members(baseSet);
    }

    /** A set of members of this provider, as the provider builds them and not as something else does. */
    private static Members members(MemberSet set) {
        if (set instanceof Members ours) {
            return ours;
        }
        throw new IllegalArgumentException("A set of members of this provider is built by this provider, not "
                + set);
    }

    @Override
    public void flush(MemberSet set) {
        for (RuntimeHierarchy hierarchy : members(set).hierarchies()) {
            if (hierarchy.loader() != null) {
                context.invalidation().membersChanged(hierarchy.loader().ref());
            }
        }
    }

    @Override
    public void execute(MemberEditCommand cmd) {
        throw editing();
    }

    @Override
    public MemberEditCommand createCompoundCommand(List<MemberEditCommand> cmds) {
        throw editing();
    }

    @Override
    public MemberEditCommand createCompoundCommand(MemberEditCommand... cmds) {
        throw editing();
    }

    @Override
    public MemberEditCommand createDeleteCommand(Member member) {
        throw editing();
    }

    @Override
    public MemberEditCommand createDeleteCommand(MemberSet memberSet) {
        throw editing();
    }

    @Override
    public MemberEditCommand createAddCommand(Member member) {
        throw editing();
    }

    @Override
    public MemberEditCommand createMoveCommand(Member member, Member loc) {
        throw editing();
    }

    @Override
    public MemberEditCommand createSetPropertyCommand(Member member, String name, Object value) {
        throw editing();
    }

    @Override
    public MemberEditCommand createSetPropertyCommand(MemberSet set, Map<String, Object> propertyValues) {
        throw editing();
    }

    private static UnsupportedOperationException editing() {
        return new UnsupportedOperationException("Members of a provider change in their source, which invalidates"
                + " them; they are not edited in the cache");
    }

    @Override
    public void trace(String message) {
        if (trace != null) {
            trace.println(message);
        }
    }

    @Override
    public boolean isTraceEnabled() {
        return trace != null;
    }

    @Override
    public void flushSchemaCache() {
        context.invalidation().everything();
    }
}
