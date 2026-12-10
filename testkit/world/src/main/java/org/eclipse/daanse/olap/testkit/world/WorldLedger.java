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
package org.eclipse.daanse.olap.testkit.world;

import java.io.IOException;
import java.lang.annotation.Annotation;
import java.lang.reflect.Method;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Supplier;

import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.result.Axis;
import org.eclipse.daanse.olap.api.result.Cell;
import org.eclipse.daanse.olap.api.result.Position;
import org.eclipse.daanse.olap.api.result.Result;
import org.eclipse.daanse.olap.testkit.result.CellView;
import org.eclipse.daanse.olap.testkit.result.MemberView;
import org.eclipse.daanse.olap.testkit.result.PositionView;
import org.eclipse.daanse.olap.testkit.result.QueryOutcome;
import org.eclipse.daanse.olap.testkit.result.ResultView;

/**
 * The ledger of the worlds: with {@code -Ddaanse.worldledger=<dir>} every query a world executes through its
 * kit is written as one JSON line ({@code "record":"query"}) to {@code <dir>/worlds-<pid>.jsonl} -- the test
 * that asked it (class and method), the art, the roles, user, custom text or locale it was asked under, the
 * MDX as the world wrote it, and its answer: the members of every axis and of the slicer, and each cell with
 * its value and its formatted value; or the failure. The question a query was asked with ({@link Ask}) goes
 * into {@code question}, with the language it is written in, the reason it asks none into {@code skip}; a
 * test marked {@link NoQuestion} gives its reason as {@code skip}. A world writes its catalog once
 * ({@code "record":"catalog"}). The test is the innermost method on the calling thread's stack that JUnit
 * runs as a test (or as its set-up), so a run may stay parallel; on a thread a test started, which has no
 * such method, it is the test that thread was started in ({@link TestOfTheThread}). A query sent past the kit
 * -- straight to a connection -- is not written.
 */
public final class WorldLedger {

    public static final String PROPERTY = "daanse.worldledger";
    /** The folder of the worlds' test sources, where a run knows it. */
    public static final String SOURCES = "daanse.worldledger.sources";
    private static final int MAX_CELLS = 10_000;

    private WorldLedger() {
    }

    public static boolean active() {
        return System.getProperty(PROPERTY) != null;
    }

    /** A test that asks: its class (by its binary name, and as a class where it is known) and its method. */
    record Asker(String className, String methodName, Class<?> type) {
    }

    /**
     * The test a thread runs, set when JUnit starts it on that thread and removed when it ends or a container starts
     * there; a thread started meanwhile keeps the value it was started with, so its queries are the test's.
     */
    private static final InheritableThreadLocal<Asker> RUNNING = new InheritableThreadLocal<>();

    /** The test the calling thread runs from now on, or none. */
    static void running(Asker test) {
        if (test == null) {
            RUNNING.remove();
        } else {
            RUNNING.set(test);
        }
    }

    /** The switch of the guard: with {@code -Ddaanse.worlds.questions=required} every query says what it asks. */
    public static final String QUESTIONS = "daanse.worlds.questions";

    /**
     * Runs the query; with the ledger on, writes its answer or its failure and passes either on unchanged. With the guard
     * on, a query that neither says what it asks nor why it asks nothing ({@link Ask}), and is not in a
     * {@link NoQuestion} test, fails before it runs.
     */
    public static Result recorded(String art, Ask ask, List<String> roles, String locale, Supplier<Result> query) {
        guard(ask);
        if (!active()) {
            return query.get();
        }
        Result result;
        try {
            result = query.get();
        } catch (RuntimeException | Error e) {
            failed(art, ask, roles, locale, e);
            throw e;
        }
        answered(art, ask, roles, locale, result);
        return result;
    }

    /**
     * Runs a DRILLTHROUGH statement; with the ledger on, writes its rows -- labels and values, marked
     * {@code kind: drillthrough} -- or its failure and passes either on unchanged. The guard holds as for a query.
     */
    public static <R> R drilled(String art, Ask ask, Supplier<R> drill, Function<R, Map<String, Object>> rows) {
        guard(ask);
        if (!active()) {
            return drill.get();
        }
        R drilled;
        try {
            drilled = drill.get();
        } catch (RuntimeException | Error e) {
            Map<String, Object> line = head(art, ask, List.of(), null);
            line.put("kind", "drillthrough");
            line.put("failure", messages(e));
            write(line);
            throw e;
        }
        Map<String, Object> line = head(art, ask, List.of(), null);
        line.put("kind", "drillthrough");
        line.put("rows", rows.apply(drilled));
        write(line);
        return drilled;
    }

