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

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

/**
 * A query of a world with the question it answers: a short form, a long form and the MDX, each its own parameter, each
 * in a variable of its own before the call -- the long form and the MDX as text blocks, the MDX laid out so that its
 * structure shows:
 *
 * <pre>
 * String shortQuestion = "Amount by city";
 * String longQuestion = """
 *         Show the Amount of every city, the cities in the rows,
 *         ordered by the city's name.
 *         """;
 * String mdx = """
 *         SELECT {[Measures].[Amount]} ON COLUMNS,
 *                [Geo].[Geo].[City].Members ON ROWS
 *         FROM [Sales]
 *         """;
 * Result cities = open.execute(shortQuestion, longQuestion, mdx);
 * </pre>
 *
 * <p>A helper of a world that opens and asks takes an {@code Ask}: {@code ask(art, Ask.of(shortQuestion, longQuestion,
 * mdx))}. A third form, {@code typedQuestion}, is how a hurried user would really type the question -- few words, no
 * fixed phrases, perhaps vague ("top 3 cities?"); it stands as a variable between the long form and the MDX
 * ({@code Ask.of(shortQuestion, longQuestion, typedQuestion, mdx)}).
 *
 * <p>The short form is one terse sentence as a business user asks. The long form says everything the statement
 * fixes -- measure, breakdown, filters, order, count, time reference, name (as the statement names it) and formula of
 * a calculated measure, format -- so that someone who knows only the structure of the data and the long form writes
 * this statement or an equal one. Both use captions and everyday words, never words of the query language or
 * bracketed names, add nothing the statement does not have and do not give away the answer.
 *
 * <p>A question may carry a quiz ({@link Quiz}: {@link #wrong}, {@link #acceptable}, {@link #alsoRight}), each
 * answer a statement in a text-block variable of its own above the call, named after what it does, with a sentence
 * that says why:
 *
 * <pre>
 * Result result = open.execute(Ask.of(shortQuestion, longQuestion, typedQuestion, mdx)
 *         .explained("The states are the level between countries and cities.")
 *         .wrong(ErrorKind.WRONG_LEVEL, oneLevelTooHigh, "The countries are one level above the states."));
 * </pre>
 *
 * <p>A question is written in English unless {@link #writtenIn(String)} names another language.
 *
 * <p>A query that asks nothing a user would, or that cannot be understood from the structure alone, is asked with
 * {@link #skip(String, String)}; a whole test or class of such queries has {@link NoQuestion}.
 *
 * @param shortQuestion the question in one terse sentence, absent for a skipped query
 * @param longQuestion  the question with everything the statement fixes, its lines joined by single blanks
 * @param typedQuestion the question as a hurried user would type it, absent where none is written
 * @param skip          why the query asks nothing a user would, absent for a query with a question
 * @param mdx           the query as written
 * @param ambiguous     what the short question leaves open that the statement fixes, absent where it fixes all
 * @param quiz          the wrong and acceptable answers beside this statement, {@link Quiz#NONE} where it has none
 * @param language      the language the question is written in, as its code ({@code en}, {@code de})
 */
