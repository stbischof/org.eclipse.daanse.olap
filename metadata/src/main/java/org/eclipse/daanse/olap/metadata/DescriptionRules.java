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
package org.eclipse.daanse.olap.metadata;

import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

import org.eclipse.daanse.olap.findings.Consequence;
import org.eclipse.daanse.olap.findings.Rule;
import org.eclipse.daanse.olap.findings.RuleId;
import org.eclipse.daanse.olap.findings.Severity;

/**
 * The rules a catalog description is held to when it is built: the family {@code description}, the family
 * {@code olap} for rules any description of an OLAP catalog shares, and the family {@code knowledge} for what is
 * written about a catalog. Each rule says what it asks in one sentence; a finding of a rule stops the build unless the
 * rule is a warning, and no policy may give it another consequence.
 */
public final class DescriptionRules {

    public static final Rule M001 = stops("description/M001",
            "Every named object of a catalog has a name that is not empty.");

    public static final Rule M002 = stops("description/M002", "A name of a catalog object has no control character.");

    public static final Rule M003 = stops("description/M003",
            "A name of a catalog object other than a calculated member or named set has no blank at its start or end.");

    public static final Rule M004 = stops("description/M004",
            "Under the SSAS compatibility a name is at most 100 characters long.");

    public static final Rule M005 = stops("description/M005",
            "Under the SSAS compatibility a name is not a reserved device name such as CON, NUL, COM1 or LPT1.");

    public static final Rule M006 = stops("description/M006",
            "Under the SSAS compatibility a name contains none of the characters that AMO forbids.");

    public static final Rule M007 = stops("description/M007",
            "Under the SSAS compatibility the name of a member property is not a reserved rowset column name.");

    public static final Rule M008 = stops("description/M008",
            "The compatibility word of a catalog names a known server.");

    public static final Rule M009 = warns("description/M009",
            "A name has no dot and no closing bracket that a client could misread.");

    public static final Rule M010 = stops("description/M010", "A named set has a formula.");

    public static final Rule M011 = stops("description/M011", "A function has a body.");

    public static final Rule M012 = stops("description/M012", "A calculated member has a formula.");

    public static final Rule M013 = stops("description/M013", "A calculated member names the hierarchy it belongs to.");

    public static final Rule M014 = stops("description/M014", "A KPI has a value expression.");

    public static final Rule M015 = stops("description/M015",
            "A default member that a perspective gives to a hierarchy has text.");

    public static final Rule M016 = stops("description/M016",
            "A catalog has no two shared dimensions with the same name.");

    public static final Rule M017 = stops("description/M017", "A catalog has no two cubes with the same name.");

    public static final Rule M018 = stops("description/M018",
            "A catalog or cube has no two named sets with the same name.");

    public static final Rule M019 = stops("description/M019", "A catalog has no two roles with the same name.");

    public static final Rule M020 = stops("description/M020", "A catalog has no two parameters with the same name.");

    public static final Rule M021 = stops("description/M021", "A catalog has no two functions with the same name.");

    public static final Rule M022 = stops("description/M022", "A catalog has no two perspectives with the same name.");

    public static final Rule M023 = stops("description/M023", "A dimension has no two hierarchies with the same name.");

    public static final Rule M024 = stops("description/M024",
            "A level has no two member properties with the same name.");

    public static final Rule M025 = stops("description/M025",
            "A cube has no two measures with the same name, calculated measures included.");

    public static final Rule M026 = stops("description/M026", "A cube has no two KPIs with the same name.");

    public static final Rule M027 = stops("description/M027", "A cube has no two measure groups with the same name.");

    public static final Rule M028 = stops("description/M028", "A cube has no two actions with the same name.");

    public static final Rule M029 = stops("description/M029", "A hierarchy has no two levels with the same name.");

    public static final Rule M030 = stops("description/M030",
            "A perspective does not have the name of a cube of the catalog.");

    public static final Rule M031 = stops("description/M031", "A dimension has at least one hierarchy.");

    public static final Rule M032 = stops("description/M032", "A parent-child hierarchy has exactly one level.");

    public static final Rule M033 = stops("description/M033", "A hierarchy has at least one level.");

    public static final Rule M034 = stops("description/M034", "A level of a time kind belongs to a time dimension.");

    public static final Rule M035 = stops("description/M035", "A dimension usage is not named Measures.");

    public static final Rule M036 = stops("description/M036", "A dimension usage names a dimension.");