    /**
     * Runs a query whose outcome carries its answer or its failure ({@link World#run(Ask)}); with the ledger on, writes
     * either, and passes the outcome on unchanged. The guard is the one of {@link #recorded}.
     */
    public static QueryOutcome outcome(String art, Ask ask, List<String> roles, String locale,
            Supplier<QueryOutcome> run) {
        guard(ask);
        QueryOutcome outcome = run.get();
        if (!active()) {
            return outcome;
        }
        Map<String, Object> line = head(art, ask, roles, locale);
        if (outcome.view().isPresent()) {
            line.put("result", result(outcome.view().get()));
        } else {
            line.put("failure", messages(outcome.failure().orElseThrow()));
        }
        write(line);
        return outcome;
    }

    /** A query that neither says what it asks nor why it asks nothing, outside a {@link NoQuestion} test, fails. */
    private static void guard(Ask ask) {
        if ("required".equals(System.getProperty(QUESTIONS)) && !ask.marked() && noQuestion(caller()) == null) {
            throw new AssertionError("a world's query says what it asks -- Ask.of(shortQuestion, longQuestion, mdx), "
                    + "Ask.skip(reason, mdx), or @NoQuestion on its test:\n" + ask.mdx());
        }
    }

    /** Members of a level written into a description; a level with more is cut and says so. */
    private static final int MEMBER_LIMIT = 200;

    /**
     * Writes the catalog the world was opened on, as {@code daanse.olap-context/1} describes a catalog: its cubes with
     * their measures (formulas of calculated ones), dimensions, hierarchies, levels -- each with its kind of time, how
     * many members it has and its first two members -- and members, named sets and KPIs, names, captions and
     * descriptions -- read from the opened context when the world closes, after its test asked
     * everything, so the reading changes no cache or statement a test counts. A failure to read is written, not
     * thrown.
     */
    public static void described(String art, org.eclipse.daanse.olap.api.Context<?> context) {
        Map<String, Object> line = new LinkedHashMap<>();
        Asker test = caller();
        line.put("record", "catalog");
        line.put("class", test == null ? null : test.className());
        line.put("method", test == null ? null : test.methodName());
        line.put("art", art);
        try {
            line.put("context", context(context));
        } catch (RuntimeException | Error e) {
            line.put("failure", List.of(e.getClass().getSimpleName() + ": " + e.getMessage()));
        }
        write(line);
    }

