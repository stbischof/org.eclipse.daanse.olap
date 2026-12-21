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
package org.eclipse.daanse.olap.itests.common.query;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;

import org.eclipse.daanse.mdx.model.api.expression.operation.FunctionOperationAtom;
import org.eclipse.daanse.olap.api.DataType;
import org.eclipse.daanse.olap.api.Parameter;
import org.eclipse.daanse.olap.api.catalog.CatalogReader;
import org.eclipse.daanse.olap.api.connection.Connection;
import org.eclipse.daanse.olap.api.element.Cube;
import org.eclipse.daanse.olap.api.element.Hierarchy;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.query.IdentifierSegment;
import org.eclipse.daanse.olap.api.query.KeyIdentifierSegment;
import org.eclipse.daanse.olap.api.query.Quoting;
import org.eclipse.daanse.olap.api.query.component.Expression;
import org.eclipse.daanse.olap.api.query.component.Query;
import org.eclipse.daanse.olap.exceptions.ArgumentFunctionNotHierarchyException;
import org.eclipse.daanse.olap.exceptions.MdxChildObjectNotFoundException;
import org.eclipse.daanse.olap.function.core.FunctionMetaDataR;
import org.eclipse.daanse.olap.function.core.FunctionParameterR;
import org.eclipse.daanse.olap.function.def.strtoset.StrToSetFunDef;
import org.eclipse.daanse.olap.function.def.strtotuple.StrToTupleFunDef;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.model.CatalogDef;
import org.eclipse.daanse.olap.provider.api.spi.MemberSpec;
import org.eclipse.daanse.olap.testkit.world.MdxAssert;
import org.eclipse.daanse.olap.testkit.world.World;
import org.eclipse.daanse.olap.query.IdentifierParser;
import org.eclipse.daanse.olap.query.ParseRegionR;
import org.eclipse.daanse.olap.query.ResolvingIdentifierParser;
import org.eclipse.daanse.olap.query.component.NumericLiteralImpl;
import org.eclipse.daanse.olap.query.component.StringLiteralImpl;
import org.eclipse.daanse.olap.testkit.result.QueryOutcome;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * Identifiers as text: how a name is cut into segments, how lists and tuples are read from a string, and how
 * StrToMember, StrToSet and StrToTuple turn such a string into members.
 *
 * <pre>
 * P (All P): A, B           Q (All Q): X, Y           D: hierarchy D (All D): Da, Db / hierarchy D2 (All D2): E, F
 * H (All H): Group / Sub / Item     A / A1 / A1x, A / A2 / A2x
 * T (All T): Year / Week            2023 / W1 (key 1), 2023 / W2 (key 2), 2024 / W1 (key 1)
 * Amount: (A, X, Da, E, A1x, 2023/W1) 10      (B, Y, Db, F, A2x, 2024/W1) 20
 * </pre>
 */
class QueryIdentifierTextTest {

    static final CatalogDef NAMES = Olap.catalog("Names")
            .cube("Sales", c -> c
                    .dimension("P", d -> d.hierarchy(h -> h.allMember("All P").level("PL")))
                    .dimension("Q", d -> d.hierarchy(h -> h.allMember("All Q").level("QL")))
                    .dimension("D", d -> d.hierarchy("D", h -> h.allMember("All D").level("DL"))
                            .hierarchy("D2", h -> h.allMember("All D2").level("D2L")))
                    .dimension("H", d -> d.hierarchy(h -> h.allMember("All H").level("Group").level("Sub").level("Item")))
                    .dimension("T", d -> d.hierarchy(h -> h.allMember("All T").level("Year").level("Week")))
                    .measure("Amount"))
            .build();

