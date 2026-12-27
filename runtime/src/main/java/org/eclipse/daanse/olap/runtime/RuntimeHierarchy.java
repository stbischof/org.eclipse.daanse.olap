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
import org.eclipse.daanse.olap.api.element.Property;
import org.eclipse.daanse.olap.element.OlapMetaDataBase;
import org.eclipse.daanse.olap.metadata.model.ParentChildHierarchyDef;
import org.eclipse.daanse.olap.query.component.IdImpl;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;

import org.eclipse.daanse.olap.api.catalog.CatalogReader;
import org.eclipse.daanse.olap.api.element.HideMemberCondition;
import org.eclipse.daanse.olap.api.element.Level;
import org.eclipse.daanse.olap.api.element.LevelType;
import org.eclipse.daanse.olap.api.element.MatchType;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.element.MetaData;
import org.eclipse.daanse.olap.api.element.OlapElement;
import org.eclipse.daanse.olap.api.query.NameSegment;
import org.eclipse.daanse.olap.api.query.Segment;
import org.eclipse.daanse.olap.api.query.component.Formula;
import org.eclipse.daanse.olap.common.ExecutionConfig;
import org.eclipse.daanse.olap.common.Util;
import org.eclipse.daanse.olap.element.HierarchyBase;

public class RuntimeHierarchy extends HierarchyBase {

    private static final Logger LOGGER = LoggerFactory.getLogger(RuntimeHierarchy.class);

    private final RuntimeDimension ownDimension;
    private final List<RuntimeLevel> ownLevels = new ArrayList<>();
    private final boolean hasAll;
    private int ordinalInCube;
    private RuntimeMember allMember;
    private RuntimeMember nullMember;
    private MemberLoader loader;
    private Member defaultMember;
    private Object binding;
    private boolean ragged;

    RuntimeHierarchy(RuntimeDimension dimension, String name, boolean hasAll) {
        // A hierarchy is [Dim].[Hier], also when it carries the name of its dimension: [Time].[Time].
        // MDX reaches it as [Time] all the same.
        super(dimension, name.equals(dimension.getName()) ? null : name, name, true, null, hasAll);
        this.ownDimension = dimension;
        this.hasAll = hasAll;
    }
    private String described;

    void describeAs(String text) {
        this.described = text;
    }

    @Override
    public String getDescription() {
        return described != null ? described : super.getDescription();
    }

    void showTo(boolean everyone) {
        this.visible = everyone;
    }


    RuntimeLevel addLevel(String levelName, int depth, LevelType levelType) {
        RuntimeLevel level = new RuntimeLevel(this, levelName, depth, levelType);
        ownLevels.add(level);
        return level;
    }

    /** Declares the top level of this hierarchy. */
    RuntimeLevel level(String levelName) {
        return level(levelName, LevelType.REGULAR);
    }

    /** Declares the top level of this hierarchy, with an explicit type. */
    RuntimeLevel level(String levelName, LevelType levelType) {
        if (!ownLevels.isEmpty()) {
            throw new IllegalStateException(getUniqueName() + " already has a top level");
        }
        return addLevel(levelName, 0, levelType);
    }

    /** Adds a root member on the top level. */
    RuntimeMember member(String memberName) {
        RuntimeMember member = ownDimension.isMeasures()
                ? new RuntimeMeasure(memberName, ownLevels.get(0), null, Member.MemberType.MEASURE)
                : new RuntimeMember(memberName, ownLevels.get(0), null, Member.MemberType.REGULAR);
        if (hasAll && allMember == null) {
            allMember = member;
        }
        return member;
    }

    /** Reads the members from a source; {@code null} when the members were declared one by one. */
    public MemberLoader loader() {
        return loader;
    }

    void loader(MemberLoader value) {
        this.loader = value;
    }

    @SuppressWarnings("unchecked")
    public <T> T binding() {
        return (T) binding;
    }

    void binding(Object value) {
        this.binding = value;
    }

    void defaultMember(Member value) {
        this.defaultMember = value;
    }

    void ragged(boolean value) {
        this.ragged = value;
    }

    /** The All member of a hierarchy whose other members come from a source. */
    RuntimeMember allMember(String allName) {
        allMember = new RuntimeMember(allName, allName, ownLevels.get(0), null, Member.MemberType.ALL);
        return allMember;
    }

    /**
     * The levels of the model: what the binder, the validator and a source family's binding read. A parent-child
     * hierarchy has one level there; {@link #getLevels()} shows a level per depth instead.
     */
    public List<RuntimeLevel> ownLevels() {
        return ownLevels;
    }

    /** The levels a parent-child hierarchy derived per depth so far, by depth; empty for any other. */
    private final List<RuntimeLevel> depthLevels = new CopyOnWriteArrayList<>();

    /** Whether this hierarchy nests its members within one level of the model. */
    public boolean isParentChildHierarchy() {
        return binding instanceof ParentChildHierarchyDef;
    }

    /** The model's level of a parent-child hierarchy, below the All level. */
    RuntimeLevel parentChildLevel() {
        return ownLevels.get(ownLevels.size() - 1);
    }

