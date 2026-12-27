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
import org.eclipse.daanse.olap.element.MemberBase;
import org.eclipse.daanse.olap.metadata.model.MembersWithData;
import org.eclipse.daanse.olap.metadata.model.ParentChildHierarchyDef;
import org.eclipse.daanse.olap.provider.api.spi.MemberKeys;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.eclipse.daanse.olap.api.element.Level;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.element.MetaData;
import org.eclipse.daanse.olap.api.query.component.Formula;
import org.eclipse.daanse.olap.common.StandardProperty;
import org.eclipse.daanse.olap.common.Util;
import org.eclipse.daanse.olap.api.calc.Calc;
import org.eclipse.daanse.olap.element.CalculableMemberBase;
import org.eclipse.daanse.olap.element.OlapMetaDataBase;
import org.eclipse.daanse.olap.evaluator.EvaluatorRoot;

/**
 * A member of the element tree: its name, its place in the hierarchy and its children; everything else comes
 * from {@link CalculableMemberBase}.
 */
public class RuntimeMember extends CalculableMemberBase {

    private static final Logger LOGGER = LoggerFactory.getLogger(RuntimeMember.class);

    private final String name;
    private final RuntimeMember parent;
    /**
     * The children as readers see them: an unchangeable snapshot. Readers iterate it without a lock while a
     * loader adds, orders or forgets, and see the children before or after a change, never a cleared list in
     * between.
     */
    private volatile List<RuntimeMember> published = List.of();

    /**
     * The children as they are built, guarded by this. A loader adds one child after another, and each add is
     * cheap: the snapshot is taken once, when the next reader asks. A copy-on-write list would copy itself on
     * every add, quadratic in the size of a level.
     */
    private final List<RuntimeMember> building = new ArrayList<>();

    /** Whether {@link #building} changed since {@link #published} was taken from it. */
    private volatile boolean stale;
    private final Object key;
    private RuntimeMember faceOf;

    /** What the catalog says about this member beyond its properties: its captions per language. */
    private final Map<String, Object> meta = new ConcurrentHashMap<>();
    /** Whether the children are complete; always so without a {@link MemberLoader}. */
    private volatile boolean childrenLoaded;
    private final Map<String, Object> properties = new ConcurrentHashMap<>();
    private int ordinal;
    private Formula formula;

    RuntimeMember(String name, RuntimeLevel level, RuntimeMember parent, Member.MemberType memberType) {
        this(name, name, level, parent, memberType);
    }

    /** A second face of a member: same place, same children, but it registers nowhere. */
    RuntimeMember(RuntimeMember source) {
        super(source.parent, source.getLevel(), source.getMemberType());
        this.key = source.key;
        this.name = source.name;
        this.parent = source.parent;
        this.uniqueName = source.getUniqueName();
        this.ordinal = source.ordinal;
        this.faceOf = source;
    }

    /** The member a role-limited face stands for; the member itself otherwise. */
    public RuntimeMember stored() {
        return faceOf == null ? this : faceOf;
    }

    /** The key segment of a key of several parts: {@code &[Neustadt]&[SN]}, each part as its name. */
    private static String keySegment(List<?> parts) {
        StringBuilder segment = new StringBuilder();
        for (Object part : parts) {
            segment.append('&');
            Util.quoteMdxIdentifier(
                    MemberBase.nameOfKey(part), segment);
        }
        return segment.toString();
    }

    RuntimeMember(Object key, String name, RuntimeLevel level, RuntimeMember parent,
            Member.MemberType memberType) {
        this(key, name, level, parent, memberType, true);
    }

