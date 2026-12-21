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
package org.eclipse.daanse.olap.function.def.nativizeset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;

import org.eclipse.daanse.olap.api.calc.tuple.TupleList;
import org.eclipse.daanse.olap.api.element.Level;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.query.component.Id;
import org.eclipse.daanse.olap.calc.base.type.tuplebase.TupleCollections;
import org.junit.jupiter.api.Test;

/**
 * How NativizeSet sorts the members of a simplified list before it asks for them natively: each member gets exactly
 * one kind, and the native members of each column make up the CrossJoin text that goes to the native path.
 */
class CrossJoinAnalyzerTest {

    private static Member member(String name, Member.MemberType type) {
        Member member = mock(Member.class, name);
        when(member.getName()).thenReturn(name);
        when(member.getUniqueName()).thenReturn("[" + name + "]");
        when(member.getMemberType()).thenReturn(type);
        return member;
    }

    private static Member regular(String name) {
        return member(name, Member.MemberType.REGULAR);
    }

    private static TupleList list(int arity, Member[]... tuples) {
        TupleList list = TupleCollections.createList(arity);
        for (Member[] tuple : tuples) {
            list.addTuple(tuple);
        }
        return list;
    }

    private static Member[] t(Member... members) {
        return members;
    }

    private static List<NativeElementType> kinds(CrossJoinAnalyzer analyzer, TupleList list, SubstitutionMap map) {
        return analyzer.classifyMembers(list, map).getCommands().stream().map(ReassemblyCommand::getMemberType).toList();
    }

    @Test
    void eachMemberGetsExactlyOneKind() {
        Member regular = regular("a");
        Member sentinel = regular(NativizeSetFunDef.SENTINEL_PREFIX + "x");
        Member calculated = regular("calc");
        when(calculated.isCalculated()).thenReturn(true);
        Member calculatedLeaf = regular("leaf");
        when(calculatedLeaf.isCalculated()).thenReturn(true);
        when(calculatedLeaf.isParentChildLeaf()).thenReturn(true);
        Member all = regular("all");
        when(all.isAll()).thenReturn(true);
        Member measure = regular("m");
        when(measure.isMeasure()).thenReturn(true);
        Member formula = member("f", Member.MemberType.FORMULA);
        Member substituted = regular("sub");
        SubstitutionMap map = new SubstitutionMap();
        Id id = mock(Id.class);
        when(id.toString()).thenReturn("[sub]");
        map.put(id, mock(Level.class, "[L]"));

        // a sentinel stands in for what comes after it, so it keeps its place only as the last of a column
        TupleList simplified = list(1, t(regular), t(calculated), t(calculatedLeaf), t(all), t(measure),
                t(formula), t(substituted), t(sentinel));
        CrossJoinAnalyzer analyzer = new CrossJoinAnalyzer(simplified, map, 0);

        assertThat(kinds(analyzer, simplified, map)).containsExactly(NativeElementType.ENUMERATED_VALUE,
                NativeElementType.NON_NATIVE, NativeElementType.ENUMERATED_VALUE, NativeElementType.NON_NATIVE,
                NativeElementType.NON_NATIVE, NativeElementType.OTHER_NATIVE, NativeElementType.LEVEL_MEMBERS,
                NativeElementType.SENTINEL);
        TupleList replaced = list(1, t(sentinel), t(regular));
        assertThat(kinds(analyzer, replaced, map)).containsExactly(NativeElementType.ENUMERATED_VALUE);
    }

    @Test
    void oneColumnIsOneSetInBraces() {
        TupleList simplified = list(1, t(regular("a")), t(regular("b")));
        assertThat(new CrossJoinAnalyzer(simplified, new SubstitutionMap(), 0).getCrossJoinExpression())
                .isEqualTo("{a, b}");
    }