    /** The depth of the top members: below the All member, or the top itself without one. */
    private int rootDepth() {
        return hasAll ? 1 : 0;
    }

    /**
     * The level of a parent-child hierarchy for a depth, made when a member first reaches it: named by the
     * hierarchy's naming template where it has one, else after the model's level as Analysis Services names it,
     * {@code <Level> Level NN}; NN counts (All) as 01.
     */
    synchronized RuntimeLevel depthLevel(int depth) {
        int index = depth - rootDepth();
        while (depthLevels.size() <= index) {
            int next = depthLevels.size() + rootDepth();
            RuntimeLevel template = parentChildLevel();
            String name = binding instanceof ParentChildHierarchyDef pc
                    ? pc.levelNameAt(next + 1).orElse(null)
                    : null;
            depthLevels.add(new RuntimeLevel(template,
                    name != null ? name : template.getName() + " Level " + String.format("%02d", next + 1), next));
        }
        return depthLevels.get(index);
    }

    /** The level of a depth if a member reached it, else null: the deepest level has no child level. */
    RuntimeLevel depthLevelIfRead(int depth) {
        int index = depth - rootDepth();
        return index >= 0 && index < depthLevels.size() ? depthLevels.get(index) : null;
    }

    /** The level above a depth level: the one of the depth above, or the All level above the top. */
    Level depthLevelOrAll(int depth) {
        if (depth < rootDepth()) {
            return null;
        }
        return depth == 0 && hasAll ? ownLevels.get(0) : depthLevelIfRead(depth);
    }

    RuntimeLevel levelAt(int depth) {
        return ownLevels.get(depth);
    }

    @Override
    public boolean hasAll() {
        return hasAll;
    }

    /** Set when the member source places a member below a level it skips. */
    private volatile boolean raggedBySource;

    void raggedBySource() {
        this.raggedBySource = true;
    }

