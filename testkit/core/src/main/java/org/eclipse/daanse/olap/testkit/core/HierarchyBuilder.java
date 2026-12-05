/*
 * Copyright (c) 2026 Contributors to the Eclipse Foundation.
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 */
package org.eclipse.daanse.olap.testkit.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.eclipse.daanse.olap.api.element.DimensionType;
import org.eclipse.daanse.olap.api.element.LevelType;
import org.eclipse.daanse.olap.api.element.Member.MemberType;

/**
 * Describes a {@link FakeHierarchy} level by level, for example
 * {@code Fake.hierarchy("Geo").level("Country").members("DE").level("City").children("DE", "Berlin").build()}.
 */
public final class HierarchyBuilder {

    private record LevelSpec(String name, LevelType type, Map<String, List<String>> childrenByParent) {
    }

    private final String dimensionName;
    private final String name;
    private final MemberType memberType;
    private final List<LevelSpec> levels = new ArrayList<>();
    private final List<String> calculated = new ArrayList<>();
    private String allMemberName;
    private String defaultMemberName;

    HierarchyBuilder(String dimensionName, String name, MemberType memberType) {
        this.dimensionName = dimensionName;
        this.name = name;
        this.memberType = memberType;
    }

    /**
     * Puts an All level with the member {@code All <name>} on top.
     */
    public HierarchyBuilder withAll() {
        return withAll("All " + name);
    }

    /**
     * Puts an All level with a member of the given name on top.
     */
    public HierarchyBuilder withAll(String allName) {
        if (!levels.isEmpty()) {
            throw new IllegalStateException("withAll must come before the first level of " + name);
        }
        this.allMemberName = allName;
        return this;
    }

    /**
     * Adds a regular level below the previous one.
     */
    public HierarchyBuilder level(String levelName) {
        return level(levelName, LevelType.REGULAR);
    }

    /**
     * Adds a level of the given type below the previous one.
     */
    public HierarchyBuilder level(String levelName, LevelType type) {
        levels.add(new LevelSpec(levelName, type, new LinkedHashMap<>()));
        return this;
    }

    /**
     * Adds members to the latest level; below the top level the level above must have exactly one member.
     */
    public HierarchyBuilder members(String... names) {
        LevelSpec current = currentLevel("members");
        int index = levels.indexOf(current);
        String parent = null;
        if (index > 0) {
            List<String> above = allNames(levels.get(index - 1));
            if (above.size() != 1) {
                throw new IllegalStateException("level " + current.name() + " has " + above.size()
                        + " possible parents " + above + "; use children(parent, names)");
            }
            parent = above.get(0);
        }
        current.childrenByParent().computeIfAbsent(parent, p -> new ArrayList<>()).addAll(List.of(names));
        return this;
    }

    /**
     * Adds members to the latest level below the named member of the level above.
     */
    public HierarchyBuilder children(String parent, String... names) {
        LevelSpec current = currentLevel("children");
        int index = levels.indexOf(current);
        if (index == 0 || !allNames(levels.get(index - 1)).contains(parent)) {
            throw new IllegalStateException("level " + current.name() + " has no parent named " + parent
                    + (index == 0 ? " because it is the top level" : " in level " + levels.get(index - 1).name()));
        }
        current.childrenByParent().computeIfAbsent(parent, p -> new ArrayList<>()).addAll(List.of(names));
        return this;
    }

    /**
     * Adds a calculated member on the top regular level, below the All member if there is one.
     */
    public HierarchyBuilder calculated(String memberName) {
        calculated.add(memberName);
        return this;
    }

    /**
     * Makes the named member of the top regular level the default member.
     */
    public HierarchyBuilder defaultMember(String memberName) {
        this.defaultMemberName = memberName;
        return this;
    }

    /**
     * @return the hierarchy in a dimension of its own
     */
    public FakeHierarchy build() {
        return buildDimension().getHierarchy();
    }

    FakeDimension buildDimension() {
        DimensionType type = memberType == MemberType.MEASURE ? DimensionType.MEASURES_DIMENSION
                : DimensionType.STANDARD_DIMENSION;
        FakeDimension dimension = new FakeDimension(dimensionName, type);
        dimension.addHierarchy(buildIn(dimension));
        return dimension;
    }

    FakeHierarchy buildIn(FakeDimension dimension) {
        if (levels.isEmpty() && allMemberName == null) {
            throw new IllegalStateException(name + " needs at least one level: call level(name)");
        }
        FakeHierarchy hierarchy = new FakeHierarchy(name, dimension);
        int depth = 0;
        FakeMember all = null;
        if (allMemberName != null) {
            FakeLevel allLevel = new FakeLevel("(All)", hierarchy, depth++, LevelType.REGULAR, true);
            hierarchy.addLevel(allLevel);
            all = new FakeMember(allMemberName, allLevel, null, MemberType.ALL);
            allLevel.addMember(all);
            hierarchy.allMember(all);
        }
        List<FakeLevel> ownLevels = new ArrayList<>();
        for (LevelSpec spec : levels) {
            FakeLevel level = new FakeLevel(spec.name(), hierarchy, depth++, spec.type(), false);
            hierarchy.addLevel(level);
            ownLevels.add(level);
        }
        FakeLevel top = hierarchy.getLevels().get(0);
        hierarchy.nullMember(new FakeMember("#null", top, null, MemberType.NULL));
        List<FakeMember> roots = new ArrayList<>();
        if (!levels.isEmpty()) {
            for (String root : levels.get(0).childrenByParent().getOrDefault(null, List.of())) {
                roots.add(addMember(root, ownLevels.get(0), all));
            }
            List<FakeMember> above = roots;
            for (int i = 1; i < levels.size(); i++) {
                List<FakeMember> next = new ArrayList<>();
                for (FakeMember parent : above) {
                    for (String child : levels.get(i).childrenByParent().getOrDefault(parent.getName(), List.of())) {
                        next.add(addMember(child, ownLevels.get(i), parent));
                    }
                }
                above = next;
            }
        }
        FakeLevel calculatedLevel = ownLevels.isEmpty() ? top : ownLevels.get(0);
        for (String calc : calculated) {
            hierarchy.addCalculated(new FakeMember(calc, calculatedLevel, all, MemberType.FORMULA));
        }
        number(all == null ? roots : List.of(all));
        if (defaultMemberName != null) {
            hierarchy.defaultMember(hierarchy.member(defaultMemberName));
        }
        return hierarchy;
    }

    private FakeMember addMember(String memberName, FakeLevel level, FakeMember parent) {
        FakeMember member = new FakeMember(memberName, level, parent, memberType);
        if (parent != null) {
            parent.addChild(member);
        }
        return member;
    }

    private static void number(List<FakeMember> roots) {
        List<FakeMember> preOrder = new ArrayList<>();
        for (FakeMember root : roots) {
            walk(root, preOrder);
        }
        for (int i = 0; i < preOrder.size(); i++) {
            FakeMember member = preOrder.get(i);
            member.ordinal(i);
            if (!member.isAll()) {
                member.getLevel().addMember(member);
            }
        }
    }

    private static void walk(FakeMember member, List<FakeMember> into) {
        into.add(member);
        for (FakeMember child : member.children()) {
            walk(child, into);
        }
    }

    private LevelSpec currentLevel(String method) {
        if (levels.isEmpty()) {
            throw new IllegalStateException(method + " needs a level first: call level(name)");
        }
        return levels.get(levels.size() - 1);
    }

    private static List<String> allNames(LevelSpec spec) {
        List<String> names = new ArrayList<>();
        spec.childrenByParent().values().forEach(names::addAll);
        return names;
    }
}