    public static final Rule M037 = stops("description/M037",
            "A hierarchy that a dimension usage leaves out of the cube has no default member.");

    public static final Rule M038 = stops("description/M038",
            "A dimension usage keeps at least one hierarchy of its dimension in the cube.");

    public static final Rule M039 = stops("description/M039", "A cube has at least one stored measure.");

    public static final Rule M040 = stops("description/M040",
            "A role either unites other roles or has grants of its own, not both.");

    public static final Rule M041 = stops("description/M041",
            "A measure group has at most one distinct count measure.");

    public static final Rule M042 = stops("description/M042",
            "A measure that aggregates over time belongs to a group that varies by a time dimension.");

    public static final Rule M043 = stops("description/M043",
            "A measure group reads a dimension directly at a slice only through a bridge group.");

    public static final Rule M044 = stops("description/M044",
            "The measure group that a KPI is shown with is a measure group of its cube.");

    public static final Rule M045 = stops("description/M045", "The parent KPI of a KPI is a KPI of the same cube.");

    public static final Rule M046 = stops("description/M046", "The parent KPIs of a cube form no ring.");

    public static final Rule M047 = stops("description/M047", "Every measure has an aggregator.");

    public static final Rule M048 = stops("description/M048",
            "A cube has at most one default drill-through action for each measure group or for all cells.");

    public static final Rule M049 = stops("description/M049", "A drill-through action has a list of what it returns.");

    public static final Rule M050 = stops("description/M050",
            "A drill-through action has no null entry among its returns.");

    public static final Rule M051 = stops("description/M051",
            "A drill-through action returns stored measures only, not calculated measures.");

    public static final Rule M052 = stops("description/M052",
            "Every entry that a drill-through action returns is a level, a level property or a stored measure of the "
            + "cube.");

    public static final Rule M053 = stops("description/M053",
            "A drill-through action returns at most a positive number of rows.");

    public static final Rule M054 = stops("description/M054",
            "A drill-through action offered on a measure group names a measure group the cube has.");

    public static final Rule M055 = stops("description/M055",
            "A drill-through action returns only measures of the measure group on whose cells it is offered.");

    public static final Rule M056 = stops("description/M056",
            "A standard action states the content type of its content.");

    public static final Rule M057 = stops("description/M057", "A standard action has an expression for its content.");

    public static final Rule M058 = stops("description/M058", "A report action names the report server.");

    public static final Rule M059 = stops("description/M059", "A report action names the path of the report.");

    public static final Rule M060 = stops("description/M060",
            "Every parameter of a report action has a name and a value.");

    public static final Rule M061 = stops("description/M061", "An action states what it is offered on.");

    public static final Rule M062 = stops("description/M062",
            "An action whose target is not the cube names the elements it is offered on.");

    public static final Rule M063 = stops("description/M063",
            "An action whose caption is computed with MDX has caption text.");

    public static final Rule M064 = stops("description/M064",
            "A scope in a cube script names at least one set and no empty one.");

    public static final Rule M065 = stops("description/M065", "An assignment in a cube script has a formula.");

    public static final Rule M066 = stops("description/M066",
            "An assignment to This in a cube script stands inside a scope.");

    public static final Rule M067 = stops("description/M067",
            "A freeze in a cube script names a set or stands inside a scope.");

    public static final Rule M068 = stops("description/M068", "A condition in a cube script is not empty.");

    public static final Rule M069 = stops("description/M069", "A perspective shows a cube that the catalog declares.");

    public static final Rule M070 = stops("description/M070",
            "A perspective shows only dimensions that its cube uses.");

    public static final Rule M071 = stops("description/M071",
            "A perspective shows only hierarchies that the shown dimension has.");

    public static final Rule M072 = stops("description/M072",
            "A perspective gives a default member only to a hierarchy that it shows.");

    public static final Rule M073 = stops("description/M073", "A perspective shows only measure groups of its cube.");

    public static final Rule M074 = stops("description/M074",
            "A perspective shows only measures that the shown measure group has.");

    public static final Rule M075 = stops("description/M075",
            "A perspective shows only calculated members, named sets, KPIs and actions that its cube has.");

    public static final Rule M076 = stops("description/M076",
            "A perspective default measure is a measure that the perspective shows.");

    public static final Rule M077 = stops("description/M077", "A virtual cube draws only from cubes of its catalog.");

    public static final Rule M078 = stops("description/M078",
            "A virtual measure comes from a cube that the virtual cube draws from.");