public record Ask(Optional<String> shortQuestion, Optional<String> longQuestion, Optional<String> typedQuestion,
        Optional<String> skip, String mdx, Optional<String> ambiguous, Quiz quiz, String language) {

    /** The language of a question that names none. */
    private static final String ENGLISH = "en";

    private static final java.util.regex.Pattern LANGUAGE_CODE = java.util.regex.Pattern.compile("[a-z]{2,3}");

    /** The cube a {@code FROM} reads, a subselect's too; {@code ]]} stands for a bracket in the name. */
    private static final java.util.regex.Pattern FROM_CUBE = java.util.regex.Pattern
            .compile("(?i)FROM\\s*\\[(?:[^\\]]|\\]\\])*\\]");

    private static final List<String> QUERY_WORDS = List.of("crossjoin", "tuple", "tuples", "slicer", "member",
            "members", "axis", "axes", "mdx", "hierarchize");

    /** The query {@code mdx} with its question, short and long; the rules of a question are checked here. */
    public static Ask of(String shortQuestion, String longQuestion, String mdx) {
        return new Ask(Optional.of(checked(shortQuestion, "short")),
                Optional.of(countsNamed(checked(longQuestion, "long"), mdx)), Optional.empty(), Optional.empty(), mdx,
                Optional.empty(), Quiz.NONE, ENGLISH);
    }

    /** The query {@code mdx} with its question, short, long and as a hurried user types it. */
    public static Ask of(String shortQuestion, String longQuestion, String typedQuestion, String mdx) {
        return new Ask(Optional.of(checked(shortQuestion, "short")),
                Optional.of(countsNamed(checked(longQuestion, "long"), mdx)),
                Optional.of(checked(typedQuestion, "typed")), Optional.empty(), mdx, Optional.empty(), Quiz.NONE,
                ENGLISH);
    }

    /**
     * The same question, marked as leaving open a point its statement fixes ("how many: three", "which year: 2024"):
     * the short question stays as a user would ask it, and a reader takes it as no strict test.
     */
    public Ask ambiguous(String openPoint) {
        if (shortQuestion.isEmpty()) {
            throw new IllegalStateException("only a question can leave a point open");
        }
        if (openPoint == null || openPoint.isBlank()) {
            throw new IllegalArgumentException("an open point is named in a few words");
        }
        return new Ask(shortQuestion, longQuestion, typedQuestion, skip, mdx, Optional.of(flat(openPoint)), quiz,
                language);
    }

    /**
     * The same question written in another language than English: {@code language} is its code ({@code de}), the
     * language its short, long and typed forms are in. Only a question has a language.
     */
    public Ask writtenIn(String language) {
        if (shortQuestion.isEmpty()) {
            throw new IllegalStateException("only a question is written in a language");
        }
        if (language == null || !LANGUAGE_CODE.matcher(language).matches()) {
            throw new IllegalArgumentException("a language is named by its code in small letters (en, de); not "
                    + language);
        }
        return new Ask(shortQuestion, longQuestion, typedQuestion, skip, mdx, ambiguous, quiz, language);
    }

    /**
     * The same question with a wrong answer beside its statement: {@code mdx} makes the mistake {@code kind}, and
     * {@code explanation} says in a sentence why it is wrong. The answer runs when the world closes and must give
     * another result than the right one, or fail.
     */
    public Ask wrong(ErrorKind kind, String mdx, String explanation) {
        return answer(Quiz.Correct.FALSE, kind, mdx, explanation);
    }

    /**
     * The same question with an acceptable answer beside its statement: {@code mdx} is not wrong but not what was
     * asked -- it makes the mistake {@code kind} in a way the question leaves open --, and {@code explanation} says
     * why. It may give the same result as the right one; it must not fail.
     */
    public Ask acceptable(ErrorKind kind, String mdx, String explanation) {
        return answer(Quiz.Correct.ACCEPTABLE, kind, mdx, explanation);
    }

    /**
     * The same question with a second right statement beside its statement: {@code mdx} answers the question as well,
     * written otherwise ({@code {m.Parent}} for {@code {Ancestor(m, level)}}), and {@code explanation} says in a
     * sentence why. The statement runs when the world closes and must give what the right one gives.
     */
    public Ask alsoRight(String mdx, String explanation) {
        quizzed("answer");
        return with(quiz.withAnswer(new Quiz.Answer(Quiz.Correct.TRUE, null, given(mdx, "a second right statement"),
                told(explanation, "the explanation of a second right statement"), Optional.empty())));
    }

    /**
     * The same question, its answers told apart by the unique names of the members they give, not by their captions:
     * a question of structure asks which members, and a caption may stand under two parents.
     */
    public Ask byUniqueName() {
        quizzed("telling by unique name");
        return with(quiz.byUniqueNames());
    }

    /**
     * The same question, its last answer named with the way its mistake goes: {@code coarser} or {@code finer} for a
     * level, one of the two {@link ErrorKind#directions()} of a {@link ErrorKind.Sense#TWO_WAY} kind. A kind of one
     * direction or of none takes no way, nor does a right answer.
     */
    public Ask toward(String direction) {
        quizzed("direction");
        if (quiz.answers().isEmpty()) {
            throw new IllegalStateException("a direction belongs to the answer before it; this question has none");
        }
        Quiz.Answer last = quiz.answers().get(quiz.answers().size() - 1);
        if (last.error() == null) {
            throw new IllegalArgumentException("a right answer goes no way; " + direction + " belongs to a mistake");
        }
        if (last.direction().isPresent()) {
            throw new IllegalStateException("an answer names its direction once; it has " + last.direction().get());
        }
        if (!last.error().directions().contains(direction)) {
            throw new IllegalArgumentException("an answer of kind " + last.error().spoken() + " goes "
                    + (last.error().directions().isEmpty() ? "no named way" : String.join(" or ",
                            last.error().directions())) + ", not " + direction);
        }
        return with(quiz.withDirection(direction));
    }

    /**
     * The same question, its statement marked as using the construct that is the mistake {@code kind} elsewhere: a
     * {@code Children} that is right where exactly one level is meant. A question may counter several kinds, each named
     * once.
     */
    public Ask counter(ErrorKind kind) {
        quizzed("counter");
        if (kind == null) {
            throw new IllegalArgumentException("a counter names its error kind");
        }
        if (quiz.counters().contains(kind)) {
            throw new IllegalStateException("a question names each counter once; it has " + kind.spoken());
        }
        return with(quiz.withCounter(kind));
    }

    /** The same question with a sentence that says why its statement is the right answer. */
    public Ask explained(String explanation) {
        quizzed("explanation");
        return with(quiz.withExplanation(told(explanation, "an explanation")));
    }

    /** The same question with a sentence a reader is shown before the answers. */
    public Ask hint(String hint) {
        quizzed("hint");
        return with(quiz.withHint(told(hint, "a hint")));
    }

    private Ask answer(Quiz.Correct correct, ErrorKind kind, String answer, String explanation) {
        quizzed("answer");
        if (kind == null) {
            throw new IllegalArgumentException("an answer names the kind of its mistake");
        }
        String statement = given(answer, "the wrong answer");
        if (kind == ErrorKind.WRONG_CUBE && !cubesLeftOut(statement).equals(cubesLeftOut(mdx))) {
            throw new IllegalArgumentException("a wrong-cube answer changes only the cube in its FROM, and reads"
                    + " another one:\n" + answer);
        }
        String told = told(explanation, "an answer's explanation");
        return with(quiz.withAnswer(new Quiz.Answer(correct, kind, statement, told, Optional.empty())));
    }

    /** An answer's statement: not empty, not the right statement, not an answer given before. */
    private String given(String answer, String what) {
        if (answer == null || answer.isBlank()) {
            throw new IllegalArgumentException("an answer is a statement; this one is empty");
        }
        String written = collapsed(answer);
        if (written.equals(collapsed(mdx))) {
            throw new IllegalArgumentException(what + " is the right statement:\n" + answer);
        }
        for (Quiz.Answer given : quiz.answers()) {
            if (written.equals(collapsed(given.mdx()))) {
                throw new IllegalArgumentException("the answer is given twice:\n" + answer);
            }
        }
        return answer;
    }

    private void quizzed(String what) {
        if (shortQuestion.isEmpty()) {
            throw new IllegalStateException("only a question has a quiz; a query without one takes no " + what);
        }
    }

    /** A text for people: not blank, its lines joined, no held-out catalog named; the query words are allowed. */
    private static String told(String text, String what) {
        if (text == null || text.isBlank()) {
            throw new IllegalArgumentException(what + " is a sentence; this one is empty");
        }
        String flat = flat(text);
        if (HeldOutCatalogs.named(flat)) {
            throw new IllegalArgumentException(what + " names a held-out catalog: " + flat);
        }
        return flat;
    }

    private static String collapsed(String statement) {
        return statement.strip().replaceAll("\\s+", " ");
    }

    /** A statement collapsed as {@link #given} compares it, the cube of every {@code FROM} left out. */
    private static String cubesLeftOut(String statement) {
        return collapsed(FROM_CUBE.matcher(statement).replaceAll("FROM []"));
    }

    private Ask with(Quiz changed) {
        return new Ask(shortQuestion, longQuestion, typedQuestion, skip, mdx, ambiguous, changed, language);
    }

    /** The query {@code mdx}, which asks nothing a user would, for the reason given in a few words. */
    public static Ask skip(String reason, String mdx) {
        if (reason == null || reason.isBlank()) {
            throw new IllegalArgumentException("a skipped query names its reason in a few words");
        }
        return new Ask(Optional.empty(), Optional.empty(), Optional.empty(), Optional.of(flat(reason)), mdx,
                Optional.empty(), Quiz.NONE, ENGLISH);
    }

    /** The query {@code mdx} as it was written before questions: neither question nor reason. */
    public static Ask plain(String mdx) {
        return new Ask(Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), mdx, Optional.empty(),
                Quiz.NONE, ENGLISH);
    }

    /** Whether the query says what it asks or why it asks nothing a user would. */
    public boolean marked() {
        return shortQuestion.isPresent() || skip.isPresent();
    }

    /** How deep the query's function calls sit inside one another; see {@link #nesting(String)}. */
    public int nesting() {
        return nesting(mdx);
    }

    /**
     * How deep the function calls of a query sit inside one another: {@code Sum(Ytd([Time].CurrentMember))} is 2,
     * {@code Count(Descendants(x).Item(0))} is 2 as well, since {@code Item} is called on the result of
     * {@code Descendants}, not inside it. A parenthesis counts as a call where a name stands before it; tuples,
     * sets, the words of the language ({@code AND}, {@code NOT}, {@code AS} ...), bracketed names and text in double
     * quotes do not count.
     */
    public static int nesting(String mdx) {
        java.util.ArrayDeque<Boolean> open = new java.util.ArrayDeque<>();
        int calls = 0;
        int deepest = 0;
        StringBuilder word = new StringBuilder();
        String before = "";
        for (int i = 0; i < mdx.length(); i++) {
            char c = mdx.charAt(i);
            if (c == '"') {
                int end = mdx.indexOf('"', i + 1);
                i = end < 0 ? mdx.length() : end;
                before = "";
                word.setLength(0);
            } else if (c == '[') {
                int end = mdx.indexOf(']', i + 1);
                while (end >= 0 && end + 1 < mdx.length() && mdx.charAt(end + 1) == ']') {
                    end = mdx.indexOf(']', end + 2);
                }
                i = end < 0 ? mdx.length() : end;
                before = "]";
                word.setLength(0);
            } else if (Character.isLetterOrDigit(c) || c == '_') {
                word.append(c);
                before = word.toString();
            } else if (Character.isWhitespace(c)) {
                word.setLength(0);
            } else {
                word.setLength(0);
                if (c == '(') {
                    boolean call = !before.isEmpty() && Character.isLetter(before.charAt(0))
                            && !NOT_CALLS.contains(before.toUpperCase(Locale.ROOT));
                    open.push(call);
                    if (call) {
                        calls++;
                        deepest = Math.max(deepest, calls);
                    }
                } else if (c == ')' && !open.isEmpty() && open.pop()) {
                    calls--;
                }
                before = String.valueOf(c);
            }
        }
        return deepest;
    }

    /** Words of the language that a parenthesis may follow without a call. */
    private static final Set<String> NOT_CALLS = Set.of("AND", "OR", "XOR", "NOT", "IS", "IN", "AS", "ON", "EMPTY",
            "SELECT", "FROM", "WHERE", "WITH", "MEMBER", "SET", "CASE", "WHEN", "THEN", "ELSE", "END", "CELL",
            "PROPERTIES", "COLUMNS", "ROWS");

    private static String checked(String text, String form) {
        if (text == null || text.isBlank()) {
            throw new IllegalArgumentException("the " + form + " question is empty");
        }
        String flat = flat(text);
        if (flat.contains("[") || flat.contains("]")) {
            throw new IllegalArgumentException(
                    "the " + form + " question names things by their captions, not in brackets: " + flat);
        }
        for (String word : flat.toLowerCase(Locale.ROOT).split("[^a-z]+")) {
            if (QUERY_WORDS.contains(word)) {
                throw new IllegalArgumentException("the " + form
                        + " question speaks as a user, not in the words of the query language ('" + word + "'): "
                        + flat);
            }
        }
        return flat;
    }

    private static final java.util.regex.Pattern COUNTED = java.util.regex.Pattern
            .compile("\\b(TopCount|BottomCount|Head|Tail)\\s*\\(", java.util.regex.Pattern.CASE_INSENSITIVE);
    private static final List<String> NUMBER_WORDS = List.of("", "one", "two", "three", "four", "five", "six", "seven",
            "eight", "nine", "ten", "eleven", "twelve");
    private static final List<String> ZAHLWORTE = List.of("", "ein", "zwei", "drei", "vier", "fünf", "sechs",
            "sieben", "acht", "neun", "zehn", "elf", "zwölf");

    /**
     * The long question names every count of a top, bottom, first or last list its statement fixes, in digits or as a
     * word ("the three busiest"), for the cube knows no count of its own; one alone is named by the singular.
     */
    private static String countsNamed(String longQuestion, String mdx) {
        String text = longQuestion.toLowerCase(Locale.ROOT);
        java.util.regex.Matcher call = COUNTED.matcher(mdx);
        while (call.find()) {
            String count = secondArgument(mdx, call.end()).strip();
            if (!count.matches("\\d+") || Integer.parseInt(count) <= 1) {
                continue;
            }
            int n = Integer.parseInt(count);
            boolean named = java.util.regex.Pattern.compile("(?<!\\d)" + n + "(?!\\d)").matcher(text).find()
                    || n < NUMBER_WORDS.size() && (java.util.regex.Pattern.compile("\\b" + NUMBER_WORDS.get(n) + "\\b")
                            .matcher(text).find() || text.contains(ZAHLWORTE.get(n)));
            if (!named) {
                throw new IllegalArgumentException("the long question names the count " + n + " of "
                        + call.group(1) + " its statement fixes: " + longQuestion);
            }
        }
        return longQuestion;
    }

    /** The second argument of the call whose arguments start at {@code from}, empty where it has none. */
    private static String secondArgument(String mdx, int from) {
        int depth = 0;
        int start = -1;
        for (int i = from; i < mdx.length(); i++) {
            char c = mdx.charAt(i);
            if (c == '(' || c == '{' || c == '[') {
                depth++;
            } else if (c == ')' || c == '}' || c == ']') {
                if (depth == 0) {
                    return start < 0 ? "" : mdx.substring(start, i);
                }
                depth--;
            } else if (c == ',' && depth == 0) {
                if (start >= 0) {
                    return mdx.substring(start, i);
                }
                start = i + 1;
            }
        }
        return "";
    }

    /** A text block's lines as one line, joined by single blanks. */
    private static String flat(String text) {
        return text.strip().replaceAll("\\s*\\R\\s*", " ");
    }
}
