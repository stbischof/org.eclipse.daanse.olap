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
package org.eclipse.daanse.olap.itests.provider.core.cache;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;

import org.eclipse.daanse.olap.api.cache.CacheControl;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.model.CatalogDef;
import org.eclipse.daanse.olap.provider.api.spi.ContextHint;
import org.eclipse.daanse.olap.provider.api.spi.HierarchyRef;
import org.eclipse.daanse.olap.provider.api.spi.LevelRef;
import org.eclipse.daanse.olap.provider.api.spi.MemberRef;
import org.eclipse.daanse.olap.provider.api.spi.MemberSource;
import org.eclipse.daanse.olap.provider.api.spi.MemberSpec;
import org.eclipse.daanse.olap.provider.api.spi.QueryContext;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

/**
 * Members forgotten while they are being read.
 *
 * <p>A reading begun before the forgetting keeps the list it was given: the members it holds stay the
 * objects they are, because a result already standing on them would otherwise change under its reader. A
 * member looked up anew afterwards is read anew, and a child the source has dropped by then is gone -- the
 * old member object keeps its own list, which is the same promise seen from the other side.
 *
 * <pre>
 * Parent    children as the source gives them
 * P         B, a, c        -- and B, c after the dropping
 * </pre>
 *
 * The names are of both cases on purpose: whether two names count as the same is a rule that may be set
 * differently, and the forgetting must not depend on which rule was in force when the reading began.
 */
class ForgettingMembersWhileTheyAreReadTest {

    private static final CatalogDef CATALOG = Olap.catalog("Shop")
            .cube("Sales", c -> c
                    .dimension("Geo", d -> d.hierarchy(h -> h.allMember("All Geo").level("Country")
                            .level("City")))
                    .measure("Amount"))
            .build();

    /** A source that may be held in the middle of a reading and may drop one city. */
    private static final class Held implements MemberSource {

        private final MemberSource behind;
        private final CountDownLatch reached = new CountDownLatch(1);
        private final CountDownLatch released = new CountDownLatch(1);
        private volatile boolean holding;
        private volatile String dropped;

        Held(MemberSource behind) {
            this.behind = behind;
        }

        private void holdOnce() {
            if (holding) {
                holding = false;
                reached.countDown();
                try {
                    released.await(10, TimeUnit.SECONDS);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                }
            }
        }

        private boolean kept(MemberSpec member) {
            return dropped == null || !dropped.equals(member.effectiveName());
        }

        @Override
        public List<MemberSpec> roots(HierarchyRef hierarchy, ContextHint hint, QueryContext context) {
            return behind.roots(hierarchy, hint, context).stream().filter(this::kept).toList();
        }

        @Override
        public Map<MemberRef, List<MemberSpec>> children(List<MemberRef> parents, ContextHint hint,
                QueryContext context) {
            // The answer is made first and handed over afterwards: the world may change while it waits,
            // which is exactly the moment this test is about.
            Map<MemberRef, List<MemberSpec>> found = behind.children(parents, hint, context);
            Map<MemberRef, List<MemberSpec>> answer = found.entrySet().stream()
                    .collect(Collectors.toMap(Map.Entry::getKey,
                            entry -> entry.getValue().stream().filter(this::kept).toList()));
            holdOnce();
            return answer;
        }

        @Override
        public Optional<List<PlacedMember>> levelMembers(LevelRef level,
                ContextHint hint, QueryContext context) {
            return behind.levelMembers(level, hint, context)
                    .map(found -> found.stream().filter(placed -> kept(placed.member())).toList());
        }
    }

    private static World world() {
        return World.of(CATALOG, store -> store.members("Geo").add("P", "B").add("P", "a").add("P", "c"))
                .membersThrough(Held::new);
    }

    private static List<String> namesOf(List<? extends Member> members) {
        return members.stream().map(Member::getName).toList();
    }

    /** The reading keeps its list, and what is read afterwards is read anew without the dropped child. */
    @Test
    @Timeout(60)
    void theReadingKeepsItsListAndLaterOnesSeeTheNewState() throws Exception {
        try (World probe = world()) {
            Held source = probe.memberSource(Held.class);
            Member parent = probe.member("[Geo].[Geo].[P]");
            AtomicReference<List<String>> read = new AtomicReference<>();

            source.holding = true;
            Thread reader = new Thread(() -> read.set(namesOf(probe.reader().getMemberChildren(parent))),
                    "member-reader");
            reader.start();

            assertThat(source.reached.await(10, TimeUnit.SECONDS)).isTrue();
            source.dropped = "a";
            Thread forgetter = new Thread(() -> {
                CacheControl control = probe.connection().getCacheControl(null);
                control.flush(control.createMemberSet(parent, true));
            }, "forgetter");
            forgetter.start();
            source.released.countDown();

            reader.join(30_000);
            forgetter.join(30_000);
            assertThat(reader.isAlive()).as("the reading ended").isFalse();
            assertThat(forgetter.isAlive()).as("the forgetting ended").isFalse();

            assertThat(read.get()).as("the reading kept the list it was given").containsExactly("B", "a", "c");
            assertThat(namesOf(probe.reader().getMemberChildren(parent)))
                    .as("the member that was read keeps its own list").containsExactly("B", "a", "c");
            assertThat(namesOf(probe.reader().getMemberChildren(probe.member("[Geo].[Geo].[P]"))))
                    .as("a member looked up anew is read anew").containsExactly("B", "c");
        }
    }

    /** Without a dropping, a forgetting during a reading changes nothing a reader can see. */
    @Test
    @Timeout(60)
    void withoutADroppingNothingChanges() throws Exception {
        try (World probe = world()) {
            Held source = probe.memberSource(Held.class);
            Member parent = probe.member("[Geo].[Geo].[P]");

            source.holding = true;
            Thread reader = new Thread(() -> probe.reader().getMemberChildren(parent), "member-reader");
            reader.start();
            assertThat(source.reached.await(10, TimeUnit.SECONDS)).isTrue();
            CacheControl control = probe.connection().getCacheControl(null);
            Thread forgetter = new Thread(() -> control.flush(control.createMemberSet(parent, true)),
                    "forgetter");
            forgetter.start();
            source.released.countDown();
            reader.join(30_000);
            forgetter.join(30_000);

            assertThat(namesOf(probe.reader().getMemberChildren(parent))).containsExactly("B", "a", "c");
        }
    }
}