    /**
     * Whether its members say how they roll up: a level of the model has the property {@link #UNARY_OPERATOR} or
     * {@link #CUSTOM_ROLLUP}.
     */
    @Override
    public boolean rollsUpByMembers() {
        for (RuntimeLevel level : ownLevels) {
            for (Property property : level.getProperties()) {
                if (UNARY_OPERATOR.equalsIgnoreCase(property.getName())
                        || CUSTOM_ROLLUP.equalsIgnoreCase(property.getName())) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * {@inheritDoc}
     *
     * <p>A hierarchy has gaps when one of its levels hides members; a description may also say so of the
     * whole hierarchy. Both answers count, so that a level's hide condition is enough to make it ragged.
     */
    @Override
    public boolean isRagged() {
        return ragged || raggedBySource || ownLevels.stream().anyMatch(
                level -> level.getHideMemberCondition() != HideMemberCondition.NEVER);
    }

    /**
     * {@inheritDoc}
     *
     * <p>A parent-child hierarchy lists its All level and a level per depth, as SSAS lists them; the depths are
     * known once the members are read, so the first call reads the hierarchy whole (SSAS knows them from processing).
     */
    @Override
    public List<? extends Level> getLevels() {
        if (isParentChildHierarchy() && loader != null) {
            loader.readWhole(parentChildLevel());
            List<Level> levels = new ArrayList<>();
            if (hasAll) {
                levels.add(ownLevels.get(0));
            }
            levels.addAll(depthLevels);
            return Collections.unmodifiableList(levels);
        }
        return Collections.unmodifiableList(ownLevels);
    }

    /**
     * {@inheritDoc}
     *
     * <p>The model's level of a parent-child hierarchy is reached by its name, with every member on it,
     * though it is not listed; a key without a level names a member of that level.
     */
    @Override
    public OlapElement lookupChild(
            CatalogReader schemaReader,
            Segment s, MatchType matchType) {
        if (isParentChildHierarchy() && loader != null) {
            if (s instanceof NameSegment name
                    && Util.equalName(parentChildLevel().getName(), name.getName())
                    && !hasDepthLevelNamed(name.getName())) {
                return parentChildLevel();
            }
            if (s instanceof IdImpl.KeySegment) {
                return parentChildLevel().lookupChild(schemaReader, s, matchType);
            }
        }
        OlapElement found = super.lookupChild(schemaReader, s, matchType);
        if (found == null && !formulaOnly.isEmpty() && s instanceof NameSegment name
                && formulaOnly.contains(name.getName())) {
            // a measure a virtual cube holds for its formulas only: in no list, but a name finds it
            for (Member member : ownLevels.get(0).getMembers()) {
                if (Util.equalName(member.getName(), name.getName())) {
                    return member;
                }
            }
            for (Member member : schemaReader.getCalculatedMembers(this)) {
                if (Util.equalName(member.getName(), name.getName())) {
                    return member;
                }
            }
        }
        return found;
    }

    private boolean hasDepthLevelNamed(String name) {
        return depthLevels.stream().anyMatch(level -> Util.equalName(level.getName(), name));
    }

    /**
     * {@inheritDoc}
     *
     * <p>A hierarchy without an All member answers with a hidden one, as the API promises ({@code hasAll}
     * only says whether it shows): it stands for "nothing restricts this hierarchy" wherever the engine sets
     * a hierarchy to its All member -- before a native read, under a compound slicer, under an aggregate. It
     * shows nowhere: it sits on a level of its own that no {@link #getLevels()} lists, it is no member's
     * parent and not the default. Without it a slicer's calculated member would stay in the context of a
     * native read, whose constraint would expand it into the very set being read.
     */
    @Override
    public Member getAllMember() {
        if (allMember != null) {
            return allMember;
        }
        return hiddenAll();
    }

    private final Set<String> formulaOnly = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);

    /**
     * Marks a measure of a virtual cube as one its formulas name but its list does not hold: a stored measure
     * or a calculated member of a base cube that a taken-over formula needs.
     */
    void formulaOnly(String name) {
        formulaOnly.add(name);
    }

    /** Whether a member of this hierarchy is in its lists, or there for a formula only. */
    public boolean lists(Member member) {
        return formulaOnly.isEmpty() || !formulaOnly.contains(member.getName());
    }

    /** The All member the hierarchy shows: the parent of its top members, or null without one. */
    RuntimeMember visibleAll() {
        return allMember;
    }

    private volatile RuntimeMember hiddenAll;

    private RuntimeMember hiddenAll() {
        RuntimeMember known = hiddenAll;
        if (known == null) {
            synchronized (this) {
                known = hiddenAll;
                if (known == null) {
                    // named as Mondrian names an All member nobody named ("All " + hierarchy + "s"), on its "(All)"
                    // level, which is in no list of levels
                    String name = "All " + getName() + "s";
                    RuntimeLevel level = RuntimeLevel.hiddenAll(this);
                    known = new RuntimeMember(name, name, level, null, Member.MemberType.ALL);
                    hiddenAll = known;
                }
            }
        }
        return known;
    }

    @Override
    public Member getDefaultMember() {
        if (defaultMember != null) {
            return defaultMember;
        }
        if (allMember != null) {
            return allMember;
        }
        List<Member> top = ownLevels.get(0).getMembers();
        return top.isEmpty() ? null : top.get(0);
    }

    @Override
    public Member getNullMember() {
        if (nullMember == null) {
            // named as the context says (nullMemberRepresentation), read from the execution that first asks
            nullMember = new RuntimeMember(
                    ExecutionConfig.current().nullMemberRepresentation(),
                    ownLevels.get(0), null, Member.MemberType.NULL);
        }
        return nullMember;
    }

    @Override
    public List<Member> getRootMembers() {
        return ownLevels.get(0).getMembers();
    }

    @Override
    protected Logger getLogger() {
        return LOGGER;
    }


    /**
     * The position of this hierarchy among all hierarchies of its cube.
     *
     * <p>The evaluator keeps one current member per hierarchy in an array indexed by this
     * number. Answering zero for every hierarchy, as a placeholder easily does, makes them
     * overwrite one another and the wrong measure is read without any error.
     */
    @Override
    public int getOrdinalInCube() {
        return ordinalInCube;
    }

    void ordinalInCube(int value) {
        this.ordinalInCube = value;
    }

    @Override
    public String getDisplayFolder() {
        return null;
    }

    @Override
    public String getUniqueNameSsas() {
        return getUniqueName();
    }

    /**
     * Where the hierarchy comes from, as the number a metadata query reads: 1 for one a person
     * wrote down, 2 for an attribute, 4 for a key attribute, 8 for one the server made up. Every
     * hierarchy of this provider stands in the catalog description, so every one of them is 1.
     */
    @Override
    public String origin() {
        return "1";
    }

    /**
     * Creates a calculated member, as a {@code WITH MEMBER} clause asks for.
     *
     * <p>It is a member of this provider like any other, except that it carries a formula
     * and therefore answers {@code isCalculated()} with {@code true}.
     */
    @Override
    public Member createMember(
            Member parent,
            Level level,
            String name,
            Formula formula) {
        RuntimeLevel target = level != null ? (RuntimeLevel) level
                : (RuntimeLevel) (parent != null ? parent.getLevel() : ownLevels.get(0));
        RuntimeMember member = ownDimension.isMeasures()
                ? new RuntimeMeasure(name, target, (RuntimeMember) parent, Member.MemberType.FORMULA)
                : new RuntimeMember(name, target, (RuntimeMember) parent, Member.MemberType.FORMULA);
        member.formula(formula);
        return member;
    }


    private final Map<String, Object> meta = new LinkedHashMap<>();

    void meta(String key, Object value) {
        meta.put(key, value);
    }

    @Override
    public MetaData getMetaData() {
        return new OlapMetaDataBase(meta);
    }


    private Object family;

    @SuppressWarnings("unchecked")
    public <T> T family() {
        return (T) family;
    }

    public void family(Object value) {
        this.family = value;
    }
}