    static World names() {
        return World.of(NAMES, store -> {
            store.members("T").addPath(MemberSpec.of(2023, "2023"), MemberSpec.of(1, "W1"))
                    .addPath(MemberSpec.of(2023, "2023"), MemberSpec.of(2, "W2"))
                    .addPath(MemberSpec.of(2024, "2024"), MemberSpec.of(1, "W1"));
            store.fact("Sales").at("P", "A").at("Q", "X").atHierarchy("D", "D", "Da").atHierarchy("D", "D2", "E")
                    .at("H", "A", "A1", "A1x").at("T", 2023, 1).value("Amount", 10).add()
                    .fact("Sales").at("P", "B").at("Q", "Y").atHierarchy("D", "D", "Db").atHierarchy("D", "D2", "F")
                    .at("H", "A", "A2", "A2x").at("T", 2024, 1).value("Amount", 20).add();
        });
    }

    /** The same world, where a member that is not found is passed over while a query runs. */
    static World lenient() {
        return names().config("ignoreInvalidMembersDuringQuery", true);
    }

    static List<Object> values(QueryOutcome outcome) {
        return outcome.view().orElseThrow().cells().stream().map(c -> c.isEmpty() ? (Object) "-" : c.value()).toList();
    }

    /** A segment as it was written: {@code [a]}, {@code a} or {@code &[k1]&[k2]}; the name itself unescaped. */
    static String describe(IdentifierSegment segment) {
        if (segment instanceof KeyIdentifierSegment key) {
            return key.getKeyParts().stream().map(part -> "&" + describe(part)).collect(Collectors.joining());
        }
        return segment.getQuoting() == Quoting.QUOTED ? "[" + segment.getName() + "]" : segment.getName();
    }

    static List<String> segments(String identifier) {
        return IdentifierParser.parseIdentifier(identifier).stream().map(QueryIdentifierTextTest::describe).toList();
    }

    /** Each failure of the chain as "SimpleName: message", outermost first. */
    static List<String> chain(Throwable thrown) {
        List<String> chain = new ArrayList<>();
        for (Throwable t = thrown; t != null && chain.size() < 20; t = t.getCause()) {
            chain.add(t.getClass().getSimpleName() + ": " + t.getMessage());
        }
        return chain;
    }

    /** Hears what the parser completes: a segment by its name ({@code &} before a key part), a member as "/", a tuple as ")". */
    static final class Recorder implements IdentifierParser.Builder {

        final List<String> events = new ArrayList<>();

        @Override
        public void tupleComplete() {
            events.add(")");
        }

        @Override
        public void memberComplete() {
            events.add("/");
        }

        @Override
        public void segmentComplete(ParseRegionR region, String name, Quoting quoting, IdentifierParser.Builder.Syntax syntax) {
            events.add(syntax == IdentifierParser.Builder.Syntax.NAME ? name : "&" + name);
        }

        String heard() {
            return String.join(" ", events);
        }
    }

    /** A tuple builder that hands over the members of each completed tuple. */
    static IdentifierParser.Builder tupleInto(CatalogReader reader, Cube cube, List<Hierarchy> hierarchies, List<Member> seen) {
        return new ResolvingIdentifierParser.TupleBuilder(reader, cube, hierarchies) {
            @Override
            public void tupleComplete() {
                super.tupleComplete();
                seen.addAll(memberList);
            }
        };
    }