    public static final Rule M079 = stops("description/M079",
            "A virtual dimension is a dimension of at least one cube that the virtual cube draws from.");

    public static final Rule M080 = stops("description/M080",
            "A cube dimension joined by a foreign key to the cube facts has a fact table named by the cube.");

    public static final Rule M081 = stops("description/M081",
            "A level that reads columns has a table, named by its hierarchy or by the cube.");

    public static final Rule M082 = stops("description/M082", "A level keyed by several columns has a name column.");

    public static final Rule M083 = stops("description/M083",
            "Every column a level, hierarchy or measure reads lies in one of the tables it is read from.");

    public static final Rule M084 = stops("description/M084",
            "A measure group varies only by dimensions that lie in its own fact table or are joined by a foreign key.");

    public static final Rule M085 = stops("description/M085",
            "An aggregation table given by name has a fact count column.");

    public static final Rule M086 = stops("description/M086",
            "A writeback table writes only dimensions that the cube uses.");

    public static final Rule M087 = stops("description/M087", "A writeback table writes only measures of its cube.");

    public static final Rule M088 = stops("description/M088",
            "A reference dimension of a measure group goes through a dimension by which the group varies.");

    public static final Rule M089 = stops("description/M089",
            "The intermediate dimension of a reference dimension is reached by a foreign key.");

    public static final Rule M090 = stops("description/M090",
            "A dimension reached through a bridge group has neither a join nor a granularity of its own.");

    public static final Rule M091 = stops("description/M091",
            "The bridge group of a dimension is a measure group of the cube.");

    public static final Rule M092 = stops("description/M092", "A measure group is not its own bridge group.");

    public static final Rule M093 = stops("description/M093",
            "The bridge group of a dimension varies by that dimension.");

    public static final Rule M094 = stops("description/M094",
            "The bridge group of a dimension shares another dimension with the measure group.");

    public static final Rule M095 = stops("description/M095", "The scale of a measure expression is not negative.");

    public static final Rule M096 = stops("description/M096",
            "The measure named by a measure expression is a stored measure of the cube.");

    public static final Rule M097 = stops("description/M097",
            "The other measure of a measure expression lies in a group that bridges a dimension of the measure group.");

    public static final Rule M098 = stops("description/M098",
            "A measure expression shares exactly one dimension between the two measure groups.");

    public static final Rule M099 = stops("description/M099", "A shared dimension is declared once in a catalog.");

    public static final Rule M100 = stops("description/M100",
            "A united role combines only roles that the catalog declares.");

    public static final Rule M103 = stops("description/M103", "A parent-child hierarchy has exactly one level.");

    public static final Rule M104 = stops("description/M104", "A parent-child hierarchy is not ragged.");

    public static final Rule M106 = stops("description/M106",
            "Only a parent-child hierarchy names its levels by a template.");

    public static final Rule M107 = stops("description/M107", "Only a parent-child hierarchy shows data members.");

    public static final Rule M108 = stops("description/M108", "Only a parent-child hierarchy names a parent column.");

    public static final Rule M111 = stops("description/M111",
            "A cube that names aggregation tables or a writeback table names its facts.");

    public static final Rule M112 = stops("description/M112",
            "A dimension usage of a cube uses a shared dimension the catalog declares.");

    public static final Rule M115 = warns("description/M115",
            "A named set is named unlike every measure of its cube, as an unqualified name could mean either.");

    public static final Rule O3 = stops("olap/O3",
            "The granularity of a regular dimension link is an attribute of the linked dimension.");

    public static final Rule O4 = stops("olap/O4",
            "The default measure of a cube is one of the measures of that cube.");

    public static final Rule O5 = stops("olap/O5",
            "A measure group links each dimension use of its own cube exactly once.");

    public static final Rule O8 = stops("olap/O8",
            "A role named as default role or as part of a union is a role of the catalog and is united at most once, "
            + "never with itself.");

    public static final Rule O9 = stops("olap/O9",
            "A calculated member stands in a hierarchy of a dimension use of its own cube and is shown with a measure "
            + "group of that cube.");

    public static final Rule O10 = stops("olap/O10",
            "A cube has either measure groups or base cubes, not both and not neither.");

    public static final Rule O11 = stops("olap/O11",
            "The default hierarchy of a dimension, and every hierarchy named by a dimension use, is a hierarchy of "
            + "that dimension.");

