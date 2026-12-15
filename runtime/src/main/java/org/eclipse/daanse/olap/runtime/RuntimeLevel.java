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
import org.eclipse.daanse.olap.metadata.model.LevelDef;
import org.eclipse.daanse.olap.metadata.model.ParentChildHierarchyDef;
import org.eclipse.daanse.olap.metadata.relational.ColumnDef;
import org.eclipse.daanse.olap.metadata.relational.LevelColumns;
import org.eclipse.daanse.olap.metadata.relational.PhysicalColumnDef;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

import org.eclipse.daanse.olap.api.element.HideMemberCondition;
import org.eclipse.daanse.olap.api.element.Level;
import org.eclipse.daanse.olap.api.element.LevelType;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.element.MetaData;
import org.eclipse.daanse.olap.api.formatter.MemberFormatter;
import org.eclipse.daanse.olap.element.LevelBase;

public class RuntimeLevel extends LevelBase {

    private static final Logger LOGGER = LoggerFactory.getLogger(RuntimeLevel.class);

    private final RuntimeHierarchy ownHierarchy;
    private RuntimeLevel childLevel;
    private Object binding;
    private boolean declaredUnique = true;
    private Property[] properties = new Property[0];
    /** The members as the loader filled them; {@code null} until asked for. */
    private volatile List<Member> loadedMembers;

    /**
     * The model's level a level of a parent-child hierarchy stands for, one per depth;
     * {@code null} for a level of the model itself.
     */
    private final RuntimeLevel template;

    RuntimeLevel(RuntimeHierarchy hierarchy, String name, int depth, LevelType levelType) {
        super(hierarchy, name, name, true, null, depth, levelType);
        this.ownHierarchy = hierarchy;
        this.members = new ArrayList<>();
        this.template = null;
    }

    /** Whether this is the level of a hidden All member: in no list of levels, its member stands for the whole. */
    private boolean hiddenAll;

    /** The level of the hidden All member of a hierarchy without one (RuntimeHierarchy.getAllMember). */
    static RuntimeLevel hiddenAll(RuntimeHierarchy hierarchy) {
        RuntimeLevel level = new RuntimeLevel(hierarchy, "(All)", 0, LevelType.REGULAR);
        level.hiddenAll = true;
        level.visible = false;
        return level;
    }

    /**
     * A level of a parent-child hierarchy for one depth: what the model says of the one level -- its binding, its
     * family's attachment, properties, key type, formatter -- it answers from that level; its name and depth are its
     * own.
     */
    RuntimeLevel(RuntimeLevel template, String name, int depth) {
        super(template.ownHierarchy, name, name, true, null, depth, template.getLevelType());
        this.ownHierarchy = template.ownHierarchy;
        this.members = new ArrayList<>();
        this.template = template;
        this.memberFormatter = template.memberFormatter;
        this.visible = template.isVisible();
    }

    /** The model's level: this one, or the one a depth level of a parent-child hierarchy stands for. */
    public RuntimeLevel def() {
        return template != null ? template : this;
    }

    /** Whether this is a level a parent-child hierarchy derives for one depth. */
    public boolean isDepthLevel() {
        return template != null;
    }
    private String described;

    void describeAs(String text) {
        this.described = text;
    }

    @Override
    public String getDescription() {
        if (template != null) {
            return template.getDescription();
        }
        return described != null ? described : super.getDescription();
    }

    void showTo(boolean everyone) {
        this.visible = everyone;
    }


    /** Adds the level one step below this one. */
    RuntimeLevel level(String levelName) {
        return level(levelName, LevelType.REGULAR);
    }

    /** Adds the level one step below this one, with an explicit type. */
    RuntimeLevel level(String levelName, LevelType levelType) {
        if (childLevel != null) {
            throw new IllegalStateException(
                    getUniqueName() + " already has a level below it: " + childLevel.getUniqueName());
        }
        childLevel = ownHierarchy.addLevel(levelName, getDepth() + 1, levelType);
        return childLevel;
    }

    RuntimeLevel childLevel() {
        return childLevel;
    }

    void add(RuntimeMember member) {
        member.ordinal(members.size());
        members.add(member);
    }

