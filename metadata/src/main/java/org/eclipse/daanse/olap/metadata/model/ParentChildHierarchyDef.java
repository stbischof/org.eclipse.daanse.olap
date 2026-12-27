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
package org.eclipse.daanse.olap.metadata.model;

import java.util.List;
import java.util.Optional;

import org.eclipse.daanse.olap.metadata.relational.HierarchyRows;
import org.eclipse.daanse.olap.metadata.relational.ParentChildColumns;

/**
 * A hierarchy whose members nest within one level, each naming its parent, as employees do.
 * The member source supplies the parent with every member.
 */
public final class ParentChildHierarchyDef extends HierarchyDef {

    private final LevelDef level;
    private final ParentChildColumns columns;

    public ParentChildHierarchyDef(String name, String allMemberName, String allLevelName, String defaultMember,
            LevelDef level, ElementInfo info) {
        this(name, allMemberName, null, allLevelName, defaultMember, level, info);
    }

    public ParentChildHierarchyDef(String name, String allMemberName, LocalizedText allMemberCaption, String allLevelName,
            String defaultMember, LevelDef level, ElementInfo info) {
        this(name, allMemberName, allMemberCaption, allLevelName, defaultMember, level, info, null, null);
    }

    public ParentChildHierarchyDef(String name, String allMemberName, LocalizedText allMemberCaption, String allLevelName,
            String defaultMember, LevelDef level, ElementInfo info, HierarchyRows rows,
            ParentChildColumns columns) {
        this(name, allMemberName, allMemberCaption, allLevelName, defaultMember, level, info, rows, columns, false);
    }

    public ParentChildHierarchyDef(String name, String allMemberName, LocalizedText allMemberCaption, String allLevelName,
            String defaultMember, LevelDef level, ElementInfo info, HierarchyRows rows,
            ParentChildColumns columns, boolean namedAfterUsage) {
        this(name, allMemberName, allMemberCaption, allLevelName, defaultMember, level, info, rows, columns,
                namedAfterUsage, MembersWithData.NON_LEAF_DATA_HIDDEN, null);
    }

    public ParentChildHierarchyDef(String name, String allMemberName, LocalizedText allMemberCaption, String allLevelName,
            String defaultMember, LevelDef level, ElementInfo info, HierarchyRows rows,
            ParentChildColumns columns, boolean namedAfterUsage,
            MembersWithData membersWithData, String dataMemberCaption) {
        this(name, allMemberName, allMemberCaption, allLevelName, defaultMember, level, info, rows, columns,
                namedAfterUsage, membersWithData, dataMemberCaption, List.of());
    }

    /**
     * @param levelNames the names of the levels by their place (Analysis Services' NamingTemplate), read by
     *                   {@link #levelNameAt(int)}; empty for the model's level and the number
     */
    public ParentChildHierarchyDef(String name, String allMemberName, LocalizedText allMemberCaption, String allLevelName,
            String defaultMember, LevelDef level, ElementInfo info, HierarchyRows rows,
            ParentChildColumns columns, boolean namedAfterUsage,
            MembersWithData membersWithData, String dataMemberCaption, List<String> levelNames) {
        super(name, allMemberName, allMemberCaption, allLevelName, defaultMember, info, rows, namedAfterUsage);
        this.level = level;
        this.columns = columns;
        this.membersWithData = membersWithData == null ? MembersWithData.NON_LEAF_DATA_HIDDEN : membersWithData;
        this.dataMemberCaption = dataMemberCaption;
        this.levelNames = levelNames == null ? List.of() : List.copyOf(levelNames);
    }

    private final MembersWithData membersWithData;
    private final String dataMemberCaption;
    private final List<String> levelNames;

    /** The names of the levels by their place, as the template gives them; empty for none. */
    public List<String> levelNames() {
        return levelNames;
    }

    /**
     * The name the template gives the level of that number, 1 for the top level of the hierarchy -- the All level
     * where there is one: the entry at that place, or the last entry past them, its {@code *} the number in two digits;
     * empty without a template.
     */
    public Optional<String> levelNameAt(int number) {
        if (levelNames.isEmpty()) {
            return Optional.empty();
        }
        String entry = levelNames.get(Math.min(number, levelNames.size()) - 1);
        return Optional.of(entry.replace("*", String.format("%02d", number)));
    }

    /** Whether a parent's data member shows among its children; hidden by default. */
    public MembersWithData membersWithData() {
        return membersWithData;
    }

    /** The {@link String#format} pattern over the parent's name a visible data member is named by; empty for the name. */
    public Optional<String> dataMemberCaption() {
        return Optional.ofNullable(dataMemberCaption);
    }

    /** How a row points at its parent; empty for a hierarchy whose members come through a source of its own. */
    public Optional<ParentChildColumns> columns() {
        return Optional.ofNullable(columns);
    }

    /** The one level all members are on; {@code null} when the description names none. */
    public LevelDef level() {
        return level;
    }

    /** The one level, or no level at all, which the validator blames the hierarchy for. */
    @Override
    public List<LevelDef> levels() {
        return level == null ? List.of() : List.of(level);
    }
}
