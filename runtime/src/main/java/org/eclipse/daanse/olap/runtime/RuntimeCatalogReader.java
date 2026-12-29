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

import org.eclipse.daanse.olap.access.KnowledgeSight;
import org.eclipse.daanse.olap.api.Context;
import org.eclipse.daanse.olap.api.DataType;
import org.eclipse.daanse.olap.api.NameResolver;
import org.eclipse.daanse.olap.api.Parameter;
import org.eclipse.daanse.olap.api.access.AccessHierarchy;
import org.eclipse.daanse.olap.api.access.AccessMember;
import org.eclipse.daanse.olap.api.access.HierarchyAccess;
import org.eclipse.daanse.olap.api.access.Role;
import org.eclipse.daanse.olap.api.access.RollupPolicy;
import org.eclipse.daanse.olap.api.calc.Calc;
import org.eclipse.daanse.olap.api.element.Perspective;
import org.eclipse.daanse.olap.api.evaluator.NativeEvaluator;
import org.eclipse.daanse.olap.api.exception.OlapRuntimeException;
import org.eclipse.daanse.olap.api.function.FunctionDefinition;
import org.eclipse.daanse.olap.api.query.IdentifierSegment;
import org.eclipse.daanse.olap.api.query.NameSegment;
import org.eclipse.daanse.olap.api.catalog.DimensionRows;
import org.eclipse.daanse.olap.api.query.Segment;
import org.eclipse.daanse.olap.api.query.component.Expression;
import org.eclipse.daanse.olap.calc.base.compiler.EvaluatorSimplifier;
import org.eclipse.daanse.olap.api.catalog.CatalogReader;
import org.eclipse.daanse.olap.api.element.Catalog;
import org.eclipse.daanse.olap.api.element.Cube;
import org.eclipse.daanse.olap.api.element.Dimension;
import org.eclipse.daanse.olap.api.element.Hierarchy;
import org.eclipse.daanse.olap.api.element.Level;
import org.eclipse.daanse.olap.api.element.MatchType;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.element.NamedSet;
import org.eclipse.daanse.olap.api.element.OlapElement;
import org.eclipse.daanse.olap.api.element.db.DatabaseSchema;
import org.eclipse.daanse.olap.api.evaluator.Evaluator;
import org.eclipse.daanse.olap.catalog.CatalogReaderBase;
import org.eclipse.daanse.olap.common.ConfigurationParameter;
import org.eclipse.daanse.olap.common.NameResolverImpl;
import org.eclipse.daanse.olap.common.Util;
import org.eclipse.daanse.olap.evaluator.NativeEvaluatorFactory;
import org.eclipse.daanse.olap.knowledge.CatalogKnowledge;
import org.eclipse.daanse.olap.provider.api.spi.CellFilter;
import org.eclipse.daanse.olap.provider.api.spi.CellQuery;
import org.eclipse.daanse.olap.provider.api.spi.CellSource;
import org.eclipse.daanse.olap.provider.api.spi.CubeRef;
import org.eclipse.daanse.olap.provider.api.spi.LevelRef;
import org.eclipse.daanse.olap.provider.api.spi.MeasureRef;
import org.eclipse.daanse.olap.provider.api.spi.QueryContext;
import org.eclipse.daanse.olap.metadata.model.PhysicalCubeDef;
import org.eclipse.daanse.olap.provider.api.spi.MemberRef;

/**
 * Answers navigation questions by walking the element tree the catalog holds.
 *
 * <p>Every method here is pure navigation: children, parents, level members, name lookup.
 * Nothing consults a backend, because the backend is the tree itself. What this reader
 * does not implement it refuses by name rather than answering {@code null}.
 */
