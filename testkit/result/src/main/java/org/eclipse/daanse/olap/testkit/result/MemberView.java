/*
 * Copyright (c) 2026 Contributors to the Eclipse Foundation.
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 */
package org.eclipse.daanse.olap.testkit.result;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Supplier;

import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.element.Property;

/**
 * What a member on an axis or in the slicer showed when the result was read, for example
 * {@code view.rows().position(0).member("[Store].[Store]").name()} is {@code "Berlin"}.
 *
 * <p>
 * The member properties of its level are read at once; any other property name is asked from the member itself.
 */
public final class MemberView {

    private final String name;
    private final String uniqueName;
    private final String caption;
    private final String hierarchyName;
    private final String hierarchyUniqueName;
    private final String dimensionName;
    private final String dimensionUniqueName;
    private final String levelName;
    private final int depth;
    private final boolean all;
    private final boolean defaultMember;
    private final boolean visible;
    private final Map<String, Object> properties;
    private final Member source;

    private MemberView(Member member) {
        this.source = member;
        this.name = member.getName();
        this.uniqueName = member.getUniqueName();
        this.caption = quietly(member::getCaption);
        this.hierarchyName = quietly(() -> member.getHierarchy().getName());
        this.hierarchyUniqueName = quietly(() -> member.getHierarchy().getUniqueName());
        this.dimensionName = quietly(() -> member.getDimension().getName());
        this.dimensionUniqueName = quietly(() -> member.getDimension().getUniqueName());
        this.levelName = quietly(() -> member.getLevel().getName());
        Integer readDepth = quietly(member::getDepth);
        this.depth = readDepth == null ? -1 : readDepth;
        this.all = Boolean.TRUE.equals(quietly(member::isAll));
        this.defaultMember = Boolean.TRUE.equals(quietly(() -> Objects.equals(uniqueName,
                member.getHierarchy().getDefaultMember().getUniqueName())));
        Boolean readVisible = quietly(member::isVisible);
        this.visible = readVisible == null || readVisible;
        Map<String, Object> read = new LinkedHashMap<>();
        Property[] declared = quietly(member::getProperties);
        if (declared != null) {
            for (Property property : declared) {
                read.put(property.getName(), quietly(() -> member.getPropertyValue(property.getName())));
            }
        }
        this.properties = Collections.unmodifiableMap(read);
    }

    static MemberView of(Member member) {
        return new MemberView(member);
    }

    private static <T> T quietly(Supplier<T> reading) {
        try {
            return reading.get();
        } catch (RuntimeException e) {
            return null;
        }
    }

    public String name() {
        return name;
    }

    public String uniqueName() {
        return uniqueName;
    }

    /**
     * The member's name path: its hierarchy and the names from the top level down, the All member's with
     * {@code withAll} -- {@code [Time].[Time].[2024].[Q1].[Sum]}; a cell is addressed by it, whatever form
     * the unique name has.
     */
    public String pathName(boolean withAll) {
        List<String> names = new ArrayList<>();
        for (Member m = source; m != null; m = quietly(m::getParentMember)) {
            if (Boolean.TRUE.equals(quietly(m::isAll)) && !withAll) {
                break;
            }
            names.add(0, m.getName());
        }
        StringBuilder path = new StringBuilder(String.valueOf(hierarchyUniqueName));
        for (String each : names) {
            path.append(".[").append(each.replace("]", "]]")).append(']');
        }
        return path.toString();
    }

    public String caption() {
        return caption;
    }

    public String hierarchyName() {
        return hierarchyName;
    }

    public String hierarchyUniqueName() {
        return hierarchyUniqueName;
    }

    public String dimensionName() {
        return dimensionName;
    }

    public String dimensionUniqueName() {
        return dimensionUniqueName;
    }

    public String levelName() {
        return levelName;
    }

    public int depth() {
        return depth;
    }

    public boolean isAll() {
        return all;
    }

    public boolean isDefaultMember() {
        return defaultMember;
    }

    /**
     * @return whether the member says it is visible; a member the query hides answers no
     */
    public boolean isVisible() {
        return visible;
    }

    /**
     * @return the member of the engine the result held, for what a member does rather than what it showed
     */
    public Member member() {
        return source;
    }

    /**
     * @return the properties the level of the member declares, with their values
     */
    public Map<String, Object> properties() {
        return properties;
    }

    /**
     * @return the value of the property, read from the level's properties or else from the member
     */
    public Object property(String propertyName) {
        if (properties.containsKey(propertyName)) {
            return properties.get(propertyName);
        }
        return quietly(() -> source.getPropertyValue(propertyName));
    }

    boolean isCalled(String text) {
        return text.equals(name) || text.equals(uniqueName) || text.equals(caption);
    }

    @Override
    public String toString() {
        return uniqueName;
    }
}