    @Override
    public List<Member> getMembers() {
        MemberLoader loader = ownHierarchy.loader();
        if (loader == null) {
            return Collections.unmodifiableList(members);
        }
        List<Member> loaded = loadedMembers;
        if (loaded == null) {
            loaded = loader.levelMembers(this);
            loadedMembers = loaded;
        }
        return loaded;
    }

    @SuppressWarnings("unchecked")
    public <T> T binding() {
        return template != null ? template.binding() : (T) binding;
    }

    void binding(Object value) {
        this.binding = value;
    }

    /** Whether the members of this level are read and kept; {@code false} again once they are forgotten. */
    boolean membersRead() {
        return loadedMembers != null;
    }

    /** Forgets the members read so far. */
    void forgetMembers() {
        loadedMembers = null;
    }

    @Override
    public Level getChildLevel() {
        if (template != null) {
            return ownHierarchy.depthLevelIfRead(getDepth() + 1);
        }
        if (isAll() && ownHierarchy.isParentChildHierarchy() && ownHierarchy.loader() != null) {
            // below the All member of a parent-child hierarchy: the level of the top depth, where its children
            // and a calculated member defined under it sit
            return ownHierarchy.depthLevel(getDepth() + 1);
        }
        return childLevel;
    }

    @Override
    public Level getParentLevel() {
        if (template != null) {
            return ownHierarchy.depthLevelOrAll(getDepth() - 1);
        }
        return getDepth() == 0 ? null : ownHierarchy.levelAt(getDepth() - 1);
    }

    @Override
    public boolean isAll() {
        return hiddenAll || getLevelType() == LevelType.REGULAR && getDepth() == 0 && ownHierarchy.hasAll();
    }

    @Override
    public int getCardinality() {
        MemberLoader loader = ownHierarchy.loader();
        if (template != null) {
            // the members of one depth: a source counts the model's level only
            return getMembers().size();
        }
        return loader == null ? members.size() : loader.cardinality(this);
    }

    @Override
    public int getApproxRowCount() {
        Integer declared = declaredRowCount();
        return declared != null ? declared : getCardinality();
    }

    /** The count the catalog gives the level, or {@code null} when it gives none. */
    Integer declaredRowCount() {
        if (template != null) {
            return null;
        }
        return binding instanceof LevelDef def ? def.approxRowCount()
                : null;
    }

    @Override
    protected Logger getLogger() {
        return LOGGER;
    }


    @Override
    public boolean isParentChild() {
        return ownHierarchy.binding() instanceof ParentChildHierarchyDef
                && !isAll();
    }

    private boolean ordered;

    void ordered(boolean value) {
        this.ordered = value;
    }

    /**
     * {@inheritDoc}
     *
     * <p>What the catalog said with {@code ordered()}: only then are siblings placed by the order key
     * their source gives them rather than by the order they were loaded in.
     */
    @Override
    public boolean hasOrderKey() {
        return template != null ? template.hasOrderKey() : ordered;
    }

    private HideMemberCondition hideMemberCondition =
            HideMemberCondition.NEVER;

    /** When the catalog says a member of this level is none of a client's business. */
    void hideMemberCondition(HideMemberCondition when) {
        this.hideMemberCondition = when;
    }

    /**
     * {@inheritDoc}
     *
     * <p>What the catalog said: a level that hides a member gives its hierarchy gaps, and the shared
     * member asks this before it calls itself hidden.
     */
    @Override
    public HideMemberCondition getHideMemberCondition() {
        return template != null ? template.getHideMemberCondition() : hideMemberCondition;
    }

    private Property.Datatype keyType =
            Property.Datatype.TYPE_OTHER;

    /** What the catalog says the keys of this level hold. */
    void keyType(Property.Datatype kind) {
        this.keyType = kind;
    }

    @Override
    public Property.Datatype getKeyType() {
        return template != null ? template.getKeyType() : keyType;
    }

    private Property.Datatype keyColumnType;

    /** The kind of value a client is told the keys hold: the declared kind, else the key column's. */
    void keyColumnType(Property.Datatype kind) {
        this.keyColumnType = kind;
    }

    @Override
    public Property.Datatype getKeyColumnType() {
        if (template != null) {
            return template.getKeyColumnType();
        }
        return keyColumnType != null ? keyColumnType : keyType;
    }

