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
 *   Stefan Bischof (bipolis.org) - initial
 */
package org.eclipse.daanse.olap.itests.common.slicer;

import java.util.LinkedHashMap;
import java.util.Map;

import org.eclipse.daanse.olap.api.element.Level;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.element.MetaData;
import org.eclipse.daanse.olap.api.element.Property;
import org.eclipse.daanse.olap.element.MemberBase;
import org.eclipse.daanse.olap.element.OlapMetaDataBase;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * A member that knows its name, its parent and its own properties, for example
 * {@code PlainMember.of(level, "A", null)}.
 */
final class PlainMember extends MemberBase {

    private static final Logger LOGGER = LoggerFactory.getLogger(PlainMember.class);

    private final String name;
    private final Map<String, Object> properties = new LinkedHashMap<>();
    private int ordinal;
    private int depth;

    private PlainMember(Member parent, Level level, MemberType type, String name) {
        super(parent, level, type);
        this.name = name;
        this.uniqueName = parent == null ? level.getHierarchy().getUniqueName() + ".[" + name + "]"
                : parent.getUniqueName() + ".[" + name + "]";
    }

    static PlainMember of(Level level, String name, Member parent) {
        return new PlainMember(parent, level, MemberType.REGULAR, name);
    }

    static PlainMember nullMemberOf(Level level, String name) {
        return new PlainMember(null, level, MemberType.NULL, name);
    }

    PlainMember ordinal(int value) {
        this.ordinal = value;
        return this;
    }

    PlainMember depth(int value) {
        this.depth = value;
        return this;
    }

    PlainMember property(String propertyName, Object value) {
        properties.put(propertyName, value);
        return this;
    }

    @Override
    protected Logger getLogger() {
        return LOGGER;
    }

    @Override
    public String getName() {
        return name;
    }

    @Override
    public Object getCaptionValue() {
        return name + " caption";
    }

    @Override
    public String getCaption() {
        return (String) getCaptionValue();
    }

    @Override
    public int getOrdinal() {
        return ordinal;
    }

    @Override
    public int getDepth() {
        return depth;
    }

    @Override
    public Object getPropertyValue(String propertyName) {
        return getPropertyValue(propertyName, true);
    }

    @Override
    public Object getPropertyValue(String propertyName, boolean matchCase) {
        return properties.get(propertyName);
    }

    @Override
    public String getPropertyFormattedValue(String propertyName) {
        Object value = getPropertyValue(propertyName);
        return value == null ? null : value.toString();
    }

    @Override
    public void setProperty(String propertyName, Object value) {
        properties.put(propertyName, value);
    }

    @Override
    public Property[] getProperties() {
        return new Property[0];
    }

    @Override
    public boolean isCalculatedInQuery() {
        return false;
    }

    @Override
    public void setName(String newName) {
        throw new UnsupportedOperationException("a plain member of a test keeps the name it was built with");
    }

    @Override
    public MetaData getMetaData() {
        return OlapMetaDataBase.empty();
    }

    @Override
    public int compareTo(Object other) {
        return other instanceof Member member ? getUniqueName().compareTo(member.getUniqueName()) : -1;
    }
}