    @Test
    void severalColumnsNestTheirCrossJoinsAndEachNameStandsOnce() {
        Member a = regular("a");
        Member b = regular("b");
        Member x = regular("x");
        Member p = regular("p");
        TupleList simplified = list(3, t(a, x, p), t(b, x, p));
        assertThat(new CrossJoinAnalyzer(simplified, new SubstitutionMap(), 0).getCrossJoinExpression())
                .isEqualTo("CrossJoin({a, b},CrossJoin({x},{p}))");
    }

    @Test
    void aColumnWithoutNativeMembersIsLeftOut() {
        Member calc = regular("calc");
        when(calc.isCalculated()).thenReturn(true);
        TupleList simplified = list(3, t(regular("a"), calc, regular("p")));
        assertThat(new CrossJoinAnalyzer(simplified, new SubstitutionMap(), 0).getCrossJoinExpression())
                .isEqualTo("CrossJoin({a},{p})");
    }

    @Test
    void nothingNativeIsAnEmptyText() {
        Member all = regular("all");
        when(all.isAll()).thenReturn(true);
        TupleList simplified = list(1, t(all));
        assertThat(new CrossJoinAnalyzer(simplified, new SubstitutionMap(), 0).getCrossJoinExpression()).isEmpty();
    }

    /** A placeholder that stands for the members of {@code level} in the simplified list. */
    private static Member placeholder(SubstitutionMap map, String name, Level level) {
        Member placeholder = regular(name);
        Id id = mock(Id.class);
        when(id.toString()).thenReturn("[" + name + "]");
        map.put(id, level);
        return placeholder;
    }

    /** A member the native list reads, on {@code level}. */
    private static Member on(String name, Level level) {
        Member member = regular(name);
        when(member.getLevel()).thenReturn(level);
        return member;
    }

    /**
     * {@code {CrossJoin(City.Members, Genre.Members), CrossJoin(City.Members, Genre.Members)}}: the simplified list holds
     * the same tuple twice in a row, and the result holds the native rows twice, in that order, as the set does without
     * NativizeSet.
     */
    @Test
    void aTupleTwiceInARowStandsTwice() {
        Level cities = mock(Level.class, "[City]");
        Level genres = mock(Level.class, "[Genre]");
        SubstitutionMap map = new SubstitutionMap();
        Member city = placeholder(map, "city", cities);
        Member genre = placeholder(map, "genre", genres);
        Member jena = on("Jena", cities);
        Member munich = on("Munich", cities);
        Member pop = on("Pop", genres);
        Member rock = on("Rock", genres);
        TupleList result = new CrossJoinAnalyzer(list(2, t(city, genre), t(city, genre)), map, 0)
                .mergeCalcMembers(list(2, t(jena, pop), t(jena, rock), t(munich, rock)));
        assertThat(result).containsExactly(List.of(jena, pop), List.of(jena, rock), List.of(munich, rock),
                List.of(jena, pop), List.of(jena, rock), List.of(munich, rock));
    }

    /** {@code CrossJoin({Jena, Jena}, Genre.Members)}: an enumerated member twice in a row keeps both. */
    @Test
    void aMemberTwiceInARowStandsTwice() {
        Level cities = mock(Level.class, "[City]");
        Level genres = mock(Level.class, "[Genre]");
        SubstitutionMap map = new SubstitutionMap();
        Member genre = placeholder(map, "genre", genres);
        Member jena = on("Jena", cities);
        Member pop = on("Pop", genres);
        Member rock = on("Rock", genres);
        TupleList result = new CrossJoinAnalyzer(list(2, t(jena, genre), t(jena, genre)), map, 0)
                .mergeCalcMembers(list(2, t(jena, pop), t(jena, rock)));
        assertThat(result).containsExactly(List.of(jena, pop), List.of(jena, rock), List.of(jena, pop),
                List.of(jena, rock));
    }

