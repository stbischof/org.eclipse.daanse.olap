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
package org.eclipse.daanse.olap.provider.core.probe;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import java.util.List;

import org.eclipse.daanse.olap.api.catalog.CatalogReader;
import org.eclipse.daanse.olap.api.element.Level;
import org.eclipse.daanse.olap.api.element.MatchType;
import org.eclipse.daanse.olap.api.element.OlapElement;
import org.eclipse.daanse.olap.api.query.NameSegment;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.model.CatalogDef;
import org.eclipse.daanse.olap.provider.api.spi.MemberSpec;
import org.eclipse.daanse.olap.provider.core.testkit.ProviderProbe;
import org.eclipse.daanse.olap.query.component.IdImpl;
import org.junit.jupiter.api.Test;

/**
 * A level hands out the member that carries a key, the way {@code &[7]} names the key 7 - and it says
 * so when a key of several parts is asked of one level.
 *
 * <pre>
 * H (level L)   key   name
 * ├─ 7                x
 * └─ 8                y
 * </pre>
 */
class ALevelLooksAMemberUpByItsKeyTest {

    private static final CatalogDef KEYED = Olap.catalog("Keyed")
            .cube("Sales", c -> c.dimension("H", d -> d.hierarchy(h -> h.level("L"))).measure("Amount")).build();

    private static ProviderProbe probe() {
        return ProviderProbe.of(KEYED).filledWith(store -> {
            store.members("H").addPath(MemberSpec.of(7, "x")).addPath(MemberSpec.of(8, "y"));
            store.fact("Sales").at("H", 7).value("Amount", 10).add();
        });
    }

    private static Level theLevel(CatalogReader reader, ProviderProbe probe) {
        return reader.getCubeDimensions(probe.cube("Sales")).stream().filter(dimension -> !dimension.isMeasures())
                .flatMap(dimension -> reader.getDimensionHierarchies(dimension).stream())
                .flatMap(hierarchy -> hierarchy.getLevels().stream()).filter(level -> "L".equals(level.getName()))
                .findFirst().orElseThrow();
    }

    private static IdImpl.KeySegment key(String... parts) {
        return new IdImpl.KeySegment(
                List.<NameSegment>of(Arrays.stream(parts).map(IdImpl.NameSegmentImpl::new)
                        .toArray(NameSegment[]::new)));
    }

    @Test
    void theMemberCarryingThatKeyIsHandedOutAlthoughItsNameDiffers() {
        try (ProviderProbe probe = probe()) {
            CatalogReader reader = probe.reader();
            Level level = theLevel(reader, probe);

            OlapElement found = level.lookupChild(reader, key("7"), MatchType.EXACT);

            assertThat(found).isNotNull().extracting(OlapElement::getName).isEqualTo("x");
        }
    }

    @Test
    void aKeyNoMemberCarriesIsNotFound() {
        try (ProviderProbe probe = probe()) {
            CatalogReader reader = probe.reader();
            Level level = theLevel(reader, probe);

            assertThat(level.lookupChild(reader, key("9"), MatchType.EXACT)).isNull();
        }
    }

    /** A level of one key column has no member with a key of two parts: not found, as written. */
    @Test
    void aKeyOfSeveralPartsFindsNoMemberOfALevelWithOneKeyColumn() {
        try (ProviderProbe probe = probe()) {
            CatalogReader reader = probe.reader();
            Level level = theLevel(reader, probe);

            assertThat(level.lookupChild(reader, key("7", "8"), MatchType.EXACT)).isNull();
        }
    }
}
