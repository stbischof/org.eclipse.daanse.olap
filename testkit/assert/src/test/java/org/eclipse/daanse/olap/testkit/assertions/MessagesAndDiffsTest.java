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
package org.eclipse.daanse.olap.testkit.assertions;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.util.stream.Collectors;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;
import org.opentest4j.AssertionFailedError;

/**
 * The messages a failing assertion gives and the side-by-side diff inside them.
 */
class MessagesAndDiffsTest {

    private static final String NL = System.lineSeparator();

    @Test
    void aMismatchNamesWhatTheSubjectAndTheDiffAndCarriesBothValues() {
        AssertionFailedError error = AssertionMessages.mismatch("the axis", "query", "SELECT ...", "a", "b", "  more  ");
        String message = error.getMessage();
        assertTrue(message.startsWith("the axis did not match" + NL + "query:" + NL + "SELECT ..." + NL + NL), message);
        assertTrue(message.endsWith(NL + "  more" + NL), message);
        assertEquals("a", error.getExpected().getStringRepresentation());
        assertEquals("b", error.getActual().getStringRepresentation());
        assertFalse(AssertionMessages.mismatch("x", "s", "t", "a", "b").getMessage().contains("more"));
        assertTrue(AssertionMessages.mismatch("x", "s", "t", null, "b").getMessage().contains("<null>"));
        IllegalStateException cause = new IllegalStateException("why");
        assertSame(cause, AssertionMessages.failed("m", "e", "a", cause).getCause());
    }

    @Test
    void equalTextsGiveNoDiffAndChangedLinesArePairedWithTheirNumbers() {
        assertEquals("", TextGridDiff.render("a\nb", "a\nb"));
        String diff = TextGridDiff.render("a\nb\nc", "a\nx\nc");
        String[] lines = diff.split(NL);
        assertEquals(3, lines.length, diff);
        assertTrue(lines[0].contains("a | a"), diff);
        assertTrue(lines[1].startsWith("2 b ≠ x 2"), diff);
        String uneven = TextGridDiff.render("a\nb\nc", "a\nc");
        assertTrue(uneven.lines().anyMatch(line -> line.startsWith("2 b ≠") && line.strip().endsWith("≠")), uneven);
    }

    @Test
    void longEqualRunsAreCollapsedAndLongLinesAreCut() {
        String many = IntStream.range(0, 20).mapToObj(Integer::toString).collect(Collectors.joining("\n"));
        String diff = TextGridDiff.render(many + "\nend", many + "\nEND");
        assertTrue(diff.contains("... (16 matching lines omitted) ..."), diff);
        String longLine = "x".repeat(100);
        String cut = TextGridDiff.render(longLine + "a", longLine.substring(0, 50));
        assertTrue(cut.contains("…"), cut);
    }

    /**
     * One line put in front of many equal ones: below 4 000 000 cells the alignment finds the insertion and folds
     * the equal rest; above, the lines are paired by index, every pair differs and nothing is folded.
     */
    @Test
    void aboveFourMillionCellsTheLinesArePairedByIndex() {
        String small = IntStream.range(0, 1000).mapToObj(i -> "line " + i).collect(Collectors.joining("\n"));
        String aligned = TextGridDiff.render(small, "new\n" + small);
        assertTrue(aligned.contains("matching lines omitted"), "aligned below the limit");

        String big = IntStream.range(0, 2001).mapToObj(i -> "line " + i).collect(Collectors.joining("\n"));
        String paired = TextGridDiff.render(big, "new\n" + big);
        assertTrue(!paired.contains("matching lines omitted"), "paired by index above the limit");
    }

    @Test
    void aDifferenceThatWouldLookEqualIsMadeVisible() {
        String endings = TextGridDiff.render("a\r\nb", "a\nb");
        assertTrue(endings.contains("the line endings differ: expected CRLF, actual LF"), endings);
        String spaces = TextGridDiff.render("a  ", "a");
        assertTrue(spaces.contains("a··"), spaces);
        String far = "y".repeat(90);
        String beyond = TextGridDiff.render(far + "A", far + "B");
        assertTrue(beyond.contains("A") && beyond.contains("B"), beyond);
    }
}