    public static final Rule O15 = stops("olap/O15", "The dimension uses of a cube have different names.");

    public static final Rule K1 = stops("knowledge/K1", "An id is used by one entry of the knowledge only.");

    public static final Rule K2 = stops("knowledge/K2", "The parent of a text is a text that exists.");

    public static final Rule K3 = stops("knowledge/K3", "A text describes a term or a concept that exists.");

    public static final Rule K4 = stops("knowledge/K4",
            "A text is not a section of itself through its chain of parents.");

    public static final Rule K5 = stops("knowledge/K5", "The preferred term of a term is a term that exists.");

    public static final Rule K6 = stops("knowledge/K6", "The preferred term of a term is not itself a synonym.");

    public static final Rule K7 = stops("knowledge/K7", "Every narrower or related term of a term exists.");

    public static final Rule K8 = stops("knowledge/K8", "Every concept a term names exists.");

    public static final Rule K9 = stops("knowledge/K9", "Every concept related to a concept exists.");

    public static final Rule K10 = stops("knowledge/K10",
            "Knowledge about an element names an id that the knowledge has.");

    public static final Rule K11 = stops("knowledge/K11",
            "Knowledge about an element of a cube is about a cube of the catalog.");

    /** A binding of a vocabulary names a container the knowledge has. */
    public static final Rule K12 = stops("knowledge/K12", "A binding of a vocabulary names a container that exists.");

    /** A container lies in a container that exists and holds descriptions, terms and concepts that exist. */
    public static final Rule K13 = stops("knowledge/K13",
            "A container lies in a container that exists and holds descriptions, terms and concepts that exist.");

    /** A container bound inside a container bound already adds nothing: a narrower area is a sibling. */
    public static final Rule K14 = warns("knowledge/K14",
            "A container bound inside a bound container adds nothing; a narrower area is a sibling.");

    /** A container no binding reaches is named, with what it counts as. */
    public static final Rule K15 = warns("knowledge/K15",
            "A container is bound to the elements that use it; one no binding reaches counts as the catalog says.");

    /** A container is owned by the catalog or by a cube of it. */
    public static final Rule K16 = stops("knowledge/K16", "A container is owned by the catalog or by a cube of it.");

    /** A container imported from a knowledge package is found there; one that is not stays an open import. */
    public static final Rule K17 = warns("knowledge/K17",
            "A container imported from a knowledge package is found there; one that is not is named.");

    /** Every rule above, in the order of their codes within each family. */
    public static final List<Rule> ALL = List.of(
            M001, M002, M003, M004, M005, M006, M007, M008, M009, M010, M011, M012, M013, M014, M015, M016, M017, M018,
            M019, M020, M021, M022, M023, M024, M025, M026, M027, M028, M029, M030, M031, M032, M033, M034, M035, M036,
            M037, M038, M039, M040, M041, M042, M043, M044, M045, M046, M047, M048, M049, M050, M051, M052, M053, M054,
            M055, M056, M057, M058, M059, M060, M061, M062, M063, M064, M065, M066, M067, M068, M069, M070, M071, M072,
            M073, M074, M075, M076, M077, M078, M079, M080, M081, M082, M083, M084, M085, M086, M087, M088, M089, M090,
            M091, M092, M093, M094, M095, M096, M097, M098, M099, M100, M103, M104, M106, M107, M108, M111, M112, M115,
            O3, O4, O5, O8, O9, O10, O11, O15, K1, K2, K3, K4, K5, K6, K7, K8, K9, K10, K11, K12, K13, K14, K15, K16,
            K17);

    /** The families whose rules the description knows all of. */
    public static final List<String> FAMILIES = List.of("description", "olap", "knowledge");

    private static final Map<RuleId, Rule> BY_ID = ALL.stream()
            .collect(Collectors.toUnmodifiableMap(Rule::id, rule -> rule));

    /** The rule of an id, if the description knows it. */
    public static Optional<Rule> of(RuleId id) {
        return Optional.ofNullable(BY_ID.get(id));
    }

    private DescriptionRules() {
    }

    private static Rule stops(String id, String says) {
        return new Rule(RuleId.of(id), Severity.ERROR, EnumSet.of(Consequence.ABORT), Consequence.ABORT, says);
    }

    private static Rule warns(String id, String says) {
        return new Rule(RuleId.of(id), Severity.WARNING, EnumSet.of(Consequence.REPORT), Consequence.REPORT, says);
    }
}