    /**
     * @param registers whether the member takes its place among its parent's children and its level's members; a data
     *                  member does not (RuntimeDataMember)
     */
    RuntimeMember(Object key, String name, RuntimeLevel level, RuntimeMember parent,
            Member.MemberType memberType, boolean registers) {
        super(parent, level, memberType);
        this.key = key;
        this.name = name;
        this.parent = parent;
        // The All member is no part of a unique name: [Geo].[North], not [Geo].[All Geo].[North].
        // MDX still reaches the member through the All member.
        // A calculated member keeps the path it was defined with, [Geo].[All Geo].[Average].
        // a ] in the name is doubled, as the parser reads a unique name (SetToStr and back)
        // a key of several parts names a member of the first level by its key, as Analysis Services does: two cities of
        // one name in two states are [City].[City].&[Neustadt]&[RP] and [City].[City].&[Neustadt]&[SN]
        // (LevelColumns#keys); below a parent the name path stays, as for a key of one column -- July 2010 and July
        // 2011 under FQ1 2011 are [Date].[Fiscal].[F2011].[FH1 2011].[FQ1 2011].[July 2010] and [July 2011]
        String quoted = key instanceof List<?> parts && parts.size() > 1
                && memberType != Member.MemberType.FORMULA && ( parent == null || parent.isAll() ) ? keySegment(parts)
                : Util.quoteMdxIdentifier(name);
        // The unique name holds only visible ancestors: a step the data does not take (a hidden member of a
        // ragged hierarchy) is no part of it, [Geo].[Geo].[DE].[Berlin] and not [Geo].[Geo].[DE].[].[Berlin].
        RuntimeMember named = parent;
        while (named != null && !named.isAll() && memberType != Member.MemberType.FORMULA && named.isHidden()) {
            named = named.parent;
        }
        // A member right under the All member that is named like its level keeps the level in its name,
        // [Product].[Product].[Drink].[Drink], so that [Product].[Product].[Drink] stays the level
        boolean top = named == null || (named.isAll() && memberType != Member.MemberType.FORMULA);
        String above = top && name != null && name.equals(level.getName())
                ? level.getHierarchy().getUniqueName() + "." + Util.quoteMdxIdentifier(name)
                : top ? level.getHierarchy().getUniqueName() : named.getUniqueName();
        this.uniqueName = above + "." + quoted;
        // A calculated member belongs to the query or cube that defines it, a null member to
        // nobody; neither is a child of its parent or a member of its level.
        boolean stored = registers && memberType != Member.MemberType.NULL && memberType != Member.MemberType.FORMULA;
        if (stored && parent != null) {
            // A member whose coordinate the data leaves open is the oldest of its siblings: it stands
            // before everything a source really named, which is where a reader of SQL expects it.
            parent.adopt(this, MemberKeys.MISSING.equals(key));
        }
        // Without a loader the member belongs to its level from the moment it exists. With one,
        // the level is filled as a whole, in hierarchical order.
        if (level.getHierarchy() instanceof RuntimeHierarchy h && h.loader() != null) {
            this.ordinal = -1;
        } else if (stored) {
            level.add(this);
        }
    }

    /** Adds a child on the next level down. */
    RuntimeMember child(String childName) {
        RuntimeLevel childLevel = ((RuntimeLevel) getLevel()).childLevel();
        if (childLevel == null) {
            throw new IllegalStateException("level " + getLevel().getUniqueName()
                    + " has no level below it, so " + getUniqueName()
                    + " cannot have a child named " + childName);
        }
        return new RuntimeMember(childName, childLevel, this, Member.MemberType.REGULAR);
    }

    /** Adds several children in one go. */
    RuntimeMember children(String... names) {
        for (String n : names) {
            child(n);
        }
        return this;
    }

    /**
     * {@inheritDoc}
     *
     * <p>From the children its parent holds, as the member source handed them over -- not as a reader shows them,
     * which asks this very rule. A member without a parent is no only child.
     */
    @Override
    protected boolean isOnlyChild() {
        return parent != null && parent.ownChildren().size() == 1;
    }

    /**
     * The children, in insertion order; with visible data members ({@code NonLeafDataVisible}) the parent's data
     * member first.
     */
    public List<RuntimeMember> childMembers() {
        if (faceOf != null) {
            return faceOf.childMembers();
        }
        List<RuntimeMember> children = ownChildren();
        if (!children.isEmpty() && dataMembersVisible() && getDataMember() instanceof RuntimeDataMember data) {
            // NonLeafDataVisible: the parent's own facts stand first among its children
            List<RuntimeMember> withData = new ArrayList<>(children.size() + 1);
            withData.add(data);
            withData.addAll(children);
            return List.copyOf(withData);
        }
        return children;
    }

