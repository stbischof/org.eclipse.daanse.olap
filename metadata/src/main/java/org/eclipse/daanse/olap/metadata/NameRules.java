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
package org.eclipse.daanse.olap.metadata;

import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.eclipse.daanse.olap.findings.Rule;

/**
 * The rules a name in a catalog description obeys, as Analysis Services has them for the objects of a database
 * ([MS-SSAS] 2.2.4.2.1.1, notes 52 to 54; AMO {@code Utils.IsSyntacticallyValid}). Everywhere: a name is there, it has
 * no blank at its edge -- the server trims it when it creates the object, and between brackets it cannot be seen -- and
 * it has no control character but tab, line feed and carriage return, which the server strikes. For a catalog meant for
 * Analysis Services multidimensional ({@link Compatibility#SSAS_MULTIDIMENSIONAL}) also its own: at most 100
 * characters, no reserved device name, none of the characters AMO forbids for the kind of object, and a member property
 * named after no column of the member rowsets. A name with a dot or a closing bracket is remarked on everywhere else: a
 * client that splits a unique name at its dots reads it wrong, and MDX writes the bracket twice.
 *
 * <p>Calculated members and named sets are text of the MDX script, no objects with a name of their own: the server
 * keeps their blanks ({@code [   padded   ]} is found as written, {@code [padded]} is not), so only the first and the
 * last rule hold for them.
 */
public final class NameRules {

    /**
     * The kinds of object Analysis Services tells apart in what their names may carry (AMO
     * {@code Utils.GetInvalidChars}).
     */
    public enum Kind {
        /** A database: AMO forbids no character in its name. */
        CATALOG,
        /** A dimension, shared or as a cube uses it: the parentheses too. */
        DIMENSION,
        /**
         * A hierarchy: the characters of a level, as AMO checks it -- the specification's table forbids the parentheses
         * for a hierarchy as for a dimension; AMO, which SQL Server Data Tools check with, does not.
         */
        HIERARCHY,
        /** A level or an attribute: no parentheses forbidden. */
        LEVEL,
        /** A member property, an attribute relationship of Analysis Services: the full set, and no rowset column. */
        MEMBER_PROPERTY,
        /** Any other object -- cube, measure, measure group, KPI, perspective, role, action: the full set. */
        OTHER
    }

    /** What AMO forbids in the name of a level, a hierarchy or an attribute. */
    private static final String LEVEL_CHARACTERS = ".,;'`:/\\*|?\"&%$!+=[]{}<>";
    /** What AMO forbids in the name of a dimension and of every other object. */
    private static final String OTHER_CHARACTERS = ".,;'`:/\\*|?\"&%$!+=()[]{}<>";
    private static final int MAX_LENGTH = 100;
    private static final List<String> DEVICES = List.of("AUX", "CLOCK$", "COM1", "COM2", "COM3",
            "COM4", "COM5", "COM6", "COM7", "COM8", "COM9", "CON", "LPT1", "LPT2", "LPT3", "LPT4", "LPT5", "LPT6",
            "LPT7", "LPT8", "LPT9", "NUL", "PRN");
    /** The member rowset columns AMO keeps from an attribute relationship's name. */
    private static final Set<String> ROWSET_COLUMNS = Set.of("LCID", "NAME",
            "DIMENSION_UNIQUE_NAME", "HIERARCHY_UNIQUE_NAME", "CUSTOM_ROLLUP", "IS_DATAMEMBER", "LEVEL_NUMBER",
            "MEMBER_VALUE", "PARENT_COUNT", "PARENT_LEVEL", "MEMBER_CAPTION", "SKIPPED_LEVELS", "UNARY_OPERATOR",
            "ACTION_TYPE", "MEMBER_NAME", "MEMBER_TYPE", "UNIQUE_NAME", "MEMBER_UNIQUE_NAME", "PARENT_UNIQUE_NAME", ".",
            "KEY", "(ALL)", "ID", "CHILDREN_CARDINALITY", "LEVEL_UNIQUE_NAME", "CUSTOM_ROLLUP_PROPERTIES");

