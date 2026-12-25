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

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * A segment cache over a map that inherits every default method of the
 * interface, so that a test has something to run the cache contract against,
 * for example {@code MapSegmentCache.anEmptyCache().put(header, body)}.
 */
public class MapSegmentCache implements SegmentCache {

    private final Map<SegmentHeader, SegmentBody> entries = new LinkedHashMap<>();
    private final List<SegmentCacheListener> listeners = new CopyOnWriteArrayList<>();
    private final boolean theBodyVanishesWhenItIsRead;
    private boolean everyFurtherPutFails;
    private boolean tornDown;

    private MapSegmentCache(boolean theBodyVanishesWhenItIsRead) {
        this.theBodyVanishesWhenItIsRead = theBodyVanishesWhenItIsRead;
    }

    /** A cache that serves what was put into it. */
    public static MapSegmentCache anEmptyCache() {
        return new MapSegmentCache(false);
    }

    /** A cache that evicts an entry the moment it is read, so a following remove finds nothing. */
    public static MapSegmentCache aCacheThatLosesTheBodyWhenItIsRead() {
        return new MapSegmentCache(true);
    }

    /** From here on the store is full: every write is refused, reads keep working. */
    public synchronized void theStoreRunsFull() {
        everyFurtherPutFails = true;
    }

    @Override
    public synchronized SegmentBody get(SegmentHeader header) {
        if (tornDown) {
            return null;
        }
        SegmentBody body = entries.get(header);
        if (body != null && theBodyVanishesWhenItIsRead) {
            entries.remove(header);
        }
        return body;
    }

    @Override
    public synchronized List<SegmentHeader> getSegmentHeaders() {
        return tornDown ? List.of() : List.copyOf(entries.keySet());
    }

    @Override
    public boolean put(SegmentHeader header, SegmentBody body) {
        synchronized (this) {
            if (tornDown || everyFurtherPutFails) {
                return false;
            }
            entries.put(header, body);
        }
        announce(header, SegmentCacheListener.SegmentCacheEvent.EventType.ENTRY_CREATED, true);
        return true;
    }

    @Override
    public boolean remove(SegmentHeader header) {
        boolean removed;
        synchronized (this) {
            removed = !tornDown && entries.remove(header) != null;
        }
        if (removed) {
            announce(header, SegmentCacheListener.SegmentCacheEvent.EventType.ENTRY_DELETED, true);
        }
        return removed;
    }

    @Override
    public synchronized void tearDown() {
        tornDown = true;
        entries.clear();
        listeners.clear();
    }

    @Override
    public void addListener(SegmentCacheListener listener) {
        listeners.add(listener);
    }

    @Override
    public void removeListener(SegmentCacheListener listener) {
        listeners.remove(listener);
    }

    /** Tells the listeners that another node deleted the entry, without touching this map. */
    public void announceThatAnotherNodeDeleted(SegmentHeader header) {
        announce(header, SegmentCacheListener.SegmentCacheEvent.EventType.ENTRY_DELETED, false);
    }

    private void announce(SegmentHeader header, SegmentCacheListener.SegmentCacheEvent.EventType type,
            boolean local) {
        Event event = new Event(type, header, local);
        for (SegmentCacheListener listener : new ArrayList<>(listeners)) {
            listener.handle(event);
        }
    }

    private record Event(SegmentCacheListener.SegmentCacheEvent.EventType type, SegmentHeader source, boolean local)
            implements SegmentCacheListener.SegmentCacheEvent {

        @Override
        public EventType getEventType() {
            return type;
        }

        @Override
        public SegmentHeader getSource() {
            return source;
        }

        @Override
        public boolean isLocal() {
            return local;
        }
    }
}