    /** The members whose parent this one is, loaded when not yet; never the data member. */
    List<RuntimeMember> ownChildren() {
        if (faceOf != null) {
            return faceOf.ownChildren();
        }
        MemberLoader loader = ((RuntimeHierarchy) getHierarchy()).loader();
        if (loader != null && !childrenLoaded && !isCalculated() && !isNull()) {
            loader.loadChildren(List.of(this));
        }
        return snapshot();
    }

    /** Whether this member's hierarchy shows a parent's data member among its children. */
    boolean dataMembersVisible() {
        return getHierarchy() instanceof RuntimeHierarchy h
                && h.binding() instanceof ParentChildHierarchyDef pc
                && pc.membersWithData() == MembersWithData.NON_LEAF_DATA_VISIBLE;
    }

    /** Takes a child in, at the front when it is the oldest sibling; the snapshot follows on the next read. */
    private synchronized void adopt(RuntimeMember child, boolean first) {
        if (first) {
            building.add(0, child);
        } else {
            building.add(child);
        }
        stale = true;
    }

    /** The children as of now; taken anew only after a change, and unchangeable. */
    private List<RuntimeMember> snapshot() {
        if (!stale) {
            return published;
        }
        synchronized (this) {
            if (stale) {
                published = List.copyOf(building);
                stale = false;
            }
            return published;
        }
    }

    /**
     * How many children this member has. This art keeps its members in a tree, so counting them is
     * reading them - and reading them is what a client asking for the count wants anyway.
     */
    @Override
    protected Integer childCount() {
        // the All member answers with the count the catalog gives the level below, every other member counts its
        // children
        if (isAll() && getLevel().getChildLevel() instanceof RuntimeLevel below && below.declaredRowCount() != null) {
            return below.declaredRowCount();
        }
        return childMembers().size();
    }

    private volatile RuntimeDataMember dataMember;

    /**
     * {@inheritDoc}
     *
     * <p>A parent's {@link RuntimeDataMember}. A member without children holds only its own facts and is its
     * own data member; a member of any other level has none.
     */
    @Override
    public Member getDataMember() {
        if (faceOf != null) {
            return faceOf.getDataMember();
        }
        if (isAll() || isCalculated() || !getLevel().isParentChild()) {
            return null;
        }
        if (ownChildren().isEmpty()) {
            return this;
        }
        RuntimeDataMember known = dataMember;
        if (known == null) {
            synchronized (this) {
                known = dataMember;
                if (known == null) {
                    Level below = getLevel().getChildLevel();
                    known = new RuntimeDataMember(this, below instanceof RuntimeLevel level ? level
                            : (RuntimeLevel) getLevel());
                    dataMember = known;
                }
            }
        }
        return known;
    }

    @Override
    public boolean isParentChildLeaf() {
        return !isAll() && !isCalculated() && getLevel().isParentChild() && childMembers().isEmpty();
    }

    /** Whether the children were read from the member source already. */
    boolean childrenLoaded() {
        return childrenLoaded;
    }

    /**
     * Puts the children read from the source in the source's order. A child placed earlier by name stood
     * where it was created, before its siblings; a child the source did not name keeps its place after them.
     */
    synchronized void childrenInSourceOrder(List<RuntimeMember> read) {
        Set<RuntimeMember> named = Collections.newSetFromMap(new IdentityHashMap<>());
        named.addAll(read);
        List<RuntimeMember> ordered = new ArrayList<>(building.size());
        for (RuntimeMember child : read) {
            if (MemberKeys.MISSING.equals(child.sourceKey())) {
                ordered.add(0, child);   // the open coordinate stays the oldest sibling
            } else {
                ordered.add(child);
            }
        }
        for (RuntimeMember child : building) {
            if (!named.contains(child)) {
                ordered.add(child);
            }
        }
        building.clear();
        building.addAll(ordered);
        stale = true;
    }

    synchronized void forgetChildren() {
        building.clear();
        published = List.of();
        stale = false;
        childrenLoaded = false;
    }

    void childrenLoaded(boolean value) {
        this.childrenLoaded = value;
    }

    /**
     * Equal as an element (same class, same unique name) and, for two stored members, the same key path:
     * siblings of one name but two keys (1 and "1") are two members with cells of their own. The hash stays
     * the name's, so equal members still hash alike.
     */
    @Override
    public boolean equals(Object o) {
        if (o == this) {
            return true;
        }
        if (!super.equals(o)) {
            return false;
        }
        if (o instanceof RuntimeMember other && !isCalculated() && !other.isCalculated() && !isNull()
                && !other.isNull()) {
            return keyPath().equals(other.keyPath());
        }
        return true;
    }

