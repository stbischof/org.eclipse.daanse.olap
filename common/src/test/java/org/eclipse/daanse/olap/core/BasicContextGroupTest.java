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
package org.eclipse.daanse.olap.core;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;

import org.eclipse.daanse.olap.api.Context;
import org.junit.jupiter.api.Test;

/**
 * A context group holds the contexts whose names are unique in it: two of one name both fall out, and come
 * back one by one; the valid list is a snapshot; binding and unbinding at once loses nothing.
 */
class BasicContextGroupTest {

    static Context<?> named(String name) {
        Context<?> context = mock(Context.class);
        when(context.getName()).thenReturn(name);
        return context;
    }

    @Test
    void twoContextsOfOneNameBothFallOutAndUnbindingOneBringsTheOtherBack() {
        BasicContextGroup group = new BasicContextGroup();
        Context<?> a = named("A");
        Context<?> b1 = named("B");
        Context<?> b2 = named("B");
        group.bindContext(a);
        group.bindContext(b1);
        group.bindContext(b2);
        assertThat(group.getValidContexts()).containsExactly(a);

        group.unbindContext(b2);
        assertThat(group.getValidContexts()).containsExactly(a, b1);
    }

    @Test
    void theValidListIsAnUnchangeableSnapshot() {
        BasicContextGroup group = new BasicContextGroup();
        Context<?> a = named("A");
        group.bindContext(a);
        List<Context<?>> snapshot = group.getValidContexts();
        group.bindContext(named("C"));
        assertThat(snapshot).containsExactly(a);
        assertThatThrownBy(() -> snapshot.add(named("D"))).isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void bindingAndUnbindingAtOnceLosesNoContext() throws Exception {
        BasicContextGroup group = new BasicContextGroup();
        Context<?> stays = named("stays");
        group.bindContext(stays);
        List<Context<?>> bound = new ArrayList<>();
        for (int i = 0; i < 32; i++) {
            bound.add(named("c" + i));
        }
        Context<?> goes = named("goes");
        group.bindContext(goes);
        CountDownLatch start = new CountDownLatch(1);
        List<Thread> threads = new ArrayList<>();
        for (Context<?> context : bound) {
            threads.add(Thread.ofPlatform().start(() -> {
                await(start);
                group.bindContext(context);
            }));
        }
        threads.add(Thread.ofPlatform().start(() -> {
            await(start);
            group.unbindContext(goes);
        }));
        start.countDown();
        for (Thread thread : threads) {
            thread.join();
        }

        assertThat(group.getValidContexts()).hasSize(33).contains(stays).containsAll(bound).doesNotContain(goes);
    }

    static void await(CountDownLatch latch) {
        try {
            latch.await();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