    private static Map<String, Object> context(org.eclipse.daanse.olap.api.Context<?> context) {
        org.eclipse.daanse.olap.api.connection.Connection connection = context.getConnectionWithDefaultRole();
        org.eclipse.daanse.olap.api.element.Catalog catalog = connection.getCatalog();
        org.eclipse.daanse.olap.api.catalog.CatalogReader reader = connection.getCatalogReader();
        Map<String, Object> doc = new LinkedHashMap<>();
        doc.put("format", "daanse.olap-context/1");
        Map<String, Object> c = new LinkedHashMap<>();
        c.put("name", catalog.getName());
        c.put("description", catalog.getDescription());
        doc.put("catalog", c);
        List<Object> cubes = new ArrayList<>();
        for (org.eclipse.daanse.olap.api.element.Cube cube : catalog.getCubes()) {
            Map<String, Object> cm = new LinkedHashMap<>();
            Map<String, Object> summary = new LinkedHashMap<>();
            summary.put("name", cube.getName());
            summary.put("caption", cube.getCaption());
            summary.put("description", cube.getDescription());
            cm.put("summary", summary);
            List<Object> measures = new ArrayList<>();
            List<Object> dimensions = new ArrayList<>();
            for (org.eclipse.daanse.olap.api.element.Dimension dimension : reader.getCubeDimensions(cube)) {
                if (dimension.isMeasures()) {
                    for (org.eclipse.daanse.olap.api.element.Hierarchy h : reader.getDimensionHierarchies(dimension)) {
                        // the measure a question without one is answered by
                        if (h.getDefaultMember() != null) {
                            summary.put("defaultMeasure", h.getDefaultMember().getUniqueName());
                        }
                        for (org.eclipse.daanse.olap.api.element.Level level : h.getLevels()) {
                            for (Member measure : reader.getLevelMembers(level, true)) {
                                measures.add(measure(measure));
                            }
                        }
                    }
                    continue;
                }
                dimensions.add(dimension(dimension, reader));
            }
            cm.put("measures", measures);
            cm.put("dimensions", dimensions);
            List<Object> sets = new ArrayList<>();
            for (org.eclipse.daanse.olap.api.element.NamedSet set : cube.getNamedSets()) {
                Map<String, Object> sm = new LinkedHashMap<>();
                sm.put("name", set.getName());
                sm.put("caption", set.getCaption());
                sm.put("description", set.getDescription());
                sm.put("expression", set.getExp() == null ? null
                        : org.eclipse.daanse.olap.common.Util.unparse(set.getExp()));
                sets.add(sm);
            }
            cm.put("namedSets", sets);
            List<Object> kpis = new ArrayList<>();
            for (org.eclipse.daanse.olap.api.element.KPI kpi : cube.getKPIs()) {
                Map<String, Object> km = new LinkedHashMap<>();
                km.put("name", kpi.getName());
                km.put("description", kpi.getDescription());
                km.put("displayFolder", kpi.getDisplayFolder());
                km.put("value", kpi.getValue());
                km.put("goal", kpi.getGoal());
                km.put("status", kpi.getStatus());
                km.put("trend", kpi.getTrend());
                kpis.add(km);
            }
            cm.put("kpis", kpis);
            cubes.add(cm);
        }
        doc.put("cubes", cubes);
        List<Object> terms = terms(catalog);
        if (!terms.isEmpty()) {
            doc.put("terms", terms);
        }
        List<Object> texts = texts(catalog);
        if (!texts.isEmpty()) {
            doc.put("texts", texts);
        }
        return doc;
    }

    /**
     * The texts of the catalog -- descriptions, the chapters and sections of a handbook -- as the server's
     * {@code DAANSESCHEMA_DESCRIPTIONS} rowset gives them: one row per text and the element it is found for, with the
     * rowset's columns; a column without a value is left out.
     */
    static List<Object> texts(org.eclipse.daanse.olap.api.element.Catalog catalog) {
        org.eclipse.daanse.olap.knowledge.CatalogKnowledge knowledge = catalog.getKnowledge();
        Map<String, org.eclipse.daanse.olap.knowledge.CatalogKnowledge.Description> byId = new LinkedHashMap<>();
        knowledge.descriptions().forEach(t -> byId.putIfAbsent(t.id(), t));
        List<Object> rows = new ArrayList<>();
        for (org.eclipse.daanse.olap.knowledge.CatalogKnowledge.Target target : knowledge.targets()) {
            for (org.eclipse.daanse.olap.knowledge.CatalogKnowledge.Found found : knowledge.about(target)) {
                org.eclipse.daanse.olap.knowledge.CatalogKnowledge.Description text = byId.get(found.id());
                if (found.kind() != org.eclipse.daanse.olap.knowledge.CatalogKnowledge.Kind.DESCRIPTION || text == null) {
                    continue;
                }
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("CATALOG_NAME", catalog.getName());
                put(row, "CUBE_NAME", target.cube());
                row.put("ELEMENT_TYPE", target.type().spoken());
                row.put("ELEMENT_UNIQUE_NAME", target.type()
                        == org.eclipse.daanse.olap.knowledge.CatalogKnowledge.ElementType.CATALOG ? catalog.getName()
                                : target.uniqueName());
                row.put("REACHED_BY", found.way().name());
                row.put("DESCRIPTION_ID", text.id());
                put(row, "PARENT_DESCRIPTION_ID", text.parent());
                row.put("ORDINAL", text.ordinal());
                put(row, "DESCRIPTION_NAME", text.name());
                put(row, "DESCRIPTION_TYPE", text.type());
                put(row, "LANGUAGE", text.language());
                put(row, "BODY", text.body());
                rows.add(row);
            }
        }
        return rows;
    }