    @Override
    public int hashCode() {
        return super.hashCode();
    }

    /** The keys from the top level down to this member; the All member is not part of it. */
    public List<Object> keyPath() {
        List<Object> path = new ArrayList<>();
        for (RuntimeMember m = stored(); m != null && !m.isAll(); m = m.parent) {
            path.add(0, m.key);
        }
        return path;
    }

    /** All members below this one, depth first, this one excluded. */
    public List<RuntimeMember> descendants() {
        List<RuntimeMember> all = new ArrayList<>();
        for (RuntimeMember c : ownChildren()) {
            all.add(c);
            all.addAll(c.descendants());
        }
        return all;
    }

    /** The leaves below this one, or this one when it has no children. */
    public List<RuntimeMember> leaves() {
        if (ownChildren().isEmpty()) {
            return List.of(this);
        }
        List<RuntimeMember> all = new ArrayList<>();
        for (RuntimeMember c : ownChildren()) {
            all.addAll(c.leaves());
        }
        return all;
    }

    void ordinal(int value) {
        this.ordinal = value;
    }

    /** Sets a member property, such as a caption. */
    RuntimeMember property(String key, Object value) {
        properties.put(key, value);
        return this;
    }

    @Override
    public String getName() {
        return name;
    }

    @Override
    public Object getCaptionValue() {
        Object caption = (faceOf != null ? faceOf.properties : properties).get("CAPTION");
        return caption == null ? name : caption;
    }

    @Override
    public int getOrdinal() {
        if (faceOf != null) {
            // A face follows the member it stands for: the number is given out while the level is
            // filled, which can happen after the face was made.
            return faceOf.getOrdinal();
        }
        if (ordinal < 0) {
            getLevel().getMembers(); // filling the level numbers its members
        }
        return ordinal;
    }

    @Override
    protected Object declaredVisibility() {
        return (faceOf != null ? faceOf.properties : properties)
                .get(StandardProperty.VISIBLE.getName());
    }

    private Comparable<?> orderKey;

    /** What sorts this member among its siblings where the source gives an order of its own. */
    void orderKey(Comparable<?> value) {
        this.orderKey = value;
    }

    @Override
    @SuppressWarnings("rawtypes")
    public Comparable getOrderKey() {
        return orderKey;
    }

    void meta(String key, Object value) {
        meta.put(key, value);
    }

    /**
     * The captions per language a catalog gives this member, read by {@code Member.Caption} in the language
     * of the connection; a face says what the member it stands for says.
     */
    @Override
    public MetaData getMetaData() {
        Map<String, Object> said = faceOf != null ? faceOf.meta : meta;
        return said.isEmpty() ? OlapMetaDataBase.empty()
                : new OlapMetaDataBase(Map.copyOf(said));
    }

    @Override
    public Object getPropertyValue(String propertyName) {
        return getPropertyValue(propertyName, true);
    }

    @Override
    public Object getPropertyValue(String propertyName, boolean matchCase) {
        // A face has no properties of its own: it says what the member it stands for says, now and not
        // as of when it was made.
        Map<String, Object> said = faceOf != null ? faceOf.properties : properties;
        Object own = said.get(propertyName);
        if (own != null) {
            return own;
        }
        if (!matchCase && propertyName != null) {
            // without the case check a property of the catalog answers in any spelling, as a standard
            // property does
            for (Map.Entry<String, Object> entry : said.entrySet()) {
                if (entry.getKey().equalsIgnoreCase(propertyName) && entry.getValue() != null) {
                    return entry.getValue();
                }
            }
        }
        if (formula != null && "$formula".equals(propertyName)) {
            return formula; // how a query recognises a calculated member defined on the cube
        }
        if ("NAME".equals(propertyName)) {
            // The internal name property: this art keeps no name of its own beside the name.
            return getName();
        }
        // Everything a member answers from its place in the hierarchy is answered once, for every art.
        return super.getPropertyValue(propertyName, matchCase);
    }

    @Override
    protected Logger getLogger() {
        return LOGGER;
    }


