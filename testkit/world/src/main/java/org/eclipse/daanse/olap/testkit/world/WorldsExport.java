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
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * The worlds as data: joins the sources of the world classes with a {@link WorldLedger} of a run over them into one JSON
 * line per world class -- its package, the rule in its Javadoc and its name as words, the targets it proves
 * ({@code @Ziel}), the CSV rows it loads, the catalogs it was opened on ({@code daanse.olap-context/1}), and per test
 * method its Javadoc, its name as words, whether it asks both arts, which of the catalogs it ran on, and its
 * statements: each with the MDX as written (without its question head), its question ({@link Ask}: {@code short},
 * {@code long}) or the reason it has none ({@code skip}), and every run with its answer per art. A test whose questions
 * have a quiz ({@link Ask#wrong}) carries it in {@code quiz}: per question its query ({@code Class#method}, a second
 * question of the method {@code Class#method 2}), its use, the long question and every answer with what it gave; the
 * tags count each error kind's answers, counters, catalogs and failing answers ({@code "facet":"error"}). A world of
 * the topic {@code held-out} is left out of the lines and of every count ({@link HeldOutWorlds}); with
 * {@code -Ddaanse.worldledger.heldout=only} the export holds those worlds alone and writes their tags to
 * {@code heldout-tags.jsonl}. The order is one of the content, not of the run: the worlds by their sources, the tests
 * as the source declares them, per test its statements and runs art by art (roles, locale) in the order each asked
 * them, the catalogs by the tests that opened them; a question carries the language it is written in. A class
 * that opened no catalog, asked no statement and stands in no area of the tables is a check over the worlds, not a
 * world, and gets no line; a world of an area whose catalog was refused keeps its line.
 *
 * <pre>
 * java -cp &lt;test kit class path&gt; org.eclipse.daanse.olap.testkit.world.WorldsExport \
 *     &lt;test sources root&gt; &lt;ledger dir&gt; &lt;out.jsonl&gt;
 * </pre>
 */
public final class WorldsExport {

    private static final Pattern ZIEL = Pattern.compile("@Ziel\\(\\s*\\{?([^)]*?)\\}?\\s*\\)");
    private static final Pattern CSV = Pattern.compile("\\.csv\\(\"([^\"]+)\",\\s*([A-Z_][A-Z0-9_]*)\\)");
    private static final Pattern CONSTANT = Pattern
            .compile("static final String ([A-Z_][A-Z0-9_]*) = \"\"\"\\R(.*?)\"\"\";", Pattern.DOTALL);
    private static final Pattern METHOD = Pattern.compile(
            "(/\\*\\*(?:(?!\\*/).)*\\*/\\s*)?((?:@\\w+(?:\\([^)]*\\))?\\s*)*)\\s*(?:public |protected |private |static )*void (\\w+)\\(",
            Pattern.DOTALL);

    /** A JSON text written as it is. */
    private record Raw(String json) {
    }

    /** What the ledger holds for one class: its runs and MDX by method, its distinct catalogs, each method's catalog. */
    private static final class Asked {
        final Map<String, List<Raw>> runs = new LinkedHashMap<>();
        final Map<String, Set<String>> mdx = new LinkedHashMap<>();
        /** method -> statement as written -> its question ({@code short}, {@code long}) or {@code skip}. */
        final Map<String, Map<String, Map<String, Object>>> statements = new LinkedHashMap<>();
        /** method -> statement -> its runs. */
        final Map<String, Map<String, List<Raw>>> runsOf = new LinkedHashMap<>();
        /** method -> the catalogs it was opened on. */
        final Map<String, Set<String>> catalogsOf = new LinkedHashMap<>();
        /** The distinct catalogs in the order of the methods that opened them ({@link #catalogsInTheOrderOf}). */
        final List<String> catalogs = new ArrayList<>();
        final Map<String, Integer> catalogOf = new LinkedHashMap<>();

        /**
         * Numbers the catalogs by the methods that opened them, in the order the source declares the methods; a method
         * the source does not declare comes after them, by name. The catalogs of one method come in the order of their
         * text: the invocations of a parameterized test run side by side, so the order they closed in is the run's,
         * not the world's.
         */
        void catalogsInTheOrderOf(List<String> declared) {
            List<String> methods = new ArrayList<>(declared);
            catalogsOf.keySet().stream().filter(m -> !declared.contains(m)).sorted().forEach(methods::add);
            for (String method : methods) {
                for (String context : catalogsOf.getOrDefault(method, Set.of()).stream().sorted().toList()) {
                    int index = catalogs.indexOf(context);
                    if (index < 0) {
                        catalogs.add(context);
                        index = catalogs.size() - 1;
                    }
                    catalogOf.putIfAbsent(method, index);
                }
            }
        }
        /** method -> statement -> art -> the quiz of the question as its ledger line holds it. */
        final Map<String, Map<String, Map<String, String>>> quizzes = new LinkedHashMap<>();
    }

    private WorldsExport() {
    }

    public static void main(String[] args) throws IOException {
        if (args.length != 3 && args.length != 4) {
            System.err.println("WorldsExport <test sources root> <ledger dir> <out.jsonl> [<model files dir>]");
            System.exit(2);
        }
        int[] counts = write(Path.of(args[0]), Path.of(args[1]), Path.of(args[2]),
                args.length == 4 ? Path.of(args[3]) : null);
        System.out.println(counts[0] + " worlds, " + counts[1] + " tests with MDX, " + counts[2] + " runs -> " + args[2]);
    }

    /** Writes the export; answers the number of worlds, of tests that asked MDX and of runs. */
    public static int[] write(Path sources, Path ledger, Path out) throws IOException {
        return write(sources, ledger, out, null);
    }

    /**
     * Writes the export, each world with the model files it was opened from where a folder of them is given
     * ({@code models.tsv} there: world, test, catalog, file): {@code models} for the world, {@code model} for a test
     * (the first file {@code models.tsv} lists for it, {@code models} too where it opened several).
     */
    public static int[] write(Path sources, Path ledger, Path out, Path models) throws IOException {
        Map<String, Map<String, List<String>>> modelFiles = modelFiles(models);
        // the worlds' own tables of topics, beside their sources (src/test/resources/world-tags); absent elsewhere
        Path tags = sources.toAbsolutePath().getParent().resolve("resources/world-tags");
        Map<String, String> topics = table(tags.resolve("topics.tsv"));
        Map<String, String> areas = table(tags.resolve("areas.tsv"));
        Map<String, Map<String, Integer>> counted = new LinkedHashMap<>();
        boolean heldOutOnly = HeldOutWorlds.only();
        Map<String, Asked> asked = read(ledger);
        List<String> lines = new ArrayList<>();
        int tests = 0;
        int runs = 0;
        int withQuestion = 0;
        int unmarked = 0;
        Map<String, Integer> skipped = new TreeMap<>();
        // per error kind over the questions to train on: answers of the kind, right answers that counter it, catalogs
        Map<String, int[]> errors = new TreeMap<>();
        Map<String, Set<String>> errorCatalogs = new LinkedHashMap<>();
        int quizzed = 0;
        int disagree = 0;
        try (Stream<Path> walk = Files.walk(sources)) {
            for (Path file : walk.filter(p -> p.toString().endsWith("Test.java")).sorted().toList()) {
                String src = Files.readString(file, StandardCharsets.UTF_8);
                String className = sources.relativize(file).toString().replace(".java", "").replace('/', '.')
                        .replace('\\', '.');
                String pack = className.substring(0, Math.max(0, className.lastIndexOf('.')));
                String topic = topicOf(pack, areas);
                if (HeldOutWorlds.heldOut(topic) != heldOutOnly) {
                    continue;
                }
                Asked of = asked.getOrDefault(className, new Asked());
                int classAt = src.indexOf("\nclass ") >= 0 ? src.indexOf("\nclass ") : src.indexOf("class ");
                of.catalogsInTheOrderOf(declared(src.substring(Math.max(classAt, 0))));
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("record", "world");
                m.put("class", className);
                m.put("package", pack);
                if (topic != null) {
                    boolean asks = of.statements.values().stream().flatMap(st -> st.values().stream())
                            .anyMatch(st -> st.containsKey("question"));
                    String use = topic.equals("engine") || topic.startsWith("engine/") ? "engine"
                            : asks ? "question" : "rule";
                    m.put("topic", topic);
                    m.put("use", use);
                    count(counted, "topic", topic);
                    count(counted, "use", use);
                }
                m.put("rule", HeldOutCatalogs.without(rule(file, src)));
                m.put("words", words(file.getFileName().toString().replace("Test.java", "")));
                m.put("targets", targets(src));
                m.put("tables", tables(src));
                m.put("catalogs", of.catalogs.stream().map(Raw::new).toList());
                Map<String, List<String>> filesOfWorld = modelFiles.getOrDefault(className, Map.of());
                List<String> allFiles = filesOfWorld.values().stream().flatMap(List::stream).distinct().toList();
                if (!allFiles.isEmpty()) {
                    m.put("models", allFiles);
                }
                List<Map<String, Object>> methods = new ArrayList<>();
                Matcher method = METHOD.matcher(src.substring(Math.max(classAt, 0)));
                while (method.find()) {
                    String annotations = method.group(2) == null ? "" : method.group(2);
                    if (!annotations.contains("@Test") && !annotations.contains("@ParameterizedTest")) {
                        continue;
                    }
                    String name = method.group(3);
                    Map<String, Object> t = new LinkedHashMap<>();
                    t.put("method", name);
                    t.put("doc", HeldOutCatalogs.without(javadoc(method.group(1))));
                    t.put("words", words(name));
                    t.put("bothArts", annotations.contains("@EnumSource(Art.class)"));
                    List<String> mdx = new ArrayList<>(of.mdx.getOrDefault(name, Set.of()));
                    t.put("mdx", mdx);
                    List<Raw> answered = of.runs.getOrDefault(name, List.of());
                    List<Map<String, Object>> statements = new ArrayList<>();
                    for (String text : mdx) {
                        Map<String, Object> statement = new LinkedHashMap<>();
                        statement.put("mdx", text);
                        statement.put("nesting", Ask.nesting(text));
                        Map<String, Object> marked = of.statements.getOrDefault(name, Map.of()).getOrDefault(text,
                                Map.of());
                        statement.putAll(marked);
                        if (marked.isEmpty()) {
                            unmarked++;
                        } else if (marked.containsKey("question")) {
                            withQuestion++;
                        } else {
                            skipped.merge(String.valueOf(marked.get("skip")), 1, Integer::sum);
                        }
                        statement.put("runs", of.runsOf.getOrDefault(name, Map.of()).getOrDefault(text, List.of()));
                        if (marked.containsKey("question")) {
                            count(counted, "nesting", String.valueOf(statement.get("nesting")));
                            if (marked.get("functions") instanceof List<?> functions) {
                                functions.forEach(f -> count(counted, "function", String.valueOf(f)));
                            }
                            if (marked.get("groups") instanceof List<?> groups) {
                                groups.forEach(g -> count(counted, "group", String.valueOf(g)));
                            }
                        }
                        statements.add(statement);
                    }
                    t.put("statements", statements);
                    List<Raw> quiz = new ArrayList<>();
                    int n = 0;
                    for (Map<String, Object> statement : statements) {
                        if (!statement.containsKey("question")) {
                            continue;
                        }
                        n++;
                        Map<String, String> arts = of.quizzes.getOrDefault(name, Map.of())
                                .getOrDefault(String.valueOf(statement.get("mdx")), Map.of());
                        if (arts.isEmpty()) {
                            continue;
                        }
                        // the name the model file gives the statement's query: the method, then "method 2", ...
                        String query = className + "#" + name + (n == 1 ? "" : " " + n);
                        String use = m.get("use") == null ? "question" : String.valueOf(m.get("use"));
                        String raw = arts.getOrDefault("PROVIDER", arts.values().iterator().next());
                        quiz.add(new Raw("{\"query\":" + json(query) + ",\"use\":" + json(use) + ","
                                + raw.substring(1)));
                        if (arts.values().stream().map(r -> stringFields(r, "result")).distinct().count() > 1) {
                            disagree++;
                        }
                        if ("question".equals(use)) {
                            quizzed++;
                            Integer index = of.catalogOf.get(name);
                            String catalog = index == null ? className : of.catalogs.get(index);
                            for (String kind : stringFields(raw, "error")) {
                                errors.computeIfAbsent(kind, k -> new int[3])[0]++;
                                errorCatalogs.computeIfAbsent(kind, k -> new LinkedHashSet<>()).add(catalog);
                            }
                            for (String kind : counters(raw)) {
                                errors.computeIfAbsent(kind, k -> new int[3])[1]++;
                            }
                            for (String kind : failingErrors(raw)) {
                                errors.computeIfAbsent(kind, k -> new int[3])[2]++;
                            }
                        }
                    }
                    if (!quiz.isEmpty()) {
                        t.put("quiz", quiz);
                    }
                    t.put("catalog", of.catalogOf.get(name));
                    List<String> filesOfTest = filesOfWorld.getOrDefault(name, List.of());
                    if (!filesOfTest.isEmpty()) {
                        t.put("model", filesOfTest.get(0));
                        if (filesOfTest.size() > 1) {
                            t.put("models", filesOfTest);
                        }
                    }
                    tests += mdx.isEmpty() ? 0 : 1;
                    runs += answered.size();
                    methods.add(t);
                }
                m.put("tests", methods);
                if (topic == null && of.catalogs.isEmpty() && allFiles.isEmpty()
                        && of.mdx.values().stream().allMatch(Set::isEmpty)) {
                    // a check over the worlds: it opens no catalog and asks nothing
                    continue;
                }
                lines.add(json(m));
            }
        }
        Files.createDirectories(out.toAbsolutePath().getParent());
        Files.write(out, lines, StandardCharsets.UTF_8);
        topics.keySet().removeIf(topic -> HeldOutWorlds.heldOut(topic) != heldOutOnly);
        if (!topics.isEmpty()) {
            List<String> tagLines = tagLines(topics, counted);
            errors.forEach((kind, count) -> {
                Map<String, Object> line = new LinkedHashMap<>();
                line.put("facet", "error");
                line.put("value", kind);
                line.put("pairs", count[0]);
                line.put("counters", count[1]);
                line.put("catalogs", errorCatalogs.getOrDefault(kind, Set.of()).size());
                line.put("fails", count[2]);
                tagLines.add(json(line));
            });
            // the tags of the held-out worlds never take the place of the tags to train with
            Files.write(out.resolveSibling(heldOutOnly ? "heldout-tags.jsonl" : "tags.jsonl"), tagLines,
                    StandardCharsets.UTF_8);
        }
        System.out.println("quiz: " + quizzed + " questions, "
                + errors.values().stream().mapToInt(c -> c[0]).sum() + " pairs, "
                + errors.values().stream().filter(c -> c[0] > 0).count() + " kinds; arts disagree: " + disagree);
        int skips = skipped.values().stream().mapToInt(Integer::intValue).sum();
        System.out.println("statements: " + (withQuestion + skips + unmarked) + ", with a question " + withQuestion
                + ", skipped " + skips + " " + skipped + ", without either " + unmarked);
        return new int[] { lines.size(), tests, runs, withQuestion, skips, unmarked };
    }

    private static Map<String, Asked> read(Path dir) throws IOException {
        Map<String, Asked> asked = new LinkedHashMap<>();
        List<String> lines = new ArrayList<>();
        try (Stream<Path> files = Files.list(dir)) {
            for (Path f : files.filter(p -> p.getFileName().toString().startsWith("worlds-")).sorted().toList()) {
                lines.addAll(Files.readAllLines(f, StandardCharsets.UTF_8));
            }
        }
        // read asker by asker, each in the order it asked (the sort is stable): the first statement, run and catalog
        // of a test are the same in every run of it, whichever art ran first
        List<String> byAsker = lines.stream().map(line -> Map.entry(asker(line), line))
                .sorted(Map.Entry.comparingByKey()).map(Map.Entry::getValue).toList();
        for (String line : byAsker) {
            String record = stringField(line, "record");
            String className = stringField(line, "class");
            String method = stringField(line, "method");
            if (className == null || method == null) {
                continue;
            }
            Asked of = asked.computeIfAbsent(className, k -> new Asked());
            if ("quiz".equals(record)) {
                int at = line.indexOf(",\"quiz\":{");
                String mdx = stringField(line, "mdx");
                String art = stringField(line, "art");
                if (at >= 0 && mdx != null) {
                    of.quizzes.computeIfAbsent(method, k -> new LinkedHashMap<>())
                            .computeIfAbsent(mdx, k -> new LinkedHashMap<>())
                            .putIfAbsent(String.valueOf(art), line.substring(at + ",\"quiz\":".length(),
                                    line.length() - 1));
                }
                continue;
            }
            if ("catalog".equals(record)) {
                int at = line.indexOf("\"context\":");
                if (at < 0) {
                    continue;
                }
                String context = line.substring(at + "\"context\":".length(), line.length() - 1);
                of.catalogsOf.computeIfAbsent(method, k -> new LinkedHashSet<>()).add(context);
                continue;
            }
            of.runs.computeIfAbsent(method, k -> new ArrayList<>()).add(new Raw(line));
            String mdx = stringField(line, "mdx");
            if (mdx != null) {
                of.mdx.computeIfAbsent(method, k -> new LinkedHashSet<>()).add(mdx);
                of.runsOf.computeIfAbsent(method, k -> new LinkedHashMap<>())
                        .computeIfAbsent(mdx, k -> new ArrayList<>()).add(new Raw(line));
                Map<String, Object> statement = of.statements.computeIfAbsent(method, k -> new LinkedHashMap<>())
                        .computeIfAbsent(mdx, k -> new LinkedHashMap<>());
                if (statement.isEmpty()) {
                    String shortQuestion = stringField(line, "short");
                    String longQuestion = stringField(line, "long");
                    String typedQuestion = stringField(line, "typed");
                    String skip = stringField(line, "skip");
                    if (shortQuestion != null || longQuestion != null) {
                        Map<String, Object> question = new LinkedHashMap<>();
                        question.put("short", shortQuestion);
                        question.put("long", longQuestion);
                        if (typedQuestion != null) {
                            question.put("typed", typedQuestion);
                        }
                        String ambiguous = stringField(line, "ambiguous");
                        if (ambiguous != null) {
                            question.put("ambiguous", ambiguous);
                        }
                        // the language the question is written in; a question that names none is English (Ask)
                        int questionAt = line.indexOf("\"question\":{");
                        String language = questionAt < 0 ? null
                                : stringField(line.substring(questionAt), "language");
                        question.put("language", language == null ? "en" : language);
                        statement.put("question", question);
                    } else if (skip != null) {
                        statement.put("skip", skip);
                    }
                    String kind = stringField(line, "kind");
                    if (kind != null) {
                        statement.put("kind", kind);
                    }
                    List<String> functions = listField(line, "functions");
                    if (functions != null) {
                        statement.put("functions", functions);
                        statement.put("groups", listField(line, "groups"));
                    }
                }
            }
        }
        return asked;
    }

    /** The names of the methods a class's source declares, tests and set-ups alike, in the order they stand. */
    private static List<String> declared(String src) {
        List<String> names = new ArrayList<>();
        Matcher method = METHOD.matcher(src);
        while (method.find()) {
            names.add(method.group(3));
        }
        return names;
    }

    /**
     * Who asked a line: its art, roles and locale. The lines of one asker stand in the order it asked; the lines of
     * tests that ran side by side interleave as the run went.
     */
    private static String asker(String line) {
        // the head ends where the statement or the catalog begins, both near the start of the line
        int end = line.indexOf(line.startsWith("{\"record\":\"catalog\"") ? ",\"context\":" : ",\"mdx\":");
        String head = end < 0 ? line : line.substring(0, end);
        List<String> roles = listField(head, "roles");
        return String.valueOf(stringField(head, "art")) + '\t' + (roles == null ? "" : String.join(",", roles)) + '\t'
                + String.valueOf(stringField(head, "locale"));
    }

    private static List<String> targets(String src) {
        Set<String> targets = new LinkedHashSet<>();
        Matcher z = ZIEL.matcher(src);
        while (z.find()) {
            for (String t : z.group(1).split(",")) {
                String id = t.strip().replace("\"", "");
                if (!id.isEmpty()) {
                    targets.add(id);
                }
            }
        }
        return new ArrayList<>(targets);
    }

    private static Map<String, String> tables(String src) {
        Map<String, String> constants = new LinkedHashMap<>();
        Matcher c = CONSTANT.matcher(src);
        while (c.find()) {
            constants.put(c.group(1), c.group(2).stripIndent());
        }
        Map<String, String> tables = new LinkedHashMap<>();
        Matcher csv = CSV.matcher(src);
        while (csv.find()) {
            if (constants.containsKey(csv.group(2))) {
                tables.put(csv.group(1), constants.get(csv.group(2)));
            }
        }
        return tables;
    }

    /** {@code everyCityOfEitherGenreCounts} as {@code every city of either genre counts}. */
    static String words(String camel) {
        return camel.replaceAll("([a-z0-9])([A-Z])", "$1 $2").replaceAll("([A-Z]+)([A-Z][a-z])", "$1 $2")
                .toLowerCase(Locale.ROOT);
    }

    /** A class of the sources named in a Javadoc: {@code {@link Name}}, without a member or a package. */
    private static final Pattern LINKED = Pattern.compile("\\{@link\\s+([A-Z][A-Za-z0-9_]*)\\s*\\}");

    /**
     * What a world says of itself: the Javadoc of its class, then the class Javadoc of each class it names there with
     * {@code {@link X}} that stands in the same package and asks nothing itself (no test method) -- the catalog the
     * world asks, described once beside its worlds. Null where the class has no Javadoc.
     *
     * @param file the source of the world's class
     */
    public static String rule(Path file) throws IOException {
        return rule(file, Files.readString(file, StandardCharsets.UTF_8));
    }

    private static String rule(Path file, String src) throws IOException {
        int classAt = src.indexOf("\nclass ") >= 0 ? src.indexOf("\nclass ") : src.indexOf("class ");
        String own = javadoc(lastJavadocBefore(src, classAt));
        if (own == null) {
            return null;
        }
        StringBuilder rule = new StringBuilder(own);
        Set<String> seen = new LinkedHashSet<>();
        Matcher linked = LINKED.matcher(own);
        while (linked.find()) {
            String name = linked.group(1);
            Path other = file.resolveSibling(name + ".java");
            if (!seen.add(name) || other.equals(file) || !Files.isRegularFile(other)) {
                continue;
            }
            String text = Files.readString(other, StandardCharsets.UTF_8);
            if (text.contains("@Test") || text.contains("@ParameterizedTest")) {
                continue;
            }
            String described = javadoc(lastJavadocBefore(text, declaration(text, name)));
            if (described != null) {
                rule.append("\n\n").append(described);
            }
        }
        return rule.toString();
    }

    /** Where a source declares the class {@code name} at its top level, or -1. */
    private static int declaration(String src, String name) {
        Matcher declared = Pattern.compile("(?m)^(?:(?:public|protected|private|abstract|final|static|sealed)\\s+)*"
                + "(?:class|record|interface|enum)\\s+" + Pattern.quote(name) + "\\b").matcher(src);
        return declared.find() ? declared.start() : -1;
    }

    private static String lastJavadocBefore(String src, int end) {
        int start = src.lastIndexOf("/**", Math.max(end, 0));
        if (start < 0) {
            return null;
        }
        int close = src.indexOf("*/", start);
        return close < 0 || close > end ? null : src.substring(start, close + 2);
    }

    /**
     * The Javadoc of the test method {@code method} of the class {@code className} in the sources, without the
     * sentences that name a held-out catalog; null where the source or the comment is not there.
     */
    public static String methodDoc(Path sources, String className, String method) throws IOException {
        String outer = className.contains("$") ? className.substring(0, className.indexOf('$')) : className;
        Path file = sources.resolve(outer.replace('.', '/') + ".java");
        if (!Files.isRegularFile(file)) {
            return null;
        }
        Matcher found = METHOD.matcher(Files.readString(file, StandardCharsets.UTF_8));
        while (found.find()) {
            if (found.group(3).equals(method)) {
                String doc = javadoc(found.group(1));
                return doc == null ? null : HeldOutCatalogs.without(doc);
            }
        }
        return null;
    }

    /** The comment's text without its frame and leading stars; {@code <pre>} blocks kept line by line. */
    private static String javadoc(String comment) {
        if (comment == null || !comment.strip().startsWith("/**")) {
            return null;
        }
        String body = comment.strip();
        body = body.substring(3, body.length() - 2);
        StringBuilder b = new StringBuilder();
        for (String line : body.split("\\R")) {
            b.append(line.replaceFirst("^\\s*\\* ?", "")).append('\n');
        }
        return b.toString().strip().replace("&gt;", ">").replace("&lt;", "<").replace("&amp;", "&");
    }

    /** The first string field {@code name} of a JSON line, unescaped; scanned by hand, a regex overflows on long ones. */
    /**
     * The vocabulary of the tags with how often each value is used: every topic with its parent and sentence and the
     * worlds of exactly that topic; the uses; and, over the statements that ask a question, the nesting depths, the
     * functions and their groups.
     */
    private static List<String> tagLines(Map<String, String> topics, Map<String, Map<String, Integer>> counted) {
        List<String> lines = new ArrayList<>();
        Map<String, Integer> topicCounts = counted.getOrDefault("topic", Map.of());
        topics.forEach((topic, sentence) -> {
            Map<String, Object> line = new LinkedHashMap<>();
            line.put("facet", "topic");
            line.put("value", topic);
            line.put("parent", topic.contains("/") ? topic.substring(0, topic.lastIndexOf('/')) : null);
            line.put("sentence", sentence);
            line.put("worlds", topicCounts.getOrDefault(topic, 0));
            lines.add(json(line));
        });
        for (String facet : List.of("use", "nesting", "group", "function")) {
            counted.getOrDefault(facet, Map.of()).entrySet().stream()
                    .sorted(Map.Entry.<String, Integer>comparingByValue().reversed()
                            .thenComparing(Map.Entry.comparingByKey()))
                    .forEach(e -> {
                        Map<String, Object> line = new LinkedHashMap<>();
                        line.put("facet", facet);
                        line.put("value", e.getKey());
                        line.put(facet.equals("use") ? "worlds" : "statements", e.getValue());
                        lines.add(json(line));
                    });
        }
        return lines;
    }

    private static void count(Map<String, Map<String, Integer>> counted, String facet, String value) {
        counted.computeIfAbsent(facet, f -> new TreeMap<>()).merge(value, 1, Integer::sum);
    }

    /**
     * The topic of a package: the area is the package itself where the table names it (a world outside the small
     * worlds' package), else the longest end of the package the table names.
     */
    private static String topicOf(String pack, Map<String, String> areas) {
        if (areas.containsKey(pack)) {
            return areas.get(pack);
        }
        String best = null;
        for (String area : areas.keySet()) {
            if (pack.endsWith("." + area) && (best == null || area.length() > best.length())) {
                best = area;
            }
        }
        return best == null ? null : areas.get(best);
    }

    /** A table of two columns separated by a tab, without its comments; empty where the file is not there. */
    private static Map<String, String> table(Path file) throws IOException {
        Map<String, String> table = new LinkedHashMap<>();
        if (!Files.exists(file)) {
            return table;
        }
        for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
            if (line.isBlank() || line.startsWith("#")) {
                continue;
            }
            String[] cells = line.split("\t", 2);
            table.put(cells[0], cells.length > 1 ? cells[1] : "");
        }
        return table;
    }

    /** A list of strings in a line, as {@code "name":["a","b"]}; null where the line has none. */
    private static List<String> listField(String line, String name) {
        String key = "\"" + name + "\":[";
        int start = line.indexOf(key);
        if (start < 0) {
            return null;
        }
        List<String> values = new ArrayList<>();
        int i = start + key.length();
        while (i < line.length() && line.charAt(i) != ']') {
            if (line.charAt(i) == '"') {
                int end = i + 1;
                while (end < line.length() && line.charAt(end) != '"') {
                    end += line.charAt(end) == '\\' ? 2 : 1;
                }
                values.add(unescape(line.substring(i + 1, Math.min(end, line.length()))));
                i = end + 1;
            } else {
                i++;
            }
        }
        return values;
    }

    /** Every string field {@code name} of a JSON text, in the order they stand, unescaped. */
    private static List<String> stringFields(String text, String name) {
        String key = "\"" + name + "\":\"";
        List<String> values = new ArrayList<>();
        int start = text.indexOf(key);
        while (start >= 0) {
            int i = start + key.length();
            int end = i;
            while (end < text.length() && text.charAt(end) != '"') {
                end += text.charAt(end) == '\\' ? 2 : 1;
            }
            values.add(unescape(text.substring(i, Math.min(end, text.length()))));
            start = text.indexOf(key, end);
        }
        return values;
    }

    /** The error kinds of a quiz's answers whose result is {@code fails}, in the order they stand. */
    private static List<String> failingErrors(String quiz) {
        List<String> kinds = new ArrayList<>();
        // each answer starts with "correct"; its error stands before its result, its grid after
        for (String answer : quiz.split("\\{\"correct\":")) {
            String error = stringField(answer, "error");
            if (error != null && AnswerText.FAILS.equals(stringField(answer, "result"))) {
                kinds.add(error);
            }
        }
        return kinds;
    }

    /**
     * The kinds the right answers of a quiz counter: the one {@code "counter"} names, and the further ones of the list
     * {@code "counters"} a right answer of several holds.
     */
    private static List<String> counters(String quiz) {
        List<String> kinds = new ArrayList<>(stringFields(quiz, "counter"));
        String key = "\"counters\":[";
        for (int start = quiz.indexOf(key); start >= 0; start = quiz.indexOf(key, start + key.length())) {
            String[] listed = quiz.substring(start + key.length(), quiz.indexOf(']', start)).replace("\"", "")
                    .split(",");
            // the first of the list is the one "counter" names
            kinds.addAll(Arrays.asList(listed).subList(1, listed.length));
        }
        return kinds;
    }

    private static String stringField(String line, String name) {
        String key = "\"" + name + "\":\"";
        int start = line.indexOf(key);
        if (start < 0) {
            return null;
        }
        int i = start + key.length();
        int end = i;
        while (end < line.length() && line.charAt(end) != '"') {
            end += line.charAt(end) == '\\' ? 2 : 1;
        }
        return unescape(line.substring(i, Math.min(end, line.length())));
    }

    private static String unescape(String s) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c != '\\' || i + 1 == s.length()) {
                b.append(c);
                continue;
            }
            char e = s.charAt(++i);
            switch (e) {
            case 'n' -> b.append('\n');
            case 't' -> b.append('\t');
            case 'r' -> b.append('\r');
            case 'u' -> {
                b.append((char) Integer.parseInt(s.substring(i + 1, i + 5), 16));
                i += 4;
            }
            default -> b.append(e);
            }
        }
        return b.toString();
    }

    private static String json(Object value) {
        if (value == null) {
            return "null";
        }
        if (value instanceof Boolean || value instanceof Number) {
            return value.toString();
        }
        if (value instanceof Raw raw) {
            return raw.json();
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

    /** world -> test -> the model files it opened, in the order {@code models.tsv} lists them; empty without a folder. */
    private static Map<String, Map<String, List<String>>> modelFiles(Path models) throws IOException {
        Map<String, Map<String, List<String>>> files = new LinkedHashMap<>();
        if (models == null || !Files.exists(models.resolve("models.tsv"))) {
            return files;
        }
        for (String line : Files.readAllLines(models.resolve("models.tsv"), StandardCharsets.UTF_8)) {
            String[] fields = line.split("\t");
            if (fields.length == 4) {
                List<String> ofTest = files.computeIfAbsent(fields[0], w -> new LinkedHashMap<>())
                        .computeIfAbsent(fields[1], t -> new ArrayList<>());
                if (!ofTest.contains(fields[3])) {
                    ofTest.add(fields[3]);
                }
            }
        }
        return files;
    }
}
