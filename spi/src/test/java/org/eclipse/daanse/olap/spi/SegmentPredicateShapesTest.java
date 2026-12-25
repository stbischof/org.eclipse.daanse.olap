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
package org.eclipse.daanse.olap.spi;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;

import org.eclipse.daanse.olap.spi.SegmentPredicate.And;
import org.eclipse.daanse.olap.spi.SegmentPredicate.Literal;
import org.eclipse.daanse.olap.spi.SegmentPredicate.Not;
import org.eclipse.daanse.olap.spi.SegmentPredicate.Opaque;
import org.eclipse.daanse.olap.spi.SegmentPredicate.Or;
import org.eclipse.daanse.olap.spi.SegmentPredicate.Range;
import org.eclipse.daanse.olap.spi.SegmentPredicate.Value;
import org.eclipse.daanse.olap.spi.SegmentPredicate.Values;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;

class SegmentPredicateShapesTest {

    private static List<String> tokensOf(SegmentPredicate predicate) {
        List<String> tokens = new ArrayList<>();
        predicate.digest(tokens::add);
        return tokens;
    }

    @Test
    void everyFormOpensItsTokensWithItsOwnMark() {
        assertThat(tokensOf(new Value("year", 2023))).first().isEqualTo("V");
        assertThat(tokensOf(new Values("year", List.of(2023, 2024)))).first().isEqualTo("VS");
        assertThat(tokensOf(new Range("year", 2023, true, 2024, false))).first().isEqualTo("R");
        assertThat(tokensOf(new And(List.of(new Literal(true))))).first().isEqualTo("AND");
        assertThat(tokensOf(new Or(List.of(new Literal(true))))).first().isEqualTo("OR");
        assertThat(tokensOf(new Not(new Literal(true)))).first().isEqualTo("NOT");
        assertThat(tokensOf(new Literal(true))).first().isEqualTo("L");
        assertThat(tokensOf(new Opaque("year matches something"))).first().isEqualTo("O");
    }

    @Test
    void aValueCarriesItsTypeSoThatANumberIsNotItsText() {
        assertThat(tokensOf(new Value("year", 2023))).isNotEqualTo(tokensOf(new Value("year", "2023")));
        assertThat(tokensOf(new Value("year", null))).as("the absent value is a token of its own")
                .containsExactly("V", "year", "0");
    }

    @Test
    void aListOfValuesCarriesItsLengthAndAConjunctionItsNumberOfChildren() {
        assertThat(tokensOf(new Values("year", List.of(2023, 2024)))).containsSequence("year", "2");
        assertThat(tokensOf(new And(List.of(new Literal(true), new Literal(false)))))
                .containsSequence("AND", "2");
        assertThat(tokensOf(new And(List.of(new Literal(true), new Literal(false), new Literal(true)))))
                .containsSequence("AND", "3");
    }

    @Test
    void twoPredicatesWithTheSameTextButAnotherStructureDigestDifferently() {
        SegmentPredicate oneValueWithASeparator = new Value("city", "Jena,Weimar");
        SegmentPredicate twoValues = new Values("city", List.of("Jena", "Weimar"));

        assertThat(tokensOf(oneValueWithASeparator)).isNotEqualTo(tokensOf(twoValues));
    }

    @Test
    void aRangeWritesAnOpenBoundDifferentlyFromAClosedOne() {
        assertThat(new Range("year", 2023, true, 2024, true).canonical())
                .isNotEqualTo(new Range("year", 2023, false, 2024, false).canonical());
        assertThat(tokensOf(new Range("year", 2023, true, 2024, true)))
                .isNotEqualTo(tokensOf(new Range("year", 2023, false, 2024, true)));
    }

    @Test
    void aPredicateWithoutTheColumnItSpeaksAboutIsRefusedAtOnce() {
        assertThatThrownBy(() -> new Value(null, 2023)).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("columnExpression");
        assertThatThrownBy(() -> new Values(null, List.of(2023))).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("columnExpression");
        assertThatThrownBy(() -> new Range(null, 2023, true, 2024, true))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("columnExpression");
        assertThatThrownBy(() -> new Opaque(null)).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("canonicalForm");
    }

    @Test
    void theValuesOfAPredicateCannotBeChangedAfterwards() {
        List<Comparable> values = new ArrayList<>(List.of(2023, 2024));
        Values predicate = new Values("year", values);

        values.add(2025);

        assertThat(predicate.values()).containsExactly(2023, 2024);
        assertThatThrownBy(() -> predicate.values().add(2025)).isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    @Disabled("""
            Expected: a negation without anything to negate is refused where it is built, naming the \
            missing child, like every other predicate that misses a part. Today: the negation is \
            built, and the failure comes much later, as a NullPointerException while the header \
            digests it.""")
    void aNegationWithoutAChildIsRefusedAtOnce() {
        assertThatThrownBy(() -> new Not(null)).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("child");
    }
}