    /**
     * The words of the catalog as the server's {@code DAANSESCHEMA_TERMS} rowset gives them: one row per term and the
     * element it is found for, with the rowset's columns; a column without a value is left out.
     */
    static List<Object> terms(org.eclipse.daanse.olap.api.element.Catalog catalog) {
        org.eclipse.daanse.olap.knowledge.CatalogKnowledge knowledge = catalog.getKnowledge();
        Map<String, org.eclipse.daanse.olap.knowledge.CatalogKnowledge.Term> byId = new LinkedHashMap<>();
        knowledge.terms().forEach(t -> byId.putIfAbsent(t.id(), t));
        Map<String, org.eclipse.daanse.olap.knowledge.CatalogKnowledge.Concept> concepts = new LinkedHashMap<>();
        knowledge.concepts().forEach(c -> concepts.putIfAbsent(c.id(), c));
        List<Object> rows = new ArrayList<>();
        for (org.eclipse.daanse.olap.knowledge.CatalogKnowledge.Target target : knowledge.targets()) {
            for (org.eclipse.daanse.olap.knowledge.CatalogKnowledge.Found found : knowledge.about(target)) {
                org.eclipse.daanse.olap.knowledge.CatalogKnowledge.Term term = byId.get(found.id());
                if (found.kind() != org.eclipse.daanse.olap.knowledge.CatalogKnowledge.Kind.TERM || term == null) {
                    continue;
                }
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("CATALOG_NAME", catalog.getName());
                put(row, "CUBE_NAME", target.cube());
                row.put("ELEMENT_TYPE", target.type().spoken());
                row.put("ELEMENT_UNIQUE_NAME", target.type()
                        == org.eclipse.daanse.olap.knowledge.CatalogKnowledge.ElementType.CATALOG ? catalog.getName()
                                : target.uniqueName());
                row.put("REACHED_BY", found.way().name());
                row.put("TERM_ID", term.id());
                row.put("TERM", term.text());
                put(row, "LANGUAGE", term.language());
                put(row, "GLOSSARY_NAME", term.glossary());
                row.put("TERM_KIND", found.termKind().spoken());
                put(row, "PREFERRED_TERM_ID", term.preferred());
                put(row, "DEFINITION", term.definition());
                put(row, "EXAMPLE", term.example());
                put(row, "USAGE", term.usage());
                List<org.eclipse.daanse.olap.knowledge.CatalogKnowledge.Concept> named = term.concepts().stream()
                        .map(concepts::get).filter(java.util.Objects::nonNull).toList();
                if (!named.isEmpty()) {
                    row.put("CONCEPT_NAME", named.stream().map(c -> c.name())
                            .collect(java.util.stream.Collectors.joining("; ")));
                    String paths = named.stream().map(c -> c.taxonomyPath()).filter(p -> p != null && !p.isEmpty())
                            .distinct().collect(java.util.stream.Collectors.joining("; "));
                    put(row, "TAXONOMY_PATH", paths.isEmpty() ? null : paths);
                }
                rows.add(row);
            }
        }
        return rows;
    }

    private static void put(Map<String, Object> row, String column, String value) {
        if (value != null) {
            row.put(column, value);
        }
    }

