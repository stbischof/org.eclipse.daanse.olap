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
package org.eclipse.daanse.olap.testkit.world;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Objects;

/**
 * A clock that stands still until a test moves it on, so that a deadline passes without anybody waiting,
 * for example {@code World.of(catalog, filling).clock(MovingClock.standingStill()).config("executeDuration", 500)}.
 */
public final class MovingClock extends Clock {

    private final ZoneId zone;
    private volatile Instant now;

    private MovingClock(Instant at, ZoneId zone) {
        this.now = Objects.requireNonNull(at, "at");
        this.zone = Objects.requireNonNull(zone, "zone");
    }

    /** A clock standing still at the moment it was made. */
    public static MovingClock standingStill() {
        return new MovingClock(Instant.now(), ZoneOffset.UTC);
    }

    /** A clock standing still at this moment. */
    public static MovingClock standingStillAt(Instant at) {
        return new MovingClock(at, ZoneOffset.UTC);
    }

    /** Moves the clock on, without any of it passing in reality. */
    public MovingClock moveOn(Duration by) {
        if (by.isNegative()) {
            throw new IllegalArgumentException("A clock moves on, not back; " + by + " is negative");
        }
        now = now.plus(by);
        return this;
    }

    @Override
    public Instant instant() {
        return now;
    }

    @Override
    public ZoneId getZone() {
        return zone;
    }

    @Override
    public Clock withZone(ZoneId other) {
        return new MovingClock(now, other);
    }

    @Override
    public String toString() {
        return "a clock standing still at " + now;
    }
}
