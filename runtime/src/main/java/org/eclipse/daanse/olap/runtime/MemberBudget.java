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
package org.eclipse.daanse.olap.runtime;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.IntSupplier;

import org.eclipse.daanse.olap.api.query.component.Query;
import org.eclipse.daanse.olap.util.MemoryWatch;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * How many members the loaders of one catalog may hold: the hierarchies asked for longest ago are forgotten
 * once the members all loaders hold together pass the limit ({@code ContextConfig.memberListCacheMaxWeight}),
 * and every idle loader is forgotten under memory pressure. A forgotten hierarchy is read again when next
 * asked for.
 *
 * <p>The budget is enforced when a query has ended, not while it reads: a query sees one tree per hierarchy,
 * as with a member flush ({@code CacheControl.flush(MemberSet)}), which is the contract a forget keeps -- a
 * member a result holds stays that object and is {@code equals} to the one read again. A loader that is
 * loading right now (another query) is never forgotten; it is passed over.
 */
public final class MemberBudget {

    private static final Logger LOGGER = LoggerFactory.getLogger(MemberBudget.class);

    private final IntSupplier limit;
    /** The loaders in the order they were last asked, the oldest first. */
    private final Map<MemberLoader, Boolean> loaders = new LinkedHashMap<>(16, 0.75f, true);
    private final AtomicLong forgottenByBudget = new AtomicLong();
    private final AtomicLong forgottenUnderPressure = new AtomicLong();
    /** Held here: the memory watch holds reliefs weakly, so the budget keeps its own alive as long as it lives. */
    private final Runnable relief = this::forgetIdle;

    /** @param limit the members all loaders of the catalog may hold; zero or less holds without a limit */
    public MemberBudget(IntSupplier limit) {
        this.limit = limit;
        MemoryWatch.relieveUnderPressure(relief);
    }

    synchronized void register(MemberLoader loader) {
        loaders.put(loader, Boolean.TRUE);
    }

    /** The loader was asked: it is the newest now. */
    synchronized void touched(MemberLoader loader) {
        loaders.get(loader);
    }

    /** The members all loaders hold. */
    public synchronized long loaded() {
        long sum = 0;
        for (MemberLoader loader : loaders.keySet()) {
            sum += loader.loaded();
        }
        return sum;
    }

    /**
     * Forgets the hierarchies asked for longest ago until the members held are within the limit; a loader that is
     * loading is passed over. Called when a query has ended.
     */
    public void enforce() {
        int max = limit.getAsInt();
        if (max <= 0) {
            return;
        }
        List<MemberLoader> oldestFirst;
        synchronized (this) {
            oldestFirst = new ArrayList<>(loaders.keySet());
        }
        long held = loaded();
        for (MemberLoader loader : oldestFirst) {
            if (held <= max) {
                return;
            }
            long members = loader.loaded();
            if (members > 0 && loader.tryForget()) {
                held -= members;
                forgottenByBudget.incrementAndGet();
                LOGGER.debug("member budget: forgot {} ({} members), {} of {} held", loader.hierarchyName(),
                        members, held, max);
            }
        }
    }

    /** Forgets every loader that is not loading; what memory pressure asks for. */
    public void forgetIdle() {
        List<MemberLoader> all;
        synchronized (this) {
            all = new ArrayList<>(loaders.keySet());
        }
        for (MemberLoader loader : all) {
            if (loader.loaded() > 0 && loader.tryForget()) {
                forgottenUnderPressure.incrementAndGet();
            }
        }
        LOGGER.debug("member budget: memory pressure, idle loaders forgotten");
    }

    /** How many hierarchies the limit made forget. */
    public long forgottenByBudget() {
        return forgottenByBudget.get();
    }

    /** How many hierarchies memory pressure made forget. */
    public long forgottenUnderPressure() {
        return forgottenUnderPressure.get();
    }

    /** Enforces the budget of the catalog the query ran on, if it is a runtime catalog. */
    public static void enforceAfter(Query query) {
        if (query != null && query.getCube() != null
                && query.getCube().getCatalog() instanceof RuntimeCatalog catalog && catalog.memberBudget() != null) {
            catalog.memberBudget().enforce();
        }
    }
}