    private static Map<String, Object> measure(Member measure) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("name", measure.getName());
        m.put("uniqueName", measure.getUniqueName());
        m.put("caption", measure.getCaption());
        m.put("description", measure.getDescription());
        m.put("formatString", String.valueOf(Optional.ofNullable(measure.getPropertyValue("FORMAT_STRING")).orElse("")));
        m.put("visible", measure.isVisible());
        m.put("calculated", measure.isCalculated());
        if (measure.isCalculated() && measure.getExpression() != null) {
            m.put("expression", org.eclipse.daanse.olap.common.Util.unparse(measure.getExpression()));
        }
        return m;
    }

    private static Map<String, Object> dimension(org.eclipse.daanse.olap.api.element.Dimension dimension,
            org.eclipse.daanse.olap.api.catalog.CatalogReader reader) {
        Map<String, Object> d = new LinkedHashMap<>();
        d.put("name", dimension.getName());
        d.put("uniqueName", dimension.getUniqueName());
        d.put("caption", dimension.getCaption());
        d.put("description", dimension.getDescription());
        d.put("type", String.valueOf(dimension.getDimensionType()));
        // the hierarchy a name of the dimension alone stands for: its first (as DEFAULT_HIERARCHY)
        reader.getDimensionHierarchies(dimension).stream().findFirst()
                .ifPresent(h -> d.put("defaultHierarchy", h.getUniqueName()));
        List<Object> hierarchies = new ArrayList<>();
        for (org.eclipse.daanse.olap.api.element.Hierarchy h : reader.getDimensionHierarchies(dimension)) {
            Map<String, Object> hm = new LinkedHashMap<>();
            hm.put("name", h.getName());
            hm.put("uniqueName", h.getUniqueName());
            hm.put("caption", h.getCaption());
            hm.put("description", h.getDescription());
            hm.put("defaultMember", h.getDefaultMember() == null ? null : h.getDefaultMember().getUniqueName());
            hm.put("allMember", h.hasAll() && h.getAllMember() != null ? h.getAllMember().getUniqueName() : null);
            List<Object> levels = new ArrayList<>();
            for (org.eclipse.daanse.olap.api.element.Level level : h.getLevels()) {
                List<Member> members = level.isAll() ? List.of() : reader.getLevelMembers(level, true);
                Map<String, Object> lm = new LinkedHashMap<>();
                lm.put("name", level.getName());
                lm.put("uniqueName", level.getUniqueName());
                lm.put("caption", level.getCaption());
                lm.put("description", level.getDescription());
                lm.put("number", level.getDepth());
                String type = timeKind(level.getLevelType());
                if (type != null) {
                    lm.put("type", type);
                }
                // the stored members: a calculated member is no member a level holds
                lm.put("cardinality", level.isAll() ? 1 : (int) members.stream().filter(m -> !m.isCalculated()).count());
                lm.put("isAll", level.isAll());
                List<Object> properties = new ArrayList<>();
                for (var property : level.getProperties()) {
                    Map<String, Object> pm = new LinkedHashMap<>();
                    pm.put("name", property.getName());
                    pm.put("caption", property.getCaption());
                    properties.add(pm);
                }
                lm.put("properties", properties);
                if (!level.isAll()) {
                    lm.put("sampleMembers", sampleMembers(reader, h, level));
                    List<Object> written = new ArrayList<>();
                    for (Member member : members.subList(0, Math.min(MEMBER_LIMIT, members.size()))) {
                        Map<String, Object> mm = new LinkedHashMap<>();
                        mm.put("uniqueName", member.getUniqueName());
                        mm.put("caption", member.getCaption());
                        mm.put("parentUniqueName", member.getParentUniqueName());
                        written.add(mm);
                    }
                    lm.put("members", written);
                    lm.put("membersTruncated", members.size() > MEMBER_LIMIT);
                }
                levels.add(lm);
            }
            hm.put("levels", levels);
            hierarchies.add(hm);
        }
        d.put("hierarchies", hierarchies);
        return d;
    }

    /**
     * The kind of a time level in words -- {@code year}, {@code half-year}, {@code quarter}, {@code month},
     * {@code week}, {@code day}, {@code hour}, {@code minute}, {@code second}, {@code time} for one of no fixed length --
     * and null for a level of no time kind.
     */
    static String timeKind(org.eclipse.daanse.olap.api.element.LevelType type) {
        if (type == null) {
            return null;
        }
        return switch (type) {
        case TIME_YEARS -> "year";
        case TIME_HALF_YEARS -> "half-year";
        case TIME_QUARTERS -> "quarter";
        case TIME_MONTHS -> "month";
        case TIME_WEEKS -> "week";
        case TIME_DAYS -> "day";
        case TIME_HOURS -> "hour";
        case TIME_MINUTES -> "minute";
        case TIME_SECONDS -> "second";
        case TIME_UNDEFINED -> "time";
        default -> null;
        };
    }

    /**
     * The first two members of a level in level order, as unique names: the one a descent from the first root through
     * each first child reaches, and the member after it. Read without loading the level, so it costs the same on a
     * level of millions; hidden and calculated members are passed over.
     */
    static List<String> sampleMembers(org.eclipse.daanse.olap.api.catalog.CatalogReader reader,
            org.eclipse.daanse.olap.api.element.Hierarchy hierarchy, org.eclipse.daanse.olap.api.element.Level level) {
        Member first = shown(reader.getHierarchyRootMembers(hierarchy));
        while (first != null && first.getLevel().getDepth() < level.getDepth()) {
            first = shown(reader.getMemberChildren(first));
        }
        if (first == null || !first.getLevel().equals(level)) {
            return List.of();
        }
        List<String> samples = new ArrayList<>();
        samples.add(first.getUniqueName());
        Member next = reader.getLeadMember(first, 1);
        while (next != null && !next.isNull() && (next.isCalculated() || next.isHidden())) {
            next = reader.getLeadMember(next, 1);
        }
        if (next != null && !next.isNull() && next.getLevel().equals(level)) {
            samples.add(next.getUniqueName());
        }
        return samples;
    }

    private static Member shown(List<Member> members) {
        return members.stream().filter(m -> !m.isCalculated() && !m.isHidden()).findFirst().orElse(null);
    }

    static void answered(String art, Ask ask, List<String> roles, String locale, Result result) {
        Map<String, Object> line = head(art, ask, roles, locale);
        // the functions as the compiled query calls them, not as its text spells them
        List<CalledFunctions.Called> called = CalledFunctions.of(result.getQuery(), ask.mdx());
        line.put("functions", called.stream().map(CalledFunctions.Called::name).toList());
        line.put("groups", called.stream().map(CalledFunctions.Called::group).filter(java.util.Objects::nonNull)
                .distinct().toList());
        line.put("result", result(result));
        write(line);
    }

    static void failed(String art, Ask ask, List<String> roles, String locale, Throwable failure) {
        Map<String, Object> line = head(art, ask, roles, locale);
        line.put("failure", messages(failure));
        write(line);
    }

    private static List<String> messages(Throwable failure) {
        List<String> messages = new ArrayList<>();
        for (Throwable cause = failure; cause != null && messages.size() < 8; cause = cause.getCause()) {
            messages.add(cause.getClass().getSimpleName() + ": " + cause.getMessage());
        }
        return messages;
    }

    /** The user and the custom text a question on this thread is asked as ({@link #asking}); {@code null} for none. */
    private static final ThreadLocal<String[]> ASKED_AS = new ThreadLocal<>();

    /**
     * Runs {@code work}, the questions it asks written as asked by {@code user} with the custom text {@code customData}
     * (either {@code null} for none): the line names them beside the roles, as the answer depends on them.
     */
    public static <T> T asking(String user, String customData, Supplier<T> work) {
        String[] before = ASKED_AS.get();
        ASKED_AS.set(new String[] { user, customData });
        try {
            return work.get();
        } finally {
            if (before == null) {
                ASKED_AS.remove();
            } else {
                ASKED_AS.set(before);
            }
        }
    }

    private static Map<String, Object> head(String art, Ask ask, List<String> roles, String locale) {
        Map<String, Object> line = new LinkedHashMap<>();
        Asker test = caller();
        line.put("record", "query");
        line.put("class", test == null ? null : test.className());
        line.put("method", test == null ? null : test.methodName());
        line.put("art", art);
        if (!roles.isEmpty()) {
            line.put("roles", roles);
        }
        String[] askedAs = ASKED_AS.get();
        if (askedAs != null && askedAs[0] != null) {
            line.put("user", askedAs[0]);
        }
        if (askedAs != null && askedAs[1] != null) {
            line.put("customData", askedAs[1]);
        }
        if (locale != null) {
            line.put("locale", locale);
        }
        line.put("mdx", ask.mdx());
        if (ask.shortQuestion().isPresent()) {
            Map<String, Object> question = new LinkedHashMap<>();
            question.put("short", ask.shortQuestion().get());
            question.put("long", ask.longQuestion().orElse(null));
            ask.typedQuestion().ifPresent(typed -> question.put("typed", typed));
            ask.ambiguous().ifPresent(open -> question.put("ambiguous", open));
            question.put("language", ask.language());
            line.put("question", question);
        } else if (ask.skip().isPresent()) {
            line.put("skip", ask.skip().get());
        } else {
            String reason = noQuestion(test);
            if (reason != null) {
                line.put("skip", reason);
            }
        }
        return line;
    }

    private static final StackWalker WALKER = StackWalker.getInstance(StackWalker.Option.RETAIN_CLASS_REFERENCE);
    private static final Set<String> TEST_ANNOTATIONS = Set.of("org.junit.jupiter.api.Test",
            "org.junit.jupiter.params.ParameterizedTest", "org.junit.jupiter.api.RepeatedTest",
            "org.junit.jupiter.api.TestFactory", "org.junit.jupiter.api.TestTemplate", "org.junit.jupiter.api.BeforeEach",
            "org.junit.jupiter.api.BeforeAll", "org.junit.jupiter.api.AfterEach");

    /**
     * The innermost frame of a test method (or of a set-up method), past the helpers and lambdas it calls; on a thread
     * without one, the test that started the thread, where one did.
     */
    static Asker caller() {
        StackWalker.StackFrame frame = WALKER.walk(frames -> frames.filter(WorldLedger::isTestMethod).findFirst()
                .orElse(null));
        return frame == null ? RUNNING.get()
                : new Asker(frame.getClassName(), frame.getMethodName(), frame.getDeclaringClass());
    }

    /** The reason of a {@link NoQuestion} on the method of {@code test} or on its class, else null. */
    private static String noQuestion(Asker test) {
        if (test == null || test.type() == null) {
            return null;
        }
        for (Method method : test.type().getDeclaredMethods()) {
            if (method.getName().equals(test.methodName()) && method.isAnnotationPresent(NoQuestion.class)) {
                return method.getAnnotation(NoQuestion.class).value();
            }
        }
        for (Class<?> type = test.type(); type != null; type = type.getEnclosingClass()) {
            if (type.isAnnotationPresent(NoQuestion.class)) {
                return type.getAnnotation(NoQuestion.class).value();
            }
        }
        return null;
    }

    private static boolean isTestMethod(StackWalker.StackFrame frame) {
        for (Method method : frame.getDeclaringClass().getDeclaredMethods()) {
            if (method.getName().equals(frame.getMethodName())) {
                for (Annotation annotation : method.getAnnotations()) {
                    if (TEST_ANNOTATIONS.contains(annotation.annotationType().getName())) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    static Map<String, Object> result(Result result) {
        Map<String, Object> answer = new LinkedHashMap<>();
        Axis[] axes = result.getAxes();
        List<Object> axisList = new ArrayList<>();
        int[] sizes = new int[axes.length];
        for (int i = 0; i < axes.length; i++) {
            List<Position> positions = axes[i].getPositions();
            sizes[i] = positions.size();
            axisList.add(positions(positions));
        }
        answer.put("axes", axisList);
        Optional.ofNullable(result.getSlicerAxis()).ifPresent(s -> answer.put("slicer", positions(s.getPositions())));
        long count = 1;
        for (int size : sizes) {
            count *= size;
        }
        List<Object> cells = new ArrayList<>();
        if (count <= MAX_CELLS) {
            int[] at = new int[axes.length];
            for (long n = 0; n < count; n++) {
                cells.add(cell(result.getCell(at.clone()), at));
                for (int i = 0; i < at.length; i++) {
                    if (++at[i] < sizes[i]) {
                        break;
                    }
                    at[i] = 0;
                }
            }
            answer.put("cells", cells);
        } else {
            answer.put("cellsLeftOut", count);
        }
        return answer;
    }

    /** The answer of a {@link ResultView} in the form {@link #result(Result)} writes, cell for cell. */
    static Map<String, Object> result(ResultView view) {
        Map<String, Object> answer = new LinkedHashMap<>();
        List<Object> axisList = new ArrayList<>();
        for (var axis : view.axes()) {
            axisList.add(viewPositions(axis.positions()));
        }
        answer.put("axes", axisList);
        if (!view.slicer().positions().isEmpty()) {
            answer.put("slicer", viewPositions(view.slicer().positions()));
        }
        if (view.cells().size() <= MAX_CELLS) {
            List<Object> cells = new ArrayList<>();
            for (CellView cell : view.cells()) {
                Map<String, Object> c = new LinkedHashMap<>();
                c.put("at", cell.coord().positions());
                if (cell.isError()) {
                    c.put("error", cell.value() instanceof Throwable failed ? String.valueOf(failed.getMessage())
                            : cell.formattedValue());
                } else {
                    c.put("value", cell.value());
                    c.put("formatted", cell.formattedValue());
                }
                cells.add(c);
            }
            answer.put("cells", cells);
        } else {
            answer.put("cellsLeftOut", view.cells().size());
        }
        return answer;
    }

    private static List<Object> viewPositions(List<PositionView> positions) {
        List<Object> list = new ArrayList<>();
        for (PositionView position : positions) {
            List<Object> tuple = new ArrayList<>();
            for (MemberView member : position.members()) {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("uniqueName", member.uniqueName());
                m.put("name", member.name());
                m.put("caption", member.caption());
                tuple.add(m);
            }
            list.add(tuple);
        }
        return list;
    }

    private static List<Object> positions(List<Position> positions) {
        List<Object> list = new ArrayList<>();
        for (Position position : positions) {
            List<Object> tuple = new ArrayList<>();
            for (Member member : position) {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("uniqueName", member.getUniqueName());
                m.put("name", member.getName());
                m.put("caption", member.getCaption());
                tuple.add(m);
            }
            list.add(tuple);
        }
        return list;
    }

    private static Map<String, Object> cell(Cell cell, int[] at) {
        Map<String, Object> c = new LinkedHashMap<>();
        c.put("at", java.util.Arrays.stream(at).boxed().toList());
        if (cell.isError()) {
            Object raw = cell.getValue();
            c.put("error", raw instanceof Throwable failed ? String.valueOf(failed.getMessage())
                    : cell.getFormattedValue());
            return c;
        }
        c.put("value", cell.getValue());
        c.put("formatted", cell.getFormattedValue());
        return c;
    }

    /**
     * Writes the quiz of a question ({@link Quizzes}) as one line, {@code "record":"quiz"}: the test, the art, the roles
     * or locale, the question's statement, and last the quiz -- its long question and every answer with what it gave.
     */
    static void quizLine(String className, String method, String art, List<String> roles, String locale, String mdx,
            Map<String, Object> quiz) {
        Map<String, Object> line = new LinkedHashMap<>();
        line.put("record", "quiz");
        line.put("class", className);
        line.put("method", method);
        line.put("art", art);
        if (!roles.isEmpty()) {
            line.put("roles", roles);
        }
        if (locale != null) {
            line.put("locale", locale);
        }
        line.put("mdx", mdx);
        line.put("quiz", quiz);
        write(line);
    }

    static synchronized void write(Map<String, Object> line) {
        Path file = Path.of(System.getProperty(PROPERTY), "worlds-" + ProcessHandle.current().pid() + ".jsonl");
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, json(line) + "\n", StandardCharsets.UTF_8, StandardOpenOption.CREATE,
                    StandardOpenOption.APPEND);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static String json(Object value) {
        if (value == null) {
            return "null";
        }
        if (value instanceof Boolean) {
            return value.toString();
        }
        if (value instanceof Number number) {
            double d = number.doubleValue();
            return Double.isNaN(d) || Double.isInfinite(d) ? json(number.toString()) : number.toString();
        }
        if (value instanceof Map<?, ?> map) {
            StringBuilder b = new StringBuilder("{");
            for (Map.Entry<?, ?> e : map.entrySet()) {
                if (b.length() > 1) {
                    b.append(',');
                }
                b.append(json(String.valueOf(e.getKey()))).append(':').append(json(e.getValue()));
            }
            return b.append('}').toString();
        }
        if (value instanceof Collection<?> list) {
            StringBuilder b = new StringBuilder("[");
            for (Object o : list) {
                if (b.length() > 1) {
                    b.append(',');
                }
                b.append(json(o));
            }
            return b.append(']').toString();
        }
        StringBuilder b = new StringBuilder("\"");
        for (char c : value.toString().toCharArray()) {
            switch (c) {
            case '"' -> b.append("\\\"");
            case '\\' -> b.append("\\\\");
            case '\n' -> b.append("\\n");
            case '\r' -> b.append("\\r");
            case '\t' -> b.append("\\t");
            default -> b.append(c < 0x20 ? String.format("\\u%04x", (int) c) : String.valueOf(c));
            }
        }
        return b.append('"').toString();
    }
}