    @Override
    public int getDepth() {
        // In a parent-child hierarchy members nest within one level, and the engine orders and
        // navigates by the depth in the tree, not by the depth of the level.
        if (parent != null && !parent.isAll() && getLevel() == parent.getLevel()) {
            return parent.getDepth() + 1;
        }
        return getLevel().getDepth();
    }


    @Override
    public void setProperty(String propertyName, Object value) {
        if (StandardProperty.MEMBER_ORDINAL.getName().equals(propertyName) && value != null) {
            // where a member stands among its siblings is not a property to look up, it is its place:
            // a catalog that declares a formula says here that it belongs after the stored members
            ordinal(Integer.parseInt(unquoted(value.toString())));
        }
        if (value != null && ("CAPTION".equals(propertyName) || StandardProperty.CAPTION.getName().equals(propertyName))) {
            // a formula's CAPTION is the member's caption
            setCaption(unquoted(value.toString()));
        }
        properties.put(propertyName, value);
    }

    /** A property written into a clause arrives quoted; a number does not want the quotes. */
    private static String unquoted(String text) {
        return text.length() > 1 && text.startsWith("\"") && text.endsWith("\"")
                ? text.substring(1, text.length() - 1)
                : text;
    }

    @Override
    public void setName(String newName) {
        throw new UnsupportedOperationException(
                "RuntimeMember.setName is not implemented by the provider: members are immutable");
    }

    // ---- taking part in the calculation order --------------------------------

    /**
     * {@inheritDoc}
     *
     * <p>A calculated member is not itself a context: the context becomes the default
     * member of its hierarchy, and the member is marked as the one being expanded. That
     * is what stops a formula from seeing itself.
     */
    @Override
    public Calc getCompiledExpression(EvaluatorRoot root) {
        if (compiled != null) {
            return compiled;
        }
        if (formula == null) {
            throw new UnsupportedOperationException(
                    getUniqueName() + " carries no formula, so it has no compiled expression");
        }
        return root.getCompiled(formula.getExpression(), true, null);
    }

    /** A calculation this member carries instead of a formula, for a member nobody wrote in MDX. */
    private Calc<?> compiled;

    /**
     * Gives this member a calculation of its own. Used for a member that stands for something the engine
     * makes up rather than something a catalog or a query wrote -- a stand a client tries values out in, for
     * one: its value is worked out, but there is no MDX text behind it.
     *
     * @param value the calculation, which also makes this member a calculated one
     */
    public void compiled(Calc<?> value) {
        this.compiled = value;
    }

    /** {@inheritDoc} Where this art keeps it: a field the binder fills after the member is made. */
    @Override
    protected Formula formula() {
        return formula;
    }

    /** Attaches the formula that makes this a calculated member. */
    void formula(Formula value) {
        this.formula = value;
    }

    /**
     * {@inheritDoc}
     *
     * <p>The name identifies a member here, because a catalog written down by hand has no
     * separate key column.
     */
    @Override
    public Object getKey() {
        return keyForEngine(key);
    }

    /** The key in the words of the source, which is the address the source is asked with again. */
    Object sourceKey() {
        return key;
    }

    /**
     * The key the engine works with.
     *
     * <p>A source says "this coordinate is open" in its own words
     * ({@link org.eclipse.daanse.olap.provider.api.spi.MemberKeys#MISSING}); the engine has had one
     * stand-in for that since it was written, and its rules about naming and ordering such a member are
     * written against that one. What the field keeps -- and with it the key path the source is asked with
     * again -- stays in the words of the source; only what the engine is handed comes through here.
     */
    static Object keyForEngine(Object key) {
        return MemberKeys.MISSING.equals(key)
                ? Util.sqlNullValue : key;
    }

    /**
     * {@inheritDoc}
     *
     * <p>Showing a parent twice - once as itself and once as a leaf that holds its own value - is a
     * thing a level asks for, and no level of this art asks for it: {@code isParentAsLeafEnable} is
     * false throughout, so nobody reaches this. A parent-child hierarchy itself this art does have.
     */
    @Override
    public Member createPseudoLeafMember(Member parent, String name) {
        throw new UnsupportedOperationException(
                "RuntimeMember.createPseudoLeafMember: no level of this catalog shows a parent as a"
                        + " leaf of its own");
    }

}
