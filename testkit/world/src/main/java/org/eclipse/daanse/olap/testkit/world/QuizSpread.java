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
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.MatchResult;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * How the quizzes of all worlds spread over the error kinds, read from the worlds' sources: a model trained on the
 * pairs of right and wrong answers learns a kind that has too many of them as a rule, and the feature that tells the
 * chosen answer from the rejected one as a habit -- where every wrong answer of a kind lacks a filter, it learns to
 * filter always. The rule goes by the {@link ErrorKind.Sense} of a kind:
 * <ul>
 * <li>no kind above a share of all pairs, each kind in enough worlds; one world stands for its catalog;</li>
 * <li>a {@link ErrorKind.Sense#DIRECTED} kind has counter questions, where its construct is right and a wrong answer
 * does the opposite: a third of its pairs from {@value #DIRECTED_FULL} pairs on, at least {@value #DIRECTED_FEW}
 * below;</li>
 * <li>a {@link ErrorKind.Sense#TWO_WAY} kind needs no counters, but each wrong answer names its way
 * ({@link Ask#toward}) and no way holds more than two thirds of the kind's answers;</li>
 * <li>a kind of {@link ErrorKind.Sense#NONE} needs neither.</li>
 * </ul>
 */
public final class QuizSpread {

    /** {@code -Ddaanse.quiz.spread}: {@link #REPORT} or {@link #ENFORCE}. */
    public static final String MODE = "daanse.quiz.spread";
    /** Prints what breaks the rule. */
    public static final String REPORT = "report";
    /** Fails on what breaks the rule. */
    public static final String ENFORCE = "enforce";

    private static final Pattern ANSWER = Pattern.compile("\\.(wrong|acceptable)\\(\\s*ErrorKind\\.([A-Z_]+)");
    private static final Pattern COUNTER = Pattern.compile("\\.counter\\(\\s*ErrorKind\\.([A-Z_]+)\\)");
    private static final Pattern TOWARD = Pattern.compile("\\.toward\\(\\s*\"([a-z-]+)\"\\s*\\)");

    /** From this many pairs on a directed kind needs a third of them as counter questions. */
    public static final int DIRECTED_FULL = 20;
    /** The counter questions a directed kind with fewer pairs needs. */
    public static final int DIRECTED_FEW = 3;

    private QuizSpread() {
    }

    /**
     * An answer or a counter a world's source declares.
     *
     * @param world   the world's class
     * @param area    the package of the world's class
     * @param kind    the error kind
     * @param correct   {@code FALSE} or {@code ACCEPTABLE} for an answer, {@code TRUE} for a counter
     * @param counter   whether it is a counter
     * @param direction the way the answer's mistake goes ({@link Ask#toward}), null where it names none
     */
    public record Declared(String world, String area, ErrorKind kind, Quiz.Correct correct, boolean counter,
            String direction) {
    }

    /**
     * An error kind over all worlds.
     *
     * @param pairs      the wrong and acceptable answers of the kind
     * @param counters   the right answers that counter it
     * @param worlds     the worlds that have either
     * @param directions the answers per way they name, in the order of the kind's ways; {@code "-"} for those that
     *                   name none
     */
    public record Kind(ErrorKind kind, int pairs, int counters, int worlds, Map<String, Integer> directions) {
    }

    /** The answers and counters every world under {@code sources} declares ({@code *Test.java}). */
    public static List<Declared> scan(Path sources) throws IOException {
        List<Declared> declared = new ArrayList<>();
        try (Stream<Path> walk = Files.walk(sources)) {
            for (Path file : walk.filter(p -> p.toString().endsWith("Test.java")).sorted().toList()) {
                String src = Files.readString(file, StandardCharsets.UTF_8);
                String world = sources.relativize(file).toString().replace(".java", "").replace('/', '.')
                        .replace('\\', '.');
                String area = world.contains(".") ? world.substring(0, world.lastIndexOf('.')) : "";
                List<MatchResult> answers = ANSWER.matcher(src).results().toList();
                for (int i = 0; i < answers.size(); i++) {
                    MatchResult answer = answers.get(i);
                    // the way an answer names stands after its call, before the next answer
                    Matcher toward = TOWARD.matcher(src).region(answer.end(),
                            i + 1 < answers.size() ? answers.get(i + 1).start() : src.length());
                    declared.add(new Declared(world, area, ErrorKind.valueOf(answer.group(2)),
                            "wrong".equals(answer.group(1)) ? Quiz.Correct.FALSE : Quiz.Correct.ACCEPTABLE, false,
                            toward.find() ? toward.group(1) : null));
                }
                Matcher counter = COUNTER.matcher(src);
                while (counter.find()) {
                    declared.add(new Declared(world, area, ErrorKind.valueOf(counter.group(1)), Quiz.Correct.TRUE,
                            true, null));
                }
            }
        }
        return declared;
    }

    /** The kinds that are declared, in the order of the list of kinds. */
    public static List<Kind> kinds(List<Declared> declared) {
        Map<ErrorKind, int[]> counts = new EnumMap<>(ErrorKind.class);
        Map<ErrorKind, Set<String>> worlds = new EnumMap<>(ErrorKind.class);
        Map<ErrorKind, Map<String, Integer>> ways = new EnumMap<>(ErrorKind.class);
        for (Declared d : declared) {
            counts.computeIfAbsent(d.kind(), k -> new int[2])[d.counter() ? 1 : 0]++;
            worlds.computeIfAbsent(d.kind(), k -> new HashSet<>()).add(d.world());
            if (!d.counter() && d.kind().sense() == ErrorKind.Sense.TWO_WAY) {
                ways.computeIfAbsent(d.kind(), QuizSpread::noWays).merge(d.direction() == null ? UNSAID
                        : d.direction(), 1, Integer::sum);
            }
        }
        List<Kind> kinds = new ArrayList<>();
        counts.forEach((kind, c) -> kinds.add(new Kind(kind, c[0], c[1], worlds.get(kind).size(),
                Map.copyOf(ways.getOrDefault(kind, Map.of())))));
        return kinds;
    }

    /** The ways of a two-way kind, each at nought, in the kind's order, then the answers that name none. */
    private static Map<String, Integer> noWays(ErrorKind kind) {
        Map<String, Integer> ways = new LinkedHashMap<>();
        kind.directions().forEach(way -> ways.put(way, 0));
        ways.put(UNSAID, 0);
        return ways;
    }

    private static final String UNSAID = "-";

    /**
     * What breaks the rule: a kind above {@code maxShare} of all pairs; a directed kind with too few counter questions
     * (a third of its pairs from {@link #DIRECTED_FULL} pairs on, {@link #DIRECTED_FEW} below); a two-way kind with
     * answers that name no way, or with one way above two thirds of its answers; a kind in fewer than
     * {@code minWorlds} worlds. A kind with counters only is judged by its worlds alone.
     */
    public static List<String> violations(List<Kind> kinds, double maxShare, int minWorlds) {
        int all = kinds.stream().mapToInt(Kind::pairs).sum();
        List<String> violations = new ArrayList<>();
        for (Kind k : kinds) {
            String kind = k.kind().spoken();
            if (all > 0 && (double) k.pairs() / all > maxShare) {
                violations.add(kind + ": " + k.pairs() + " of " + all + " pairs (" + percent((double) k.pairs() / all)
                        + "), more than " + percent(maxShare));
            }
            if (k.kind().sense() == ErrorKind.Sense.DIRECTED && k.pairs() > 0) {
                int needed = k.pairs() >= DIRECTED_FULL ? (k.pairs() + 2) / 3 : DIRECTED_FEW;
                if (k.counters() < needed) {
                    violations.add(kind + ": " + k.counters() + " counter questions to " + k.pairs() + " pairs, fewer"
                            + " than " + needed + (k.pairs() >= DIRECTED_FULL ? " (a third)" : " (a handful)"));
                }
            }
            if (k.kind().sense() == ErrorKind.Sense.TWO_WAY && k.pairs() > 0) {
                int unsaid = k.directions().getOrDefault(UNSAID, 0);
                if (unsaid > 0) {
                    violations.add(kind + ": " + unsaid + " of " + k.pairs() + " answers name no direction");
                }
                for (Map.Entry<String, Integer> way : k.directions().entrySet()) {
                    if (!UNSAID.equals(way.getKey()) && 3 * way.getValue() > 2 * k.pairs()) {
                        violations.add(kind + ": " + way.getValue() + " of " + k.pairs() + " answers go "
                                + way.getKey() + ", more than two thirds");
                    }
                }
            }
            if (k.worlds() < minWorlds) {
                violations.add(kind + ": in " + k.worlds() + " worlds, fewer than " + minWorlds);
            }
        }
        return violations;
    }

    /**
     * Judges the violations in a mode: {@link #ENFORCE} fails with all of them in one message, {@link #REPORT} lets them
     * pass; another mode is refused.
     */
    public static void judge(List<String> violations, String mode) {
        if (!REPORT.equals(mode) && !ENFORCE.equals(mode)) {
            throw new IllegalArgumentException("the spread of the quizzes is judged in mode " + REPORT + " or "
                    + ENFORCE + ", not " + mode);
        }
        if (ENFORCE.equals(mode) && !violations.isEmpty()) {
            throw new AssertionError("the quizzes break the spread of their error kinds:\n"
                    + String.join("\n", violations));
        }
    }

    /**
     * The kinds as a table to print: kind, sense, pairs, share of all pairs, counters, worlds, and the answers per way
     * of a two-way kind.
     */
    public static String table(List<Kind> kinds) {
        int all = kinds.stream().mapToInt(Kind::pairs).sum();
        StringBuilder table = new StringBuilder(String.format(Locale.ROOT, "%-28s %-8s %6s %7s %9s %7s  %s%n", "kind",
                "sense", "pairs", "share", "counters", "worlds", "directions"));
        for (Kind k : kinds) {
            String ways = k.directions().isEmpty() ? "" : k.directions().entrySet().stream()
                    .filter(e -> !UNSAID.equals(e.getKey()) || e.getValue() > 0).sorted(Map.Entry.comparingByKey(Comparator.comparingInt(way -> order(k.kind(), way))))
                    .map(e -> e.getKey() + " " + e.getValue()).collect(Collectors.joining(", "));
            table.append(String.format(Locale.ROOT, "%-28s %-8s %6d %7s %9d %7d  %s%n", k.kind().spoken(),
                    k.kind().sense().name().toLowerCase(Locale.ROOT).replace('_', '-'), k.pairs(),
                    all == 0 ? "-" : percent((double) k.pairs() / all), k.counters(), k.worlds(), ways));
        }
        return table.append(String.format(Locale.ROOT, "%-28s %6d%n", "all", all)).toString();
    }

    /** The place of a way among the kind's ways, the answers that name none last. */
    private static int order(ErrorKind kind, String way) {
        int at = kind.directions().indexOf(way);
        return at < 0 ? kind.directions().size() : at;
    }

    private static String percent(double share) {
        return String.format(Locale.ROOT, "%.0f %%", share * 100);
    }
}