    private NameRules() {
    }

    /**
     * What a server the catalog is meant for refuses in the name of an object of this kind, in AMO's words, or
     * {@code null}: nothing under Daanse's own rules.
     */
    public static String underProfile(Kind kind, String name, Compatibility compatibility) {
        return message(underProfileBreach(kind, name, compatibility));
    }

    /**
     * What is wrong with a name.
     *
     * @param rule    the rule of the description it breaks
     * @param message what is wrong
     */
    record Breach(Rule rule, String message) {
    }

    private static String message(Breach breach) {
        return breach == null ? null : breach.message();
    }

    /** As {@link #underProfile(Kind, String, Compatibility)}, with the rule broken. */
    static Breach underProfileBreach(Kind kind, String name, Compatibility compatibility) {
        if (compatibility != Compatibility.SSAS_MULTIDIMENSIONAL || name == null) {
            return null;
        }
        if (name.length() > MAX_LENGTH) {
            return new Breach(DescriptionRules.M004, "The 'Name' property is too long (" + name.length()
                    + " characters). The maximum number of characters is " + MAX_LENGTH + ".");
        }
        for (String device : DEVICES) {
            if (device.equalsIgnoreCase(name)) {
                return new Breach(DescriptionRules.M005,
                        "The value of the 'Name' property cannot be the reserved string '" + device + "'.");
            }
        }
        String forbidden = kind == Kind.CATALOG ? "" : kind == Kind.LEVEL || kind == Kind.HIERARCHY
                ? LEVEL_CHARACTERS : OTHER_CHARACTERS;
        if (name.chars().anyMatch(c -> forbidden.indexOf(c) >= 0)) {
            return new Breach(DescriptionRules.M006, "The 'Name' property cannot contain any of the following"
                    + " characters: " + String.join(" ", forbidden.split("")));
        }
        if (kind == Kind.MEMBER_PROPERTY && ROWSET_COLUMNS.contains(name.toUpperCase(Locale.ROOT))) {
            return new Breach(DescriptionRules.M007,
                    "The value of the 'Name' property cannot be the reserved string '" + name + "'.");
        }
        return null;
    }

    /** What is worth knowing about a name that is no error, or {@code null}. */
    public static String remark(String name) {
        if (name == null) {
            return null;
        }
        if (name.indexOf('.') >= 0) {
            return "has a dot; a client that splits a unique name at its dots reads it wrong";
        }
        if (name.indexOf(']') >= 0) {
            return "has a closing bracket, which MDX writes twice";
        }
        return null;
    }

    /**
     * What is wrong with the name of an object of a catalog -- a cube, a dimension, a hierarchy, a level, a measure, a
     * role -- or {@code null} when nothing is.
     */
    public static String objectName(String name) {
        return message(objectNameBreach(name));
    }

    /** As {@link #objectName(String)}, with the rule broken. */
    static Breach objectNameBreach(String name) {
        Breach wrong = mdxNameBreach(name);
        if (wrong != null) {
            return wrong;
        }
        if (!name.equals(name.strip())) {
            return new Breach(DescriptionRules.M003,
                    "has a blank at its edge; Analysis Services trims it, and between brackets it cannot be seen");
        }
        return null;
    }

    /** What is wrong with the name of a calculated member or a named set, or {@code null} when nothing is. */
    public static String mdxName(String name) {
        return message(mdxNameBreach(name));
    }

    /** As {@link #mdxName(String)}, with the rule broken. */
    static Breach mdxNameBreach(String name) {
        if (name == null || name.isBlank()) {
            return new Breach(DescriptionRules.M001, "has no name");
        }
        for (int i = 0; i < name.length(); i++) {
            char c = name.charAt(i);
            if (c < 0x20 && c != '\t' && c != '\n' && c != '\r') {
                return new Breach(DescriptionRules.M002, "has the control character U+"
                        + String.format("%04X", (int) c) + "; Analysis Services strikes it from a name");
            }
        }
        return null;
    }
}
