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
import static org.eclipse.daanse.olap.spi.SegmentFixtures.afterJavaSerialization;
import static org.eclipse.daanse.olap.spi.SegmentFixtures.bitKeyOfWidth;
import static org.eclipse.daanse.olap.spi.SegmentFixtures.checksumOf;

import java.util.List;

import org.eclipse.daanse.olap.key.BitKey;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;

class SegmentIdentityShapesTest {

    private static final List<SegmentPredicate> ONE_PREDICATE =
            List.of(new SegmentPredicate.Value("year", 2023));

    private static SegmentIdentity identityWith(String schemaName, List<SegmentPredicate> predicates, BitKey bits) {
        return new SegmentIdentity(schemaName, checksumOf("Sales"), "Sales", "FACT_A", "Amount", predicates, bits);
    }

    private static SegmentIdentity anIdentity() {
        return identityWith("Sales", ONE_PREDICATE, bitKeyOfWidth(8, 0, 1));
    }

    @Test
    void identitiesOfTheSameContentAreEqualAcrossBitKeyInstances() {
        SegmentIdentity one = anIdentity();
        SegmentIdentity other = anIdentity();

        assertThat(one).isEqualTo(other).hasSameHashCodeAs(other);
        assertThat(one).isNotEqualTo(identityWith("Sales", ONE_PREDICATE, bitKeyOfWidth(8, 0)));
        assertThat(one).isNotEqualTo(identityWith("Sales", List.of(), bitKeyOfWidth(8, 0, 1)));
        assertThat(one).isNotEqualTo(identityWith("Another catalog", ONE_PREDICATE, bitKeyOfWidth(8, 0, 1)));
    }

    @Test
    void theFactKeyLeavesOutTheBitKeyAndTheRegionKeyAlsoThePredicates() {
        SegmentIdentity wideKey = identityWith("Sales", ONE_PREDICATE, bitKeyOfWidth(300, 0, 299));

        assertThat(anIdentity().factKey()).isEqualTo(wideKey.factKey()).hasSameHashCodeAs(wideKey.factKey());
        assertThat(anIdentity().factKey())
                .isNotEqualTo(identityWith("Sales", List.of(), bitKeyOfWidth(8, 0, 1)).factKey());
        assertThat(anIdentity().factKey().regionKey())
                .isEqualTo(identityWith("Sales", List.of(), bitKeyOfWidth(8, 0, 1)).factKey().regionKey());
    }

    @Test
    void theFactKeyIsBuiltOnceAndHandedOutAgain() {
        SegmentIdentity identity = anIdentity();

        assertThat(identity.factKey()).isSameAs(identity.factKey());
    }

    @Test
    void aBitKeyThatIsAlreadyFrozenIsSharedInsteadOfCopied() {
        BitKey frozen = bitKeyOfWidth(8, 0, 1).freeze();

        assertThat(identityWith("Sales", ONE_PREDICATE, frozen).constrainedColsBitKey()).isSameAs(frozen);
    }

    @Test
    void thePredicateListOfAnIdentityCannotBeChanged() {
        SegmentIdentity identity = anIdentity();

        assertThatThrownBy(() -> identity.compoundPredicates().add(new SegmentPredicate.Literal(true)))
                .isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void anIdentityComesBackFromSerializationEqualToItself() {
        SegmentIdentity identity = anIdentity();

        SegmentIdentity travelled = afterJavaSerialization(identity);

        assertThat(travelled).isEqualTo(identity).hasSameHashCodeAs(identity);
        assertThat(travelled.factKey()).isEqualTo(identity.factKey());
    }

    @Test
    void anIdentityWithoutACatalogNameIsUnequalToOneThatCarriesAName() {
        SegmentIdentity nameless = identityWith(null, ONE_PREDICATE, bitKeyOfWidth(8, 0, 1));

        assertThat(nameless).isNotEqualTo(anIdentity());
        assertThat(anIdentity()).isNotEqualTo(nameless);
    }

    @Test
    @Disabled("""
            Expected: two identities that both carry no catalog name compare with each other and \
            come out equal when everything else matches, because a description need not name its \
            catalog. Today: their hashes agree, so the comparison goes on to the names and throws a \
            NullPointerException, and a single nameless identity breaks every lookup in the index.""")
    void twoIdentitiesWithoutACatalogNameCompareWithEachOther() {
        SegmentIdentity nameless = identityWith(null, ONE_PREDICATE, bitKeyOfWidth(8, 0, 1));
        SegmentIdentity anotherNameless = identityWith(null, ONE_PREDICATE, bitKeyOfWidth(8, 0, 1));

        assertThat(nameless).isEqualTo(anotherNameless);
    }
}