    /**
     * {@code CrossJoin(City.Members, {Jazz, Loud})}, Loud calculated: the native rows of Jazz alone name only the cities
     * with Jazz, and Loud of a city without Jazz was lost. The column reads the whole level of Jazz natively instead, so
     * Loud comes in for every city with a genre; NON EMPTY drops the empty rows after.
     */
    @Test
    void valuesBesideACalculatedMemberReadTheirWholeLevel() {
        Level cities = mock(Level.class, "[City]");
        Level genres = mock(Level.class, "[Genre]");
        SubstitutionMap map = new SubstitutionMap();
        Member city = placeholder(map, "city", cities);
        Member jazz = on("Jazz", genres);
        Member rock = on("Rock", genres);
        Member loud = regular("Loud");
        when(loud.isCalculated()).thenReturn(true);
        Member erfurt = on("Erfurt", cities);
        Member munich = on("Munich", cities);
        CrossJoinAnalyzer analyzer = new CrossJoinAnalyzer(list(2, t(city, jazz), t(city, loud)), map, 0);
        assertThat(analyzer.getCrossJoinExpression()).isEqualTo("CrossJoin({[City].members},{[Genre].members})");
        assertThat(analyzer.mergeCalcMembers(list(2, t(erfurt, jazz), t(munich, rock)))).containsExactly(
                List.of(erfurt, jazz), List.of(erfurt, loud), List.of(munich, loud));
    }

    /**
     * {@code CrossJoin(Genre.Members, {Germany, Jena, Loud})}: members of two levels beside a calculated one share no
     * level to read whole, so the column stays out of the native CrossJoin and its members come in for every genre.
     */
    @Test
    void membersOfTwoLevelsBesideACalculatedMemberStayOut() {
        Level genres = mock(Level.class, "[Genre]");
        SubstitutionMap map = new SubstitutionMap();
        Member genre = placeholder(map, "genre", genres);
        Member germany = on("Germany", mock(Level.class, "[Country]"));
        Member jena = on("Jena", mock(Level.class, "[City]"));
        Member loud = regular("Loud");
        when(loud.isCalculated()).thenReturn(true);
        Member jazz = on("Jazz", genres);
        CrossJoinAnalyzer analyzer = new CrossJoinAnalyzer(
                list(2, t(genre, germany), t(genre, jena), t(genre, loud)), map, 0);
        assertThat(analyzer.getCrossJoinExpression()).isEqualTo("{[Genre].members}");
        assertThat(analyzer.mergeCalcMembers(list(1, t(jazz)))).containsExactly(List.of(jazz, germany),
                List.of(jazz, jena), List.of(jazz, loud));
    }

    /** {@code CrossJoin(City.Members, {Genre.Members, Loud})}: the whole level bounds the rows, both columns stay. */
    @Test
    void aWholeLevelBesideACalculatedMemberBoundsTheRows() {
        Level cities = mock(Level.class, "[City]");
        Level genres = mock(Level.class, "[Genre]");
        SubstitutionMap map = new SubstitutionMap();
        Member city = placeholder(map, "city", cities);
        Member genre = placeholder(map, "genre", genres);
        Member loud = regular("Loud");
        when(loud.isCalculated()).thenReturn(true);
        assertThat(new CrossJoinAnalyzer(list(2, t(city, genre), t(city, loud)), map, 0).getCrossJoinExpression())
                .isEqualTo("CrossJoin({[City].members},{[Genre].members})");
    }

    /** Level members of a column push its enumerated values out: the level already names them all. */
    @Test
    void theMembersOfALevelTakeThePlaceOfTheValuesOfTheirColumn() {
        Member sub = regular("sub");
        SubstitutionMap map = new SubstitutionMap();
        Id id = mock(Id.class);
        when(id.toString()).thenReturn("[sub]");
        map.put(id, mock(Level.class, "[L]"));
        TupleList simplified = list(1, t(regular("a")), t(sub));
        assertThat(new CrossJoinAnalyzer(simplified, map, 0).getCrossJoinExpression()).isEqualTo("{[L].members}");
    }
}