public class RuntimeCatalogReader extends CatalogReaderBase
        implements NameResolver.Namespace {

    private final RuntimeCatalog catalog;
    private final Role role;
    private final Context<?> context;
    /** The cube this reader reads for, or null when it reads the whole catalog. */
    private final RuntimeCube cube;

    public RuntimeCatalogReader(RuntimeCatalog catalog, Role role, Context<?> context) {
        this(catalog, role, context, null);
    }

    /**
     * A reader that reads for one cube: what the cube declares comes before what the catalog
     * declares, so a set of the cube wins over a set of the same name above it.
     */
    public RuntimeCatalogReader(RuntimeCatalog catalog, Role role, Context<?> context, RuntimeCube cube) {
        this.catalog = catalog;
        this.role = role;
        this.context = context;
        this.cube = cube;
    }

    // ---- identity -------------------------------------------------------------

    @Override
    public List<? extends DatabaseSchema> getDatabaseSchemas() {
        // the provider has no database: an empty list, so DBSCHEMA rowsets answer rather than fail
        return getCatalog().getDatabaseSchemas();
    }

    @Override
    public Catalog getCatalog() {
        return catalog;
    }

    @Override
    public Context<?> getContext() {
        return context;
    }

    @Override
    public CatalogKnowledge getKnowledge() {
        return catalog.knowledgeSeenBy(role,
                target -> KnowledgeSight.sees(this, target));
    }

    @Override
    public Role getRole() {
        return role;
    }

    @Override
    public CatalogReader withLocus() {
        return this;
    }

    @Override
    public CatalogReader withoutAccessControl() {
        return catalog.reader(catalog.rootRole(), cube);
    }

    /**
     * This reader is its own namespace: a name is resolved by walking the same tree it
     * navigates, so there is nothing else to consult.
     */
    @Override
    public List<NameResolver.Namespace> getNamespaces() {
        return List.of(this);
    }


    @Override
    public OlapElement lookupCompound(OlapElement parent, List<Segment> names,
            boolean failIfNotFound, DataType category,
            MatchType matchType) {
        // what the cube defines comes first: a calculated member is no child of its parent
        if (parent instanceof RuntimeCube parentCube) {
            if (category == DataType.UNKNOWN
                    || category == DataType.MEMBER) {
                for (Member member : parentCube.calculatedMembers(null)) {
                    if (Util.matches(member, names)) {
                        return member;
                    }
                }
            }
            if ((category == DataType.UNKNOWN
                    || category == DataType.SET) && names.size() == 1) {
                NamedSet set = namedSetOf(parentCube, names.get(0));
                if (set != null) {
                    return set;
                }
            }
        }
        return new NameResolverImpl().resolve(parent,
                Util.toOlap4j(names), failIfNotFound, category,
                matchType, getNamespaces());
    }

    @Override
    public OlapElement lookupChild(OlapElement parent,
            IdentifierSegment segment) {
        return lookupChild(parent, segment, MatchType.EXACT);
    }

    @Override
    public OlapElement lookupChild(OlapElement parent,
            IdentifierSegment segment, MatchType matchType) {
        Segment name = Util.convert(segment);
        OlapElement child = parent.lookupChild(this, name, matchType);
        return child != null ? child : definedOnCube(parent, name);
    }

    /**
     * The set of this name a query on the cube sees: the cube declares it, or the catalog above it
     * does. A set another cube declares is none of this cube's business.
     */
    private NamedSet namedSetOf(RuntimeCube onCube, Segment name) {
        if (onCube != null) {
            for (NamedSet set : onCube.getNamedSets()) {
                if (name.matches(set.getName())) {
                    return set;
                }
            }
        }
        for (NamedSet set : catalog.namedSets()) {
            if (name.matches(set.getName())) {
                return set;
            }
        }
        return null;
    }

    /**
     * What a cube defines under a parent: a calculated member is no child of its parent member and
     * no root of its hierarchy, a named set no child of the cube, so the elements do not find them.
     */
    private OlapElement definedOnCube(OlapElement parent, Segment name) {
        if (parent instanceof RuntimeCube parentCube) {
            return namedSetOf(parentCube, name);
        }
        if (parent instanceof NamedSet) {
            // a set has no children, and one not yet resolved cannot even say its hierarchy: WITH SET [Channel]
            // must leave [Channel].[Channel] to the dimension
            return null;
        }
        Hierarchy hierarchy = parent instanceof Dimension dimension ? dimension.getHierarchy()
                : parent.getHierarchy();
        if (hierarchy == null) {
            return null;
        }
        Member parentMember = parent instanceof Member member ? member : null;
        // by name every formula of the cube is found, a KPI's hidden helpers included
        for (Member calculated : mayBeSeen(hierarchy) && hierarchy.getDimension().getCube() instanceof RuntimeCube own
                ? own.calculatedMembers(hierarchy) : List.<Member>of()) {
            if (calculated.getParentMember() == parentMember && name.matches(calculated.getName())) {
                return calculated;
            }
        }
        return null;
    }

    // ---- structure ------------------------------------------------------------

    @Override
    public List<Cube> getCubes() {
        List<Cube> cubes = new ArrayList<>();
        for (Cube cube : catalog.getCubes()) {
            if (role == null || role.canAccess(cube)) {
                cubes.add(cube);
            }
        }
        return cubes;
    }

    /** The perspectives of the cubes the role may access: SSAS gives a perspective no rights of its own. */
    @Override
    public List<Perspective> getPerspectives() {
        List<Perspective> perspectives = new ArrayList<>();
        for (Perspective perspective : catalog.getPerspectives()) {
            if (role == null || role.canAccess(perspective.getCube())) {
                perspectives.add(perspective);
            }
        }
        return perspectives;
    }

    // ---- members --------------------------------------------------------------

    /**
     * The roots of a hierarchy are the members of its top level, calculated ones included. A name written
     * without its hierarchy, {[Employee Salary]} on an axis, is looked up among these roots, so a calculated
     * measure left out here is a measure a client cannot name that way, while a stored one can.
     */
    @Override
    public List<Member> getHierarchyRootMembers(Hierarchy hierarchy) {
        List<? extends Level> levels = hierarchy.getLevels();
        if (levels.isEmpty()) {
            return hierarchy.getRootMembers();
        }
        if (!restricts(hierarchy)) {
            return getLevelMembers(levels.get(0), true);
        }
        // a role that starts below the top sees the members of its top level as the roots
        int top = role.getAccessDetails(hierarchy).getTopLevelDepth();
        List<Member> roots = top <= 0 ? hierarchy.getRootMembers() : levels.get(top).getMembers();
        List<Member> seen = new ArrayList<>(visible(shown(roots)));
        seen.addAll(getCalculatedMembers(levels.get(Math.max(top, 0))));
        return seen;
    }

    @Override
    public Member getHierarchyDefaultMember(Hierarchy hierarchy) {
        Member preferred = hierarchy.getDefaultMember();
        // A hierarchy the role does not see at all still stands at its default member in every
        // cell; only a hierarchy seen in part may have to start somewhere else.
        if (role != null && role.getAccess(hierarchy) == AccessHierarchy.NONE) {
            return preferred;
        }
        // a member the role names stands before the hierarchy's own default and before the aggregate of the roots
        // the role sees (RoleBinder made sure the role sees it)
        Optional<Member> named = role == null ? Optional.empty() : role.getDefaultMember(hierarchy);
        if (named.isPresent()) {
            return substitute(named.get());
        }
        if (!restricts(hierarchy) || (preferred != null && role.canAccess(preferred))) {
            return preferred == null ? null : substitute(preferred);
        }
        List<Member> roots = getHierarchyRootMembers(hierarchy);
        if (roots.isEmpty()) {
            return hierarchy.getNullMember();
        }
        // measures aggregate nothing: a role that hides the default measure stands at the first one it sees; a
        // stand-in over several measures is no Measure
        if (hierarchy.getDimension() != null && hierarchy.getDimension().isMeasures()) {
            return roots.get(0);
        }
        // Where a query stands when it names nothing of a hierarchy the role sees only in part:
        //
        //   one root visible   the role has only one place to stand, so it stands there
        //   several roots      a stand-in for the all member; the rollup decides what it holds: FULL and PARTIAL
        //                      the aggregate of the visible roots, HIDDEN nothing at all
        //
        // The stand-in is what carries the aggregate; see RuntimeLimitedMember, which reads the rollup. It shows the
        // first visible root -- its name, its level -- ([Store].defaultMember is [Mexico], [Store].level.members the
        // countries the role sees).
        if (roots.size() > 1 && preferred != null && preferred.isAll()
                && stored(roots.get(0)) instanceof RuntimeMember first) {
            return rollupOfVisibleRoots(hierarchy, first);
        }
        // A hierarchy without an all member whose default the role hides: above several visible roots the query stands
        // at their aggregate, whatever the rollup, with the same stand-in.
        if (roots.size() > 1 && preferred != null && !preferred.isAll() && !hierarchy.hasAll()
                && stored(roots.get(0)) instanceof RuntimeMember first) {
            return rollupOfVisibleRoots(hierarchy, first);
        }
        return roots.get(0);
    }

    /** The all member as a role that starts below the top sees it: the aggregate of its own roots. */
    private Member rollupOfVisibleRoots(Hierarchy hierarchy, RuntimeMember all) {
        synchronized (rootRollups) {
            return rootRollups.computeIfAbsent(hierarchy, h -> new RuntimeLimitedMember(all,
                    role.getAccessDetails(h), () -> getHierarchyRootMembers(h)));
        }
    }

    @Override
    public List<Member> getLevelMembers(Level level, boolean includeCalculated) {
        // what a virtual cube holds for its formulas only is in no list; RuntimeHierarchy.lookupChild finds it by name
        List<Member> listed = listed(level, visible(notHidden(level.getMembers())));
        if (!includeCalculated) {
            return listed;
        }
        List<Member> calculated = listed(level, getCalculatedMembers(level));
        if (calculated.isEmpty()) {
            return listed;
        }
        List<Member> all = new ArrayList<>(listed);
        all.addAll(calculated);
        return all;
    }

    /** Leaves out what a virtual cube holds for its formulas only (RuntimeHierarchy.formulaOnly). */
    private static List<Member> listed(Level level, List<Member> members) {
        if (!(level.getHierarchy() instanceof RuntimeHierarchy hierarchy)) {
            return members;
        }
        List<Member> listed = members.stream().filter(hierarchy::lists).toList();
        return listed.size() == members.size() ? members : listed;
    }

    @Override
    public List<Member> getLevelMembers(Level level, Evaluator evaluator) {
        return notHidden(level.getMembers());
    }

    @Override
    public List<Member> getLevelMembers(Level level, boolean includeCalculated, Evaluator evaluator) {
        return getLevelMembers(level, includeCalculated);
    }

    @Override
    public int getLevelCardinality(Level level, boolean approximate, boolean materialize) {
        if (approximate) {
            OptionalLong counted = countedUnread(level);
            if (counted.isPresent()) {
                return (int) Math.min(Integer.MAX_VALUE, counted.getAsLong());
            }
        }
        // as many as a client is shown: a member the level hides stands nowhere, so it counts nowhere, and a
        // member the role does not let it see counts neither
        return visible(notHidden(level.getMembers())).size();
    }

    /**
     * The members a client is shown on a level not read yet, as the source counts them; empty where the role restricts
     * the hierarchy or a member can be hidden, so only the members tell.
     */
    private OptionalLong countedUnread(Level level) {
        if (!(level instanceof RuntimeLevel runtime) || runtime.isAll() || runtime.membersRead()
                || !(level.getHierarchy() instanceof RuntimeHierarchy hierarchy) || hierarchy.loader() == null
                || hierarchy.isRagged() || restricts(hierarchy)) {
            return OptionalLong.empty();
        }
        return hierarchy.loader().memberCount(runtime);
    }

    @Override
    public List<Member> getLevelMembersCalled(Level level, String text, boolean caption) {
        if (level instanceof RuntimeLevel runtime && level.getHierarchy() instanceof RuntimeHierarchy hierarchy
                && hierarchy.loader() != null) {
            Optional<List<RuntimeMember>> read = hierarchy.loader().levelMembersCalled(runtime, text,
                    caption);
            if (read.isPresent()) {
                List<Member> members = new ArrayList<>(listed(level, visible(notHidden(read.get()))));
                for (Member calculated : listed(level, getCalculatedMembers(level))) {
                    if (called(calculated, text, caption)) {
                        members.add(calculated);
                    }
                }
                return members;
            }
        }
        return super.getLevelMembersCalled(level, text, caption);
    }

    private static boolean called(Member member, String text, boolean caption) {
        return text.equalsIgnoreCase(caption ? member.getCaption() : member.getName());
    }

    @Override
    public List<Member> getMemberChildren(Member member) {
        return member instanceof RuntimeMember m ? visible(shown(m.childMembers())) : List.of();
    }

    @Override
    public List<Member> getMemberChildren(Member member, Evaluator evaluator) {
        return getMemberChildren(member);
    }

    /** The faces of members whose cells this role sees only in part; one face per member and reader. */
    private final Map<Member, Member> limited = new IdentityHashMap<>();

    /** The face of an all member that stands for the roots this role sees; one per hierarchy and reader. */
    private final Map<Hierarchy, Member> rootRollups = new IdentityHashMap<>();

    /** Whether the role restricts anything in the hierarchy; if not, the members pass as they are. */
    private boolean restricts(Hierarchy hierarchy) {
        if (role == null || hierarchy == null) {
            return false;
        }
        AccessHierarchy access = role.getAccess(hierarchy);
        if (access == AccessHierarchy.ALL) {
            return false;
        }
        // The measures follow their cube: a role that reaches the cube reads its measures, unless a
        // grant on the measures themselves says otherwise.
        return !hierarchy.getDimension().isMeasures()
                || access == AccessHierarchy.CUSTOM;
    }

    /**
     * The members a client is shown where these stand: a member its level hides steps aside and its own
     * children take its place, which is what gives a ragged hierarchy its gaps. A hidden child of a
     * hidden member is dealt with on the way, so a whole run of empty steps collapses into one.
     */
    private List<Member> shown(List<? extends Member> members) {
        if (members.isEmpty() || !members.get(0).getHierarchy().isRagged()) {
            return List.copyOf(members);
        }
        List<Member> result = new ArrayList<>(members.size());
        for (Member member : members) {
            if (member.isHidden()) {
                result.addAll(shown(member instanceof RuntimeMember m ? m.childMembers() : List.of()));
            } else {
                result.add(member);
            }
        }
        return result;
    }

    /**
     * The members of a level a client is shown: one its level hides stands nowhere, not even on its own
     * level. Unlike under a parent, nothing takes its place here -- a level is a list, not a step.
     */
    private static List<Member> notHidden(List<? extends Member> members) {
        if (members.isEmpty() || !members.get(0).getHierarchy().isRagged()) {
            return List.copyOf(members);
        }
        return members.stream().filter(member -> !member.isHidden()).map(Member.class::cast).toList();
    }

    /** What the role may see of the members, each as the role sees it. */
    private List<Member> visible(List<? extends Member> members) {
        if (members.isEmpty() || !restricts(members.get(0).getHierarchy())) {
            return List.copyOf(members);
        }
        List<Member> seen = new ArrayList<>(members.size());
        for (Member member : members) {
            if (role.canAccess(member)) {
                seen.add(substitute(member));
            }
        }
        return seen;
    }

    private static Member stored(Member member) {
        return member instanceof RuntimeMember pm ? pm.stored() : member;
    }

    /**
     * The key path of a stored member as the rows of its dimension carry it (DimensionRows): a role's stand-in
     * answers with the member it stands for; {@code null} for a calculated or All member, which is in no row.
     */
    protected static List<Object> keyPathOf(Member member) {
        return stored(member) instanceof RuntimeMember stored && !stored.isCalculated() && !stored.isAll()
                ? stored.keyPath() : null;
    }

    /** Reads the children of many members with one call per hierarchy instead of one per member. */
    private static void preloadChildren(List<Member> members) {
        Map<MemberLoader, List<RuntimeMember>> byLoader = new LinkedHashMap<>();
        for (Member m : members) {
            if (m instanceof RuntimeMember pm && m.getHierarchy() instanceof RuntimeHierarchy h
                    && h.loader() != null && !pm.childrenLoaded() && !pm.isCalculated()) {
                byLoader.computeIfAbsent(h.loader(), l -> new ArrayList<>()).add(pm);
            }
        }
        byLoader.forEach(MemberLoader::loadChildren);
    }

    @Override
    public List<Member> getMemberChildren(List<Member> members) {
        preloadChildren(members);
        List<Member> all = new ArrayList<>();
        for (Member m : members) {
            all.addAll(getMemberChildren(m));
        }
        return all;
    }

    @Override
    public List<Member> getMemberChildren(List<Member> members, Evaluator evaluator) {
        return getMemberChildren(members);
    }

    @Override
    public Member getMemberParent(Member member) {
        Member parent = member.getParentMember();
        // a hidden parent is skipped, as the unique name leaves it out: the parent of [DE].[Berlin] below a hidden [DE]
        // is [DE]
        while (parent != null && !parent.isAll() && parent.isHidden()) {
            parent = parent.getParentMember();
        }
        if (parent == null || !restricts(member.getHierarchy())) {
            return parent;
        }
        // A role that starts below the top of the hierarchy reaches nothing above it, however far
        // the grants of single members read.
        HierarchyAccess access =
                role.getAccessDetails(member.getHierarchy());
        if (access != null && parent.getLevel().getDepth() < access.getTopLevelDepth()) {
            return null;
        }
        return role.canAccess(parent) ? substitute(parent) : null;
    }

    @Override
    public int getMemberDepth(Member member) {
        return member.getDepth();
    }

    /**
     * Every member above this one that the role reaches, nearest first, each with the face the
     * role gives it; the walk stops where the role stops.
     *
     * <p>Walked here rather than asked of the member: a member answers that question by
     * asking its catalogue reader, so delegating back to it is an infinite recursion that
     * ends as a stack overflow rather than as an answer.
     */
    @Override
    public void getMemberAncestors(Member member, List<Member> ancestors) {
        for (Member parent = getMemberParent(member); parent != null; parent = getMemberParent(parent)) {
            ancestors.add(parent);
        }
    }

    @Override
    public Member getLeadMember(Member member, int n) {
        if (n == 0 || member.isNull()) {
            // the null member has no neighbours; its index of -1 among the siblings would make NextMember answer the
            // first member
            return member;
        }
        if (member.isCalculated() && !member.isMeasure()
                && !(member instanceof org.eclipse.daanse.olap.api.element.VisualTotalMember)) {
            // a calculated member, as one aggregating the members of a slicer, is not among the members of its level:
            // it has no neighbours, PrevMember, NextMember and Lag(n) are the null member, as the SQL way's reader
            // answers. A visual total stands for its member and keeps its neighbours
            return member.getHierarchy().getNullMember();
        }
        // a source may know the neighbour without the level being read
        if (stored(member) instanceof RuntimeMember pm && pm.getHierarchy() instanceof RuntimeHierarchy h
                && h.loader() != null && !restricts(h)) {
            Optional<Optional<RuntimeMember>> answer = h.loader().lead(pm, n);
            if (answer.isPresent()) {
                return answer.get().map(m -> (Member) m).orElse(member.getHierarchy().getNullMember());
            }
        }
        List<Member> siblings = getLevelMembers(member.getLevel(), false);
        int target = siblings.indexOf(substitute(member)) + n;
        return target < 0 || target >= siblings.size()
                ? member.getHierarchy().getNullMember()
                : siblings.get(target);
    }

    @Override
    public int compareMembersHierarchically(Member m1, Member m2) {
        if (m1 == m2) {
            return 0;
        }
        List<Member> path1 = pathFromRoot(m1);
        List<Member> path2 = pathFromRoot(m2);
        int common = Math.min(path1.size(), path2.size());
        for (int i = 0; i < common; i++) {
            Member a = path1.get(i);
            Member b = path2.get(i);
            if (a != b) {
                List<Member> siblings = i == 0 ? getHierarchyRootMembers(a.getHierarchy())
                        : getMemberChildren(path1.get(i - 1));
                return Integer.compare(position(siblings, a), position(siblings, b));
            }
        }
        // one is an ancestor of the other: the ancestor comes first
        return Integer.compare(path1.size(), path2.size());
    }

    /** Where a member stands among its siblings; a calculated member is none of them and comes last. */
    private static int position(List<Member> siblings, Member member) {
        int index = siblings.indexOf(member);
        return index < 0 ? Integer.MAX_VALUE : index;
    }

    private List<Member> pathFromRoot(Member member) {
        List<Member> path = new ArrayList<>();
        for (Member m = member; m != null; m = getMemberParent(m)) {
            path.add(0, m);
        }
        return path;
    }

    /** Every member is in memory, so the count is always known. */
    @Override
    public int getChildrenCountFromCache(Member member) {
        return getMemberChildren(member).size();
    }

    /** Each child with how far the role reaches into it; without a role every child is fully accessible. */
    @Override
    public Map<? extends Member, AccessMember> getMemberChildrenWithDetails(
            Member member, Evaluator evaluator) {
        Map<Member, AccessMember> children = new LinkedHashMap<>();
        for (Member child : getMemberChildren(member, evaluator)) {
            children.put(child, accessTo(child));
        }
        return children;
    }

    /** ALL when everything below the member is granted too, CUSTOM when only a part of it is. */
    private AccessMember accessTo(Member member) {
        if (!restricts(member.getHierarchy())) {
            return AccessMember.ALL;
        }
        HierarchyAccess access = role.getAccessDetails(member.getHierarchy());
        Member source = stored(member);
        if (access == null) {
            return AccessMember.ALL;
        }
        AccessMember granted = access.getAccess(source);
        if (granted == AccessMember.ALL
                && access.hasInaccessibleDescendants(source)) {
            return AccessMember.CUSTOM;
        }
        return granted;
    }

    @Override
    public List<Member> lookupMemberChildrenByNames(Member parent,
            List<NameSegment> names, MatchType matchType) {
        List<Member> found = new ArrayList<>();
        for (NameSegment name : names) {
            Member child = lookupMemberChildByName(parent, name, matchType);
            if (child != null) {
                found.add(child);
            }
        }
        return found;
    }

    @Override
    public Member getMemberByUniqueName(List<Segment> uniqueNameParts, boolean failIfNotFound) {
        return getMemberByUniqueName(uniqueNameParts, failIfNotFound, MatchType.EXACT);
    }

    @Override
    public Member getMemberByUniqueName(List<Segment> uniqueNameParts, boolean failIfNotFound, MatchType matchType) {
        Member direct = byNamePath(uniqueNameParts);
        if (direct != null) {
            return role == null || role.canAccess(direct) ? substitute(direct) : null;
        }
        for (Cube cube : searchedCubes()) {
            OlapElement element = lookupCompound(cube, uniqueNameParts, false,
                    DataType.MEMBER, matchType);
            if (element instanceof Member member) {
                return member;
            }
        }
        if (failIfNotFound) {
            throw new OlapRuntimeException(
                    "Member not found: " + Util.implode(uniqueNameParts));
        }
        return null;
    }

    /**
     * The cubes a unique name is looked up in: the reader's own cube, else every cube of the catalog. A
     * cube's reader answers its own measures and its own use of a shared dimension, so a measure two cubes
     * name alike comes from the cube asked.
     */
    private List<? extends Cube> searchedCubes() {
        return cube != null ? List.of(cube) : getCubes();
    }

    /**
     * A member by [Dim].[Hier].[name]…, asked of the source in one go when it answers name paths, so
     * that no level on the way is read.
     */
    private Member byNamePath(List<Segment> parts) {
        if (parts.size() < 3 || !parts.stream().allMatch(p -> p instanceof NameSegment)) {
            return null;
        }
        List<String> names = parts.stream().map(p -> ((NameSegment) p).getName())
                .toList();
        for (Cube cube : searchedCubes()) {
            for (Hierarchy hierarchy : cube.getHierarchies()) {
                if (hierarchy instanceof RuntimeHierarchy h && h.loader() != null
                        && h.getDimension().getName().equalsIgnoreCase(names.get(0))
                        && h.getName().equalsIgnoreCase(names.get(1))) {
                    List<String> path = new ArrayList<>(names.subList(2, names.size()));
                    if (h.hasAll() && !path.isEmpty() && path.get(0).equalsIgnoreCase(h.getAllMember().getName())) {
                        path.remove(0);
                    }
                    if (!path.isEmpty()) {
                        return h.loader().byNamePath(path).orElse(null);
                    }
                }
            }
        }
        return null;
    }

    /** A calculated member defined on one of the cubes. */
    @Override
    public Member getCalculatedMember(List<Segment> nameParts) {
        for (Member member : getCalculatedMembers()) {
            if (Util.matches(member, nameParts)) {
                return member;
            }
        }
        return null;
    }

    /** A named set defined on one of the cubes. */
    @Override
    public NamedSet getNamedSet(List<Segment> nameParts) {
        if (nameParts.size() != 1) {
            return null;
        }
        return namedSetOf(cube, nameParts.get(0));
    }

    @Override
    public Member substitute(Member member) {
        // a measure rolls nothing up: under a role that sees only some measures it stays the measure it is; wrapped, it
        // would stand in the context as a member that is no Measure
        if (member == null || member.isCalculated() || member.isMeasure() || !restricts(member.getHierarchy())) {
            return member;
        }
        HierarchyAccess access = role.getAccessDetails(member.getHierarchy());
        if (access != null && access.getTopLevelDepth() > 0 && stored(member) instanceof RuntimeMember above
                && above.getLevel().getDepth() < access.getTopLevelDepth()) {
            // its children are above where the role starts, so it stands for the roots the role sees
            return rollupOfVisibleRoots(member.getHierarchy(), above);
        }
        if (access == null || access.getRollupPolicy() == RollupPolicy.FULL
                || !(stored(member) instanceof RuntimeMember source) || !access.hasInaccessibleDescendants(source)) {
            return stored(member);
        }
        synchronized (limited) {
            return limited.computeIfAbsent(source, m -> new RuntimeLimitedMember(source, access, this));
        }
    }

    @Override
    public boolean isVisible(Member member) {
        return !member.isHidden() && (role == null || role.canAccess(member));
    }

    @Override
    public boolean isDrillable(Member member) {
        return !getMemberChildren(member).isEmpty();
    }

    @Override
    public List<Member> getCalculatedMembers() {
        // the reader of a cube names the formulas of that cube, not of every cube it may see
        //; the catalog's reader names them all
        List<Member> all = new ArrayList<>();
        for (Cube cube : this.cube != null ? List.<Cube>of(this.cube) : getCubes()) {
            for (Member member : ((RuntimeCube) cube).calculatedMembers(null)) {
                if (mayBeSeen(member.getHierarchy())) {
                    all.add(member);
                }
            }
        }
        return all;
    }

    @Override
    public List<Member> getCalculatedMembers(Level level) {
        List<Member> found = new ArrayList<>();
        for (Member member : getCalculatedMembers(level.getHierarchy())) {
            if (member.getLevel() == level) {
                found.add(member);
            }
        }
        return found;
    }

    @Override
    public List<Member> getCalculatedMembers(Hierarchy hierarchy) {
        // A hierarchy the role may not see has no members it may see, the calculated ones included -
        // the same question this reader asks of a cube, a dimension and a hierarchy already.
        // The helper measures that carry a KPI's expressions are the KPI's, not the client's: a member list
        // (AllMembers, a level with its formulas) leaves them out, a lookup by name finds them.
        return mayBeSeen(hierarchy) && hierarchy.getDimension().getCube() instanceof RuntimeCube cube
                ? cube.calculatedMembers(hierarchy).stream().filter(m -> !RuntimeBinder.isKpiHelper(m)).toList()
                : List.of();
    }

    /** Whether the role of this reader may see that hierarchy. */
    private boolean mayBeSeen(Hierarchy hierarchy) {
        return role == null || role.canAccess(hierarchy);
    }

    // ---- name lookup ----------------------------------------------------------

    /**
     * The child of this name; failing that, with BEFORE or AFTER, the nearest child before or after the name
     * in the children's order (CurrentDateMember asks for the month before a month that has no member). Names
     * that are numbers compare as numbers, so that "9" comes before "10"; other names by their text.
     */
    @Override
    public Member lookupMemberChildByName(Member parent, Segment segment, MatchType matchType) {
        List<Member> children = getMemberChildren(parent);
        for (Member child : children) {
            if (segment.matches(child.getName())) {
                return child;
            }
        }
        for (Member calculated : getCalculatedMembers(parent.getHierarchy())) {
            if (calculated.getParentMember() == parent && segment.matches(calculated.getName())) {
                return calculated;
            }
        }
        if (matchType == MatchType.BEFORE || matchType == MatchType.AFTER) {
            String wanted = segment instanceof NameSegment named ? named.getName()
                    : segment.toString();
            Member best = null;
            for (Member child : children) {
                int order = compareNames(child.getName(), wanted);
                if (matchType == MatchType.BEFORE && order < 0) {
                    best = child;   // the last one before: children come in their order
                } else if (matchType == MatchType.AFTER && order > 0) {
                    return child;   // the first one after
                }
            }
            return best;
        }
        // FIRST and LAST stand for the first or last child when the name is not there (a lookup that switched
        // from AFTER to FIRST below an inexact hit found nothing)
        if (matchType == MatchType.FIRST && !children.isEmpty()) {
            return children.get(0);
        }
        if (matchType == MatchType.LAST && !children.isEmpty()) {
            return children.get(children.size() - 1);
        }
        return null;
    }

    private static int compareNames(String a, String b) {
        try {
            return Double.compare(Double.parseDouble(a), Double.parseDouble(b));
        } catch (NumberFormatException notNumbers) {
            return a.compareToIgnoreCase(b);
        }
    }

    @Override
    public OlapElement getElementChild(OlapElement parent, Segment segment) {
        return getElementChild(parent, segment, MatchType.EXACT);
    }

    @Override
    public OlapElement getElementChild(OlapElement parent, Segment segment, MatchType matchType) {
        OlapElement child = parent.lookupChild(this, segment, matchType);
        return child != null ? child : definedOnCube(parent, segment);
    }

    /**
     * {@code null}: there is no native path here. A provider that cannot push a set
     * expression down to a backend says so by declining, and the engine then evaluates the
     * expression itself, which is the whole point of this provider.
     */
    @Override
    public NativeEvaluator getNativeSetEvaluator(
            FunctionDefinition function,
            Expression[] args,
            Evaluator evaluator, Calc calc) {
        NativeEvaluatorFactory natively =
                RuntimeContext.of(context).nativeEvaluatorFactory();
        if (natively == null || !evaluator.nativeEnabled()) {
            return null;
        }
        // The same order the relational way asks in: the evaluator is simplified to the context the
        // function really depends on, so that two calls that mean the same thing ask the same question.
        return natively.createEvaluator(
                EvaluatorSimplifier.simplifyEvaluator(calc, evaluator),
                function, args, context.getConfig().enableNativeFilter());
    }

    /**
     * {@code null}: this provider defines no catalog parameters. A query may still declare
     * its own; those never reach here.
     */
    @Override
    public Parameter getParameter(String name) {
        for (Parameter parameter : catalog.getParameters()) {
            if (parameter.getName().equals(name)) {
                return parameter;
            }
        }
        // the last step of the lookup, as on the relational route: a key the configuration sets
        return ConfigurationParameter.of(context, name).orElse(null);
    }

    /**
     * The members of a level between two bounds, inclusive, in declaration order.
     *
     * <p>An empty range when the bounds are the wrong way round, which is what a range
     * expression like {@code [a]:[b]} expects rather than an error.
     */
    @Override
    public void getMemberRange(Level level, Member startMember, Member endMember,
            List<Member> list) {
        if (stored(startMember) instanceof RuntimeMember from && stored(endMember) instanceof RuntimeMember to
                && level.getHierarchy() instanceof RuntimeHierarchy h && h.loader() != null && !restricts(h)) {
            Optional<List<Member>> answer = h.loader().range(from, to);
            if (answer.isPresent()) {
                list.addAll(answer.get());
                return;
            }
        }
        List<Member> members = getLevelMembers(level, false);
        int from = members.indexOf(substitute(startMember));
        int to = members.indexOf(substitute(endMember));
        if (from < 0 || to < 0 || from > to) {
            return;
        }
        list.addAll(members.subList(from, to + 1));
    }


    /**
     * The rows of a dimension projected to the key paths of levels of different hierarchies: the member source's
     * rows where it names rows of the dimension beside its facts ({@code MemberSource.rows}); else the facts are the
     * rows -- a pair without facts does not stand together, where SSAS reads the dimension table and would. A cube
     * drawing on others asks each cube it draws on that has the dimension, each group asking the facts it reads;
     * a context without a source of rows or facts restricts nothing. The rows are kept per catalog, by cube, levels
     * and the members they were narrowed to, until members or cells change.
     */
    @Override
    public Optional<DimensionRows> rowsOf(
            Cube onCube, List<Level> levels,
            Map<Level, Set<Member>> among) {
        if (!(onCube instanceof RuntimeCube on) || levels.isEmpty()) {
            return Optional.empty();
        }
        List<RuntimeLevel> read = new ArrayList<>(levels.size());
        List<MemberLoader> loaders = new ArrayList<>(levels.size());
        Dimension dimension = null;
        for (Level level : levels) {
            if (!(level instanceof RuntimeLevel own) || !(level.getHierarchy() instanceof RuntimeHierarchy h)
                    || h.loader() == null || level.isParentChild() || h.isRagged() || level.isAll()
                    || loaders.contains(h.loader())
                    || (dimension != null && !dimension.equals(level.getDimension()))) {
                return Optional.empty();
            }
            dimension = level.getDimension();
            read.add(own);
            loaders.add(h.loader());
        }
        // the narrowing as key paths, one set per level in the order of the levels; a level without one is open
        List<Set<List<Object>>> narrowed = new ArrayList<>(levels.size());
        for (Level level : levels) {
            Set<Member> members = among.get(level);
            if (members == null) {
                narrowed.add(null);
                continue;
            }
            Set<List<Object>> keyPaths = new HashSet<>();
            for (Member member : members) {
                List<Object> keyPath = keyPathOf(member);
                if (keyPath != null) {
                    keyPaths.add(keyPath);
                }
            }
            // members that restrict nothing (All, calculated) leave the level open
            narrowed.add(keyPaths.isEmpty() ? null : keyPaths);
        }
        List<String> levelNames = levels.stream().map(Level::getUniqueName).toList();
        List<Object> key = List.of(on.getName(), levelNames, narrowed.stream()
                .map(set -> set == null ? Set.<List<Object>>of(List.of((Object) "*")) : set).toList());
        Set<List<List<Object>>> rows = catalog.dimensionRows(key, k -> readRows(on, read, loaders, narrowed));
        if (rows == null) {
            return Optional.empty();
        }
        return Optional.of(new DimensionRows(rows,
                RuntimeCatalogReader::keyPathOf));
    }

    /**
     * The rows the source names, narrowed here; else the facts grouped by the levels under the narrowing.
     * {@code null} when neither can tell.
     */
    private Set<List<List<Object>>> readRows(RuntimeCube on, List<RuntimeLevel> levels,
            List<MemberLoader> loaders, List<Set<List<Object>>> narrowed) {
        List<LevelRef> refs = new ArrayList<>(levels.size());
        for (int i = 0; i < levels.size(); i++) {
            refs.add(loaders.get(i).ref(levels.get(i)));
        }
        Optional<Set<List<List<Object>>>> named = loaders.get(0).source().rows(refs,
                QueryContext.UNBOUNDED);
        if (named.isPresent()) {
            Set<List<List<Object>>> kept = new LinkedHashSet<>();
            for (List<List<Object>> row : named.get()) {
                if (row.size() == levels.size() && carries(row, narrowed)) {
                    kept.add(row);
                }
            }
            return kept;
        }
        CellSource cells = RuntimeContext.of(context).cellSource();
        if (cells == null) {
            return null;
        }
        // the facts of each group of the cube whose cube has the dimension: one set for a cube over its own facts, one
        // per base cube for a cube folded from others. A base cube the fold took no measure from has no group and is
        // not asked: a group without a measure is no group
        // keyed by the facts asked: a cube and a group over a set of its own are asked apart
        Map<String, String[]> factsAndMeasure = new LinkedHashMap<>();
        Dimension dimension = levels.get(0).getDimension();
        for (RuntimeMeasureGroup group : on.getMeasureGroups()) {
            PhysicalCubeDef facts = group.origin();
            if (facts.name().equals(on.getName())) {
                // the cube's own facts, asked with its first stored measure as it lists them; a group over a set of
                // its own, if it varies by the dimension, with its own first measure
                if (group.hasFactsOfItsOwn() && !group.reaches(dimension)) {
                    continue;
                }
                String key = group.hasFactsOfItsOwn() ? facts.name() + "\u0000" + group.getName() : facts.name();
                group.getMeasures().stream().findFirst().ifPresent(
                        measure -> factsAndMeasure.putIfAbsent(key, new String[] { facts.name(), measure.getName() }));
            } else if (facts.dimensions().stream().anyMatch(d -> d.name().equals(dimension.getName()))
                    && !facts.measures().isEmpty()) {
                // a base cube's facts, asked with a measure under the name the base cube gives it
                factsAndMeasure.putIfAbsent(facts.name(),
                        new String[] { facts.name(), facts.measures().get(0).name() });
            }
        }
        if (factsAndMeasure.isEmpty()) {
            return null;
        }
        List<CellFilter> filters = new ArrayList<>();
        for (int i = 0; i < levels.size(); i++) {
            if (narrowed.get(i) == null) {
                continue;
            }
            List<MemberRef> members = new ArrayList<>();
            for (List<Object> keyPath : narrowed.get(i)) {
                members.add(new MemberRef(refs.get(i), keyPath));
            }
            filters.add(new CellFilter.In(loaders.get(i).ref(), members));
        }
        CellFilter filter = filters.isEmpty()
                ? new CellFilter.All()
                : filters.size() == 1 ? filters.get(0)
                        : new CellFilter.And(filters);
        Set<List<List<Object>>> rows = new LinkedHashSet<>();
        for (String[] facts : factsAndMeasure.values()) {
            CellQuery query = new CellQuery(
                    new CubeRef(facts[0]),
                    List.of(new MeasureRef(facts[0], facts[1])), refs, filter);
            cells.fetch(query, QueryContext.UNBOUNDED,
                    (coordinate, measure, value) -> {
                        // a source may answer more than asked: coordinates the filter excludes, or members above
                        // the level; the rows are the coordinates at the levels under the narrowing
                        List<List<Object>> row = new ArrayList<>(coordinate.size());
                        for (MemberRef member : coordinate) {
                            row.add(member.keyPath());
                        }
                        if (row.size() == levels.size() && carries(row, narrowed)) {
                            rows.add(row);
                        }
                    });
        }
        return rows;
    }

    private static boolean carries(List<List<Object>> row, List<Set<List<Object>>> narrowed) {
        for (int i = 0; i < row.size(); i++) {
            if (narrowed.get(i) != null && !narrowed.get(i).contains(row.get(i))) {
                return false;
            }
        }
        return true;
    }
}