    // ---- 001 an identifier cut into segments --------------------------------------------------------------------

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = ';', quoteCharacter = '`', value = {
            "brackets                  ; [Store].[USA].[CA]       ; [Store] | [USA] | [CA]",
            "no brackets               ; Store.USA.CA             ; Store | USA | CA",
            "a doubled bracket         ; [a]]b].c                 ; [a]b] | c",
            "blanks around brackets    ; `  [a] . [b]  `          ; [a] | [b]",
            "blanks around plain names ; `  a . b  `              ; a | b",
            "one key                   ; [Time].&[2024]           ; [Time] | &[2024]",
            "a plain key               ; [Time].&k                ; [Time] | &k",
            "a two-part key            ; [Time].&[2024]&[W1]      ; [Time] | &[2024]&[W1]",
            "a key after a key         ; [Time].&[2024].&[W1]     ; [Time] | &[2024] | &[W1]" })
    void anIdentifierIsCutIntoTheSegmentsItWasWrittenWith(String form, String identifier, String expected) {
        assertThat(segments(identifier)).containsExactlyElementsOf(Arrays.asList(expected.split(" \\| ")));
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = ';', quoteCharacter = '`', value = {
            "the end after a dot    ; [a].     ; Expected identifier after '.'",
            "a missing bracket      ; [a].[b   ; Expected ']'",
            "text after the name    ; [a] b    ; Invalid member identifier",
            "a leading dot          ; .a       ; unexpected: '.'",
            "a doubled ampersand    ; &&[a]    ; unexpected: '&'" })
    void aBrokenIdentifierIsRefusedWithAMessageThatShowsWhereItBroke(String form, String identifier, String said) {
        assertThatThrownBy(() -> IdentifierParser.parseIdentifier(identifier))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining(said)
                .hasMessageContaining(identifier);
    }

    // ---- 002 lists and tuples as text ----------------------------------------------------------------------------

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = ';', quoteCharacter = '`', value = {
            "one member             ; a          ; a /",
            "a list in braces       ; `{a, b}`   ; a / b /",
            "a list without braces  ; `a, [b].c` ; a / b c /",
            "a key in a list        ; `{&[1]&[2], x}` ; &1 &2 / x /" })
    void aMemberListIsReadWithOrWithoutBraces(String form, String text, String heard) {
        Recorder recorder = new Recorder();
        IdentifierParser.parseMemberList(recorder, text);
        assertThat(recorder.heard()).isEqualTo(heard);
    }

    @Test
    void anIdentifierListGivesOneSegmentListPerMember() {
        List<List<String>> read = IdentifierParser.parseIdentifierList("{[P].[A], b}").stream()
                .map(member -> member.stream().map(QueryIdentifierTextTest::describe).toList()).toList();
        assertThat(read).containsExactly(List.of("[P]", "[A]"), List.of("b"));
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = ';', quoteCharacter = '`', value = {
            "an opening brace only ; `{a, b`",
            "a closing brace only  ; `a, b}`" })
    void unevenBracesAroundAListAreRefused(String form, String text) {
        assertThatThrownBy(() -> IdentifierParser.parseMemberList(new Recorder(), text))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("mismatched");
    }

    @Test
    void aTupleListTellsTheBuilderEveryMemberAndEveryTuple() {
        Recorder recorder = new Recorder();
        IdentifierParser.parseTupleList(recorder, "{(a, b), ([c].d, e)}");
        assertThat(recorder.heard()).isEqualTo("a / b / ) c d / e / )");
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = ';', quoteCharacter = '`', value = {
            "a tuple list without a brace ; list  ; `(a, b)`           ; expected '{' at position",
            "a tuple without a parenthesis; tuple ; a                  ; expected '(' at position",
            "two tuples without a comma   ; list  ; `{(a, b) (c, d)}`  ; expected ', or }' at position" })
    void aTupleOrTupleListThatOpensWronglyIsRefusedWithThePosition(String form, String what, String text, String said) {
        assertThatThrownBy(() -> {
            if (what.equals("list")) {
                IdentifierParser.parseTupleList(new Recorder(), text);
            } else {
                IdentifierParser.parseTuple(new Recorder(), text, 0);
            }
        }).isInstanceOf(IllegalArgumentException.class).hasMessageContaining(said).hasMessageContaining(text);
    }

    @Test
    void aTupleWithoutItsClosingParenthesisStopsAtOnceWithThePosition() {
        // today parseTuple keeps calling parseMember behind the end of the text until the int position overflows
        assertTimeoutPreemptively(Duration.ofSeconds(2), () -> assertThatThrownBy(
                () -> IdentifierParser.parseTuple(new Recorder(), "(a, b", 0))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("position"));
    }

    // ---- 003 the resolving builders ------------------------------------------------------------------------------

    @Test
    void aStrictBuilderRefusesAMemberOfAnotherHierarchyAnUnknownOneAndTheWrongNumberOfMembers() {
        try (World world = names()) {
            CatalogReader reader = world.reader();
            Cube cube = world.cube("Sales");
            Hierarchy p = world.member("[P].[P].[A]").getHierarchy();
            Hierarchy q = world.member("[Q].[Q].[X]").getHierarchy();
            assertThatThrownBy(() -> IdentifierParser.parseMemberList(
                    new ResolvingIdentifierParser.MemberListBuilder(reader, cube, p), "{[Q].[Q].[X]}"))
                    .hasMessageContaining("member is of wrong hierarchy");
            assertThatThrownBy(() -> IdentifierParser.parseMemberList(
                    new ResolvingIdentifierParser.MemberListBuilder(reader, cube, p), "{[P].[P].[Nope]}"))
                    .hasMessageContaining("[P].[P].[Nope]").hasMessageContaining("not found");
            assertThatThrownBy(() -> IdentifierParser.parseTuple(
                    new ResolvingIdentifierParser.TupleBuilder(reader, cube, List.of(p)), "([P].[P].[A], [Q].[Q].[X])", 0))
                    .hasMessageContaining("expected ')");
            assertThatThrownBy(() -> IdentifierParser.parseTuple(
                    new ResolvingIdentifierParser.TupleBuilder(reader, cube, List.of(p, q)), "([P].[P].[A])", 0))
                    .hasMessageContaining("too few members");
        }
    }

    @Test
    void aLenientBuilderGivesTheNullMemberOfTheExpectedOrTheLongestKnownHierarchyAndDropsIt() {
        try (World world = lenient()) {
            CatalogReader reader = world.reader();
            Cube cube = world.cube("Sales");
            Hierarchy p = world.member("[P].[P].[A]").getHierarchy();
            Hierarchy q = world.member("[Q].[Q].[X]").getHierarchy();

            List<Member> expected = new ArrayList<>();
            IdentifierParser.parseTuple(tupleInto(reader, cube, List.of(p), expected), "([P].[P].[Nope])", 0);
            assertThat(expected).singleElement().satisfies(m -> {
                assertThat(m.isNull()).isTrue();
                assertThat(m.getHierarchy()).isSameAs(p);
            });

            List<Member> guessed = new ArrayList<>();
            IdentifierParser.parseTuple(tupleInto(reader, cube, Collections.singletonList(null), guessed),
                    "([D].[D2].[Nope])", 0);
            assertThat(guessed).singleElement().satisfies(m -> {
                assertThat(m.isNull()).isTrue();
                assertThat(m.getHierarchy().getUniqueName()).isEqualTo("[D].[D2]");
            });

            assertThatThrownBy(() -> IdentifierParser.parseTuple(
                    tupleInto(reader, cube, Collections.singletonList(null), new ArrayList<>()), "([Nowhere].[X])", 0))
                    .isInstanceOf(MdxChildObjectNotFoundException.class).hasMessageContaining("[Nowhere].[X]");

            var members = new ResolvingIdentifierParser.MemberListBuilder(reader, cube, p);
            IdentifierParser.parseMemberList(members, "{[P].[P].[A], [P].[P].[Nope], [P].[P].[B]}");
            assertThat(members.memberList).extracting(Member::getName).containsExactly("A", "B");

            var tuples = new ResolvingIdentifierParser.TupleListBuilder(reader, cube, List.of(p, q));
            IdentifierParser.parseTupleList(tuples, "{([P].[P].[A], [Q].[Q].[X]), ([P].[P].[Nope], [Q].[Q].[X]), ([P].[P].[B], [Q].[Q].[Y])}");
            assertThat(tuples.tupleList).extracting(t -> t.get(0).getName() + "/" + t.get(1).getName())
                    .containsExactly("A/X", "B/Y");
        }
    }

    // ---- 004 StrToMember with a unique name ---------------------------------------------------------------------

    @Test
    void aUniqueNameWithOrWithoutTheAllSegmentGivesTheSameMemberDownToALeaf() {
        try (World world = names()) {
            var rows = world.run("SELECT {[Measures].[Amount]} ON 0, {StrToMember(\"[H].[H].[All H].[A].[A1].[A1x]\"), "
                    + "StrToMember(\"[H].[H].[A].[A1].[A1x]\"), StrToMember(\"[H].[H].[A]\"), StrToMember(\"[H].[H].[All H].[A]\")} ON 1 FROM [Sales]");
            assertThatMdx(rows).succeeded().rows().hasUniqueNames("[H].[H].[A].[A1].[A1x]", "[H].[H].[A].[A1].[A1x]",
                    "[H].[H].[A]", "[H].[H].[A]");
            assertThat(values(rows)).containsExactly(10.0, 10.0, 30.0, 30.0);
            var same = world.run("WITH MEMBER [Measures].[Same] AS "
                    + "'StrToMember(\"[H].[H].[All H].[A].[A1].[A1x]\") IS StrToMember(\"[H].[H].[A].[A1].[A1x]\")' "
                    + "MEMBER [Measures].[Level] AS 'StrToMember(\"[H].[H].[A].[A1].[A1x]\").Level.Name' "
                    + "SELECT {[Measures].[Same], [Measures].[Level]} ON 0 FROM [Sales]");
            assertThat(values(same)).containsExactly(true, "Item");
        }
    }

    // ---- 005 invalid text, members not ignored -------------------------------------------------------------------

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = ';', quoteCharacter = '`', value = {
            "NULL                          ; StrToMember(NULL)                                                    ; An MDX expression was expected ; empty expression",
            "an empty text                 ; StrToMember(\"\")                                                    ; not found                      ; Sales",
            "an unknown member             ; StrToMember(\"[P].[P].[Nope]\")                                      ; [P].[P].[Nope]                 ; Sales",
            "text behind a member          ; StrToMember(\"[P].[P].[A] [Q]\")                                     ; [P].[P].[A] [Q]                ; [P].[P].[A] [Q]",
            "text behind a tuple           ; StrToTuple(\"([P].[P].[A], [Q].[Q].[X]) [D]\", [P].[P], [Q].[Q])     ; ([P].[P].[A], [Q].[Q].[X]) [D] ; ([P].[P].[A], [Q].[Q].[X]) [D]" })
    void anInvalidTextFailsTheQueryWithAMessage(String form, String call, String said, String alsoSaid) {
        try (World world = names()) {
            QueryOutcome outcome = world.run("SELECT {" + call + "} ON 0 FROM [Sales]");
            assertThatMdx(outcome).failed().withMessageContaining(said).withMessageContaining(alsoSaid);
            assertThat(outcome.hasCauseNamed("NullPointerException")).as("no crash on the way").isFalse();
        }
    }

    @Test
    void aTextParameterSetToNullSaysTheExpressionIsEmpty() {
        try (World world = names()) {
            Connection connection = world.connection();
            Query query = (Query) connection.parseStatement(
                    "SELECT {StrToMember(Parameter(\"Who\", STRING, \"[P].[P].[A]\"))} ON 0 FROM [Sales]");
            Parameter who = Arrays.stream(query.getParameters()).filter(p -> p.getName().equals("Who")).findFirst().orElseThrow();
            who.setValue(null);
            List<String> chain = chain(catchThrowable(() -> connection.execute(query)));
            assertThat(chain).as("the failure").isNotEmpty()
                    .anyMatch(line -> line.contains("empty expression"))
                    .noneMatch(line -> line.startsWith("NullPointerException"));
        }
    }

    // ---- 006 members ignored during the query ------------------------------------------------------------------

    @Test
    void anUnknownMemberOfAKnownHierarchyIsTheNullMemberAndLeavesTheAxis() {
        try (World world = lenient()) {
            assertThatMdx(world.run("SELECT {[Measures].[Amount]} ON 0, {StrToMember(\"[P].[P].[Nope]\")} ON 1 FROM [Sales]"))
                    .succeeded().rows().isEmpty();
            var named = world.run("WITH MEMBER [Measures].[Name] AS 'StrToMember(\"[P].[P].[Nope]\").Name' "
                    + "MEMBER [Measures].[Hier] AS 'StrToMember(\"[D].[D2].[Nope]\").Hierarchy.UniqueName' "
                    + "SELECT {[Measures].[Name], [Measures].[Hier]} ON 0 FROM [Sales]");
            assertThat(values(named)).containsExactly("#null", "[D].[D2]");
        }
    }

    @Test
    void anUnknownHierarchyStillFailsWithTheFullNameAndTheCube() {
        try (World world = lenient()) {
            MdxAssert.that(world, "SELECT {StrToMember(\"[Nowhere].[X].[Y]\")} ON 0 FROM [Sales]").fails()
                    .withMessageContaining("[Nowhere].[X].[Y]").withMessageContaining("Sales");
        }
    }

    // ---- 007 a compound key -------------------------------------------------------------------------------------

    @Test
    void aTwoPartKeyIsReadAsOneKeySegment() {
        List<IdentifierSegment> read = IdentifierParser.parseIdentifier("[T].[T].[Week].&[2023]&[1]");
        assertThat(read).hasSize(4).last().isInstanceOf(KeyIdentifierSegment.class);
        assertThat(((KeyIdentifierSegment) read.get(3)).getKeyParts()).extracting(IdentifierSegment::getName)
                .containsExactly("2023", "1");
    }

    // ---- 008 the types and arguments of StrToSet and StrToTuple ------------------------------------------------

    @Test
    void aDimensionStandsForItsDefaultHierarchyAndSeveralHierarchiesGiveTuplesInTheirOrder() {
        try (World world = names()) {
            assertThatMdx(world.run("SELECT {[Measures].[Amount]} ON 0, StrToSet(\"{[D].[D].[Da]}\", [D]) ON 1 FROM [Sales]"))
                    .succeeded().rows().hasUniqueNames("[D].[D].[Da]");
            assertThatMdx(world.run("SELECT {[Measures].[Amount]} ON 0, "
                    + "StrToSet(\"{([Q].[Q].[X], [P].[P].[A])}\", [Q].[Q], [P].[P]) ON 1 FROM [Sales]"))
                    .succeeded().rows().hasUniqueNames("[Q].[Q].[X] / [P].[P].[A]").hierarchies().are("[Q].[Q]", "[P].[P]");
            var tuple = world.run("WITH MEMBER [Measures].[Name] AS 'StrToTuple(\"[P].[P].[B]\", [P].[P]).Name' "
                    + "SELECT {[Measures].[Name]} ON 0, {StrToTuple(\"([P].[P].[A], [Q].[Q].[X])\", [P].[P], [Q].[Q])} ON 1 FROM [Sales]");
            assertThatMdx(tuple).succeeded().rows().hasUniqueNames("[P].[P].[A] / [Q].[Q].[X]");
            assertThat(values(tuple)).as("one hierarchy gives a member").containsExactly("B");
        }
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = ';', quoteCharacter = '`', value = {
            "StrToSet   ; StrToSet(\"{}\", [P].[P], [P].[P])",
            "StrToTuple ; StrToTuple(\"([P].[P].[A], [P].[P].[B])\", [P].[P], [P].[P])" })
    void aHierarchyNamedTwiceFailsTheTypeCheck(String function, String call) {
        try (World world = names()) {
            MdxAssert.that(world, "SELECT {" + call + "} ON 0 FROM [Sales]").fails()
                    .withMessageContaining("more than one member of hierarchy").withMessageContaining("[P].[P]");
        }
    }

    @Test
    void anArgumentThatIsNoHierarchyIsRefusedWithItsPosition() {
        FunctionParameterR[] parameters = { FunctionParameterR.param(DataType.STRING), FunctionParameterR.param(DataType.HIERARCHY) };
        Expression[] args = { StringLiteralImpl.create("{}"), NumericLiteralImpl.create(BigDecimal.ONE) };
        assertThatThrownBy(() -> new StrToSetFunDef(new FunctionMetaDataR(new FunctionOperationAtom("StrToSet"), "",
                DataType.SET, parameters)).createCall(null, args.clone()))
                .isInstanceOf(ArgumentFunctionNotHierarchyException.class)
                .hasMessage("Argument '2' of function 'StrToSet' must be a hierarchy");
        assertThatThrownBy(() -> new StrToTupleFunDef(new FunctionMetaDataR(new FunctionOperationAtom("StrToTuple"), "",
                DataType.TUPLE, parameters)).createCall(null, args.clone()))
                .isInstanceOf(ArgumentFunctionNotHierarchyException.class)
                .hasMessage("Argument '2' of function 'StrToTuple' must be a hierarchy");
    }

    // ---- 009 evaluating StrToSet and StrToTuple ----------------------------------------------------------------

    @Test
    void anEmptyListIsTheEmptySet() {
        try (World world = names()) {
            assertThatMdx(world.run("SELECT {[Measures].[Amount]} ON 0, StrToSet(\"{}\", [P].[P]) ON 1 FROM [Sales]"))
                    .succeeded().rows().isEmpty();
        }
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = ';', quoteCharacter = '`', value = {
            "a member of another hierarchy ; StrToSet(\"{[Q].[Q].[X]}\", [P].[P])                                          ; member is of wrong hierarchy ; member is of wrong hierarchy",
            "a tuple too short             ; StrToSet(\"{([P].[P].[A])}\", [P].[P], [Q].[Q])                               ; too few members              ; too few members",
            "a tuple too long              ; StrToTuple(\"([P].[P].[A], [Q].[Q].[X], [H].[H].[A])\", [P].[P], [Q].[Q])   ; expected ')                  ; expected ')",
            "an unknown member, one hier.  ; StrToTuple(\"[P].[P].[Nope]\", [P].[P])                                     ; [P].[P].[Nope]               ; Sales" })
    void aTextThatDoesNotFitTheHierarchiesFailsWithAMessage(String form, String call, String said, String alsoSaid) {
        try (World world = names()) {
            MdxAssert.that(world, "SELECT {[Measures].[Amount]} ON 0, {" + call + "} ON 1 FROM [Sales]").fails()
                    .withMessageContaining(said).withMessageContaining(alsoSaid);
        }
    }

    @Test
    void aTupleWithAMemberThatIsNotFoundIsTheNullTuple() {
        try (World world = lenient()) {
            String tuple = "StrToTuple(\"([P].[P].[Nope], [Q].[Q].[X])\", [P].[P], [Q].[Q])";
            assertThatMdx(world.run("SELECT {[Measures].[Amount]} ON 0, {" + tuple + "} ON 1 FROM [Sales]"))
                    .succeeded().rows().isEmpty();
            QueryOutcome asValue = world.run("WITH MEMBER [Measures].[V] AS '" + tuple + "' SELECT {[Measures].[V]} ON 0 FROM [Sales]");
            assertThatMdx(asValue).succeeded();
            assertThat(asValue.view().orElseThrow().cells()).singleElement().satisfies(cell -> {
                assertThat(cell.isError()).as(cell.describe()).isFalse();
                assertThat(cell.isEmpty()).as(cell.describe()).isTrue();
            });
        }
    }
}
