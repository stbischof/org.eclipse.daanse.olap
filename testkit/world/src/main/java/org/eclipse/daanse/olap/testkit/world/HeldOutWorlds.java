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
package org.eclipse.daanse.olap.testkit.world;

/**
 * The worlds of the topic {@value #TOPIC} (and of every topic below it) are a test a model is measured on, never
 * material to learn from: every export of the worlds -- their lines, their tags, their model files -- leaves them out.
 * With {@code -D}{@value #PROPERTY}{@code =only} an export holds those worlds alone, as the test.
 */
public final class HeldOutWorlds {

    /** The switch that turns an export to the held-out worlds alone. */
    public static final String PROPERTY = "daanse.worldledger.heldout";

    /** The topic of the held-out worlds. */
    public static final String TOPIC = "held-out";

    private HeldOutWorlds() {
    }

    /** Whether a world of that topic is held out; a world without a topic is not. */
    public static boolean heldOut(String topic) {
        return topic != null && (topic.equals(TOPIC) || topic.startsWith(TOPIC + "/"));
    }

    /** Whether the export holds the held-out worlds alone ({@value #PROPERTY}{@code =only}). */
    public static boolean only() {
        String value = System.getProperty(PROPERTY);
        if (value == null || value.isBlank()) {
            return false;
        }
        if (!value.strip().equals("only")) {
            throw new IllegalArgumentException(PROPERTY + " knows only the value 'only', not '" + value + "'");
        }
        return true;
    }

    /** Whether an export writes a world of that topic: the others by default, the held-out ones alone with the switch. */
    public static boolean exported(String topic) {
        return heldOut(topic) == only();
    }
}
