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
package org.eclipse.daanse.olap.function.def;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

import org.eclipse.daanse.olap.api.function.FunctionMetaData;
import org.eclipse.daanse.olap.api.function.FunctionResolver;

/**
 * The kind of work a function does, for a reader looking for examples of it: each package of function definitions
 * belongs to one group. The packages are cut one per function, so the group is this table. Where a package holds a
 * definition of another kind of work, the group of that kind takes it by name: the members of a level and of a
 * hierarchy lie in {@code set} and are navigation, as the members of a dimension are.
 */
public enum FunctionGroup {

    /** Building and changing sets: joins, differences, orders, filters, loops. */
    SET("set", "crossjoin", "except", "intersect", "union", "generate", "hierarchize", "subset", "headtail", "order",
            "sort", "unorder", "nonempty", "nonemptycrossjoin", "exists", "tupleitem", "nativizeset", "tuplecount"),
    /** Moving through a hierarchy: members, ancestors, descendants, neighbours. */
    NAVIGATION(List.of("set.members.", "set.level.LevelMembers"), "member", "ancestor", "descendants", "leadlag",
            "level", "levels", "hierarchy", "dimension", "dimensions", "root"),
    /** Windows of time: periods to date, parallel periods, last periods, opening and closing periods. */
    TIME("lastperiods", "openingclosingperiod", "parallelperiod", "periodstodate"),
    /** Adding up over a set. */
    AGGREGATE("aggregate", "sum", "count", "minmax"),
    /** Spread, regression and quantiles over a set. */
    STATISTICS("stdev", "var", "correlation", "covariance", "linreg", "percentile", "nthquartile"),
    /** Ranks and top or bottom parts of a set. */
    RANK("rank", "topbottomcount", "topbottompercentsum"),
    /** Opening and folding members on an axis, and totals of what is shown. */
    DRILL("drilldown", "drilldownlevel", "drilldownleveltopbottom", "drilldownmember", "toggledrillstate",
            "visualtotals"),
    /** Text: names, captions, formats, and objects written as text and read back. */
    TEXT("string", "format", "name", "uniquename", "caption", "settostr", "tupletostr", "strtoset", "strtotuple"),
    /** Conditions, operators and the guards against empty and erroneous values. */
    LOGIC("iif", "cast", "logical", "operators", "coalesceempty", "empty"),
    /** Values of cells, tuples, properties, parameters and key performance indicators. */
    VALUE("value", "tuple", "numeric", "properties", "parameter", "kpi", "cache", "as", "parentheses", "axis"),
    /** The functions of Visual Basic for Applications. */
    VBA("vba"),
    /** The functions of Excel. */
    EXCEL("excel"),
    /** Functions beyond the standard: user-defined ones and the engine's own. */
    EXTENSION("udf", "nonstandard");

    private static final String DEF = FunctionGroup.class.getPackageName() + ".";

    private final List<String> packages;

    private final List<String> taken;

    FunctionGroup(String... packages) {
        this(List.of(), packages);
    }

    FunctionGroup(List<String> taken, String... packages) {
        this.taken = taken;
        this.packages = List.of(packages);
    }

    /** The packages below {@code def} whose functions belong to this group. */
    public List<String> packages() {
        return packages;
    }

    /**
     * The definitions this group takes from the packages of other groups, by how their class names below {@code def}
     * begin: a package ending in a dot ({@code set.members.}), or the stem of the classes of one definition
     * ({@code set.level.LevelMembers}: its definition, resolver and calculation).
     */
    public List<String> taken() {
        return taken;
    }

    /** The name a reader sees, in lower case: {@code navigation}. */
    public String spoken() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** The group of the package below {@code def} named so; empty for any other. */
    public static Optional<FunctionGroup> ofPackage(String name) {
        for (FunctionGroup group : values()) {
            if (group.packages.contains(name)) {
                return Optional.of(group);
            }
        }
        return Optional.empty();
    }

    /**
     * The group of a function: that of the class of the resolver that offers it among its representative functions
     * ({@link #of(Class)}), where it is defined, as a call of it is grouped by the class of its definition. Where none
     * of the resolvers offers it, the first group of them taken by their class names. Several resolvers can answer one
     * name -- the {@code .Count} of a set and that of a tuple -- and the order they come in is not the one they were
     * registered in, so it decides nothing here.
     *
     * @param function  the function, as a resolver offers it
     * @param resolvers the resolvers of its name, in any order
     * @return its group; empty where no resolver lies in a package of function definitions
     */
    public static Optional<FunctionGroup> of(FunctionMetaData function, List<FunctionResolver> resolvers) {
        List<FunctionResolver> byName = resolvers.stream()
                .sorted(Comparator.comparing((FunctionResolver r) -> r.getClass().getName())).toList();
        for (FunctionResolver resolver : byName) {
            if (resolver.getRepresentativeFunctionMetaDatas().contains(function)) {
                Optional<FunctionGroup> group = of(resolver.getClass());
                if (group.isPresent()) {
                    return group;
                }
            }
        }
        return byName.stream().map(r -> of(r.getClass())).flatMap(Optional::stream).findFirst();
    }

    /**
     * The group of a class of a function definition: the group that takes it by name, else that of the package it lies
     * in; empty for a class outside them.
     */
    public static Optional<FunctionGroup> of(Class<?> type) {
        String name = type.getName();
        if (!name.startsWith(DEF)) {
            return Optional.empty();
        }
        String rest = name.substring(DEF.length());
        for (FunctionGroup group : values()) {
            if (group.taken.stream().anyMatch(rest::startsWith)) {
                return Optional.of(group);
            }
        }
        int dot = rest.indexOf('.');
        return dot < 0 ? Optional.empty() : ofPackage(rest.substring(0, dot));
    }
}
