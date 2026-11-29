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
package org.eclipse.daanse.olap.provider.core.probe;

import static org.assertj.core.api.Assertions.assertThat;
import static org.eclipse.daanse.olap.provider.core.testkit.MemberSourceAssert.assertThatMembers;

import java.util.List;

import org.eclipse.daanse.olap.api.catalog.CatalogReader;
import org.eclipse.daanse.olap.api.element.Hierarchy;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.common.Util;
import org.eclipse.daanse.olap.provider.core.testkit.ProviderProbe;
import org.eclipse.daanse.olap.provider.core.testkit.RecordingMemberSource.Ask;
import org.eclipse.daanse.olap.provider.core.testkit.Shop;
import org.junit.jupiter.api.Test;

/**
 * The loader reads every list of members once, asks for the children of several parents in one call,
 * and walks a name path down along its own branch only.
 */
class MemberLoaderReadsEachListOnceTest {

    private static Hierarchy geography(CatalogReader reader, ProviderProbe probe) {
        return reader.getCubeDimensions(probe.cube("Sales")).stream()
                .filter(dimension -> !dimension.isMeasures())
                .flatMap(dimension -> reader.getDimensionHierarchies(dimension).stream()).findFirst()
                .orElseThrow();
    }

    @Test
    void theChildrenOfSeveralMembersAreAskedForInOneCall() {
        try (ProviderProbe probe = Shop.probe()) {
            CatalogReader reader = probe.reader();
            Member all = reader.getHierarchyRootMembers(geography(reader, probe)).get(0);
            List<Member> countries = reader.getMemberChildren(all);
            int done = probe.members().calls().size();

            List<Member> cities = reader.getMemberChildren(countries);

            assertThat(cities).extracting(Member::getName).containsExactly("Berlin", "Jena", "Paris");
            assertThatMembers(probe.members()).wasNotAskedAgainSince(done + 1)
                    .askedForChildrenOf("DE", "FR");
        }
    }

    @Test
    void aListThatWasReadOnceIsNotReadAgain() {
        try (ProviderProbe probe = Shop.probe()) {
            CatalogReader reader = probe.reader();
            Member all = reader.getHierarchyRootMembers(geography(reader, probe)).get(0);
            reader.getMemberChildren(reader.getMemberChildren(all));
            int done = probe.members().calls().size();

            reader.getMemberChildren(reader.getMemberChildren(all));

            assertThatMembers(probe.members()).wasNotAskedAgainSince(done);
        }
    }

    @Test
    void aFlushOfTheMembersMakesTheNextQuestionReadAgain() {
        try (ProviderProbe probe = Shop.probe()) {
            CatalogReader reader = probe.reader();
            Hierarchy geography = geography(reader, probe);
            Member all = reader.getHierarchyRootMembers(geography).get(0);
            reader.getMemberChildren(all);

            probe.cacheControl().flush(probe.cacheControl().createMemberSet(all, true));
            Member again = reader.getHierarchyRootMembers(geography).get(0);
            assertThat(reader.getMemberChildren(again)).extracting(Member::getName).containsExactly("DE", "FR");

            assertThatMembers(probe.members()).wasAskedTimes(Ask.ROOTS, 2).wasNeverAsked(Ask.CHILDREN);
        }
    }

    @Test
    void aSourceThatAnswersAFullNamePathIsAskedOnceAndNoBranchIsRead() {
        try (ProviderProbe probe = Shop.probe().membersAnsweringNamePathsAlong("Country", "City")) {
            Member berlin = probe.reader().getMemberByUniqueName(
                    Util.parseIdentifier("[Store].[Geo].[DE].[Berlin]"), false);

            assertThat(berlin.getUniqueName()).isEqualTo("[Store].[Geo].[DE].[Berlin]");
            assertThatMembers(probe.members()).wasAskedTimes(Ask.NAME_PATH, 1).wasNeverAsked(Ask.CHILDREN);
        }
    }

    @Test
    void aSourceThatAnswersNoNamePathHasOnlyTheBranchOfThePathRead() {
        try (ProviderProbe probe = Shop.probe().membersLeavingNamePathsToTheRuntime()) {
            Member berlin = probe.reader().getMemberByUniqueName(
                    Util.parseIdentifier("[Store].[Geo].[DE].[Berlin]"), false);

            assertThat(berlin.getUniqueName()).isEqualTo("[Store].[Geo].[DE].[Berlin]");
            assertThatMembers(probe.members()).wasAskedTimes(Ask.NAME_PATH, 1)
                    .wasAskedForChildrenTimes(1).askedForChildrenOf("DE");
        }
    }
}
