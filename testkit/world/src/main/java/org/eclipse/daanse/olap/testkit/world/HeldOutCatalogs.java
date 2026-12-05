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

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The catalogs a model is measured on stay out of everything written for its training: a text of a world drops each
 * sentence that names one of them, and with it the names of their members that sentence brings. The sources keep the
 * sentences; they say where a behaviour was seen.
 */
public final class HeldOutCatalogs {

    private static final Pattern NAMED = Pattern.compile("(?i)food ?mart|steel ?wheels");
    private static final Pattern PRE = Pattern.compile("(?s)<pre>.*?</pre>");

    private HeldOutCatalogs() {
    }

    /** Whether the text names a held-out catalog. */
    public static boolean named(String text) {
        return text != null && NAMED.matcher(text).find();
    }

    /** The text without the sentences that name a held-out catalog; a {@code <pre>} block stays whole. */
    public static String without(String text) {
        if (!named(text)) {
            return text;
        }
        StringBuilder kept = new StringBuilder();
        Matcher pre = PRE.matcher(text);
        int at = 0;
        while (pre.find()) {
            kept.append(sentencesWithout(text.substring(at, pre.start()))).append(pre.group());
            at = pre.end();
        }
        kept.append(sentencesWithout(text.substring(at)));
        return kept.toString().replaceAll("\n{3,}", "\n\n").strip();
    }

    /** Each sentence ends at a stop before white space; the white space before a dropped one stays. */
    private static String sentencesWithout(String part) {
        StringBuilder kept = new StringBuilder();
        for (String sentence : part.split("(?<=[.!?])(?=\\s)")) {
            if (!named(sentence)) {
                kept.append(sentence);
            } else if (sentence.startsWith("\n\n") || kept.isEmpty()) {
                kept.append(sentence, 0, sentence.length() - sentence.stripLeading().length());
            }
        }
        return kept.toString();
    }
}