    /** The columns the model's level reads its members from, where it has them. */
    public Optional<LevelColumns> levelColumns() {
        return def().binding instanceof LevelDef level ? level.columns()
                : Optional.empty();
    }

    /** {@inheritDoc} The key columns of the model's level, one where the model names none. */
    @Override
    public int keyColumnCount() {
        return levelColumns().map(columns -> Math.max(1, columns.keys().size())).orElse(1);
    }

    /** {@inheritDoc} Each key column of the model's level of the kind the description types it. */
    @Override
    public List<Property.Datatype> keyPartTypes() {
        List<ColumnDef> keys = levelColumns()
                .map(LevelColumns::keys).orElse(List.of());
        if (keys.size() <= 1) {
            return super.keyPartTypes();
        }
        return keys.stream().map(RuntimeBinder::columnDatatype).toList();
    }

    /** {@inheritDoc} A name column of the model's level other than its one key column. */
    @Override
    public boolean namedApartFromKey() {
        return levelColumns().map(columns -> columns.name() != null
                && !(columns.keys().size() == 1 && sameColumn(columns.keys().get(0), columns.name()))).orElse(false);
    }

    /** {@inheritDoc} The model's level orders its members by no column but its keys. */
    @Override
    public boolean orderedByKey() {
        return levelColumns().map(columns -> columns.ordinals().stream()
                .allMatch(ordinal -> columns.keys().contains(ordinal.column()))).orElse(true);
    }

    /** {@inheritDoc} A key column of the model's level that may be empty. */
    @Override
    public boolean keyMayBeEmpty() {
        return levelColumns().map(columns -> columns.keys().stream().anyMatch(
                key -> key instanceof PhysicalColumnDef column
                        && column.nullable()))
                .orElse(false);
    }

    /**
     * {@inheritDoc} The key columns of the model's level: a level of another hierarchy over the same columns is the
     * same attribute, and every depth of a parent-child hierarchy is the attribute of the model's one level.
     */
    @Override
    public Object attribute() {
        return levelColumns().map(LevelColumns::keys)
                .filter(keys -> !keys.isEmpty()).<Object>map(keys -> keys).orElse(def());
    }

    /** @return whether both read the same column of the same table */
    private static boolean sameColumn(ColumnDef a,
            ColumnDef b) {
        if (a == b || a.equals(b)) {
            return true;
        }
        return a instanceof PhysicalColumnDef physicalA
                && b instanceof PhysicalColumnDef physicalB
                && physicalA.name() != null && physicalA.name().equalsIgnoreCase(physicalB.name())
                && Objects.equals(physicalA.table(), physicalB.table());
    }

    @Override
    public boolean isParentAsLeafEnable() {
        return false;
    }

    @Override
    public String getParentAsLeafNameFormat() {
        return null;
    }

    @Override
    public boolean areMembersUnique() {
        // by position alone: only on the top level a name cannot repeat under different parents
        return getDepth() == 0 || (getDepth() == 1 && ownHierarchy.hasAll());
    }


    @Override
    public boolean isUnique() {
        return template != null ? template.isUnique() : declaredUnique;
    }

    /** Whether the description says that a member name is unique on the whole level. */
    void declaredUnique(boolean value) {
        this.declaredUnique = value;
    }

    void memberFormatter(MemberFormatter value) {
        this.memberFormatter = value;
    }

    void properties(Property[] value) {
        this.properties = value;
    }

    @Override
    public Property[] getProperties() {
        return template != null ? template.getProperties() : properties.clone();
    }

    @Override
    public Property[] getInheritedProperties() {
        if (template != null) {
            return template.getInheritedProperties();
        }
        List<Property> all = new ArrayList<>();
        for (Level level = this; level != null; level = level.getParentLevel()) {
            all.addAll(0, List.of(level.getProperties()));
        }
        return all.toArray(new Property[0]);
    }

    private final Map<String, Object> meta = new LinkedHashMap<>();

    void meta(String key, Object value) {
        meta.put(key, value);
    }

    @Override
    public MetaData getMetaData() {
        return template != null ? template.getMetaData() : new OlapMetaDataBase(meta);
    }


    private Object family;

    @SuppressWarnings("unchecked")
    public <T> T family() {
        return template != null ? template.family() : (T) family;
    }

    public void family(Object value) {
        this.family = value;
    }
}
