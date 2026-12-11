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
 *   SmartCity Jena - initial
 *   Stefan Bischof (bipolis.org) - initial
 */
package org.eclipse.daanse.olap.xmla.connector.execute;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** The token a refusal of an unparsable statement names: the one that begins where the parse stopped. */
class TheTokenAParseStoppedAtTest {

    @Test
    void aBracketedNameIsOneTokenAlsoWithADoubledBracket() {
        assertThat(OlapExecute.tokenAt("FROM [Shop]]s] x", 1, 6)).as("the token").contains("[Shop]]s]");
    }

    @Test
    void aWordAndANumberAreOneTokenEach() {
        assertThat(OlapExecute.tokenAt("SELEC 12.5", 1, 1)).as("the word").contains("SELEC");
        assertThat(OlapExecute.tokenAt("SELEC 12.5", 1, 7)).as("the number").contains("12.5");
    }

    @Test
    void aQuotedTextIsOneToken() {
        assertThat(OlapExecute.tokenAt("AS 'a b' x", 1, 4)).as("the token").contains("'a b'");
    }

    @Test
    void aSignIsOneOrTwoCharacters() {
        assertThat(OlapExecute.tokenAt("a <> b", 1, 3)).as("two characters").contains("<>");
        assertThat(OlapExecute.tokenAt("{ ) }", 1, 3)).as("one character").contains(")");
    }

    @Test
    void theLineIsCountedFromOne() {
        assertThat(OlapExecute.tokenAt("SELECT\r\nFROM x", 2, 1)).as("the token").contains("FROM");
    }

    @Test
    void aPlacePastTheTextOrOnASpaceHasNoToken() {
        assertThat(OlapExecute.tokenAt("FROM", 1, 5)).as("past the line").isEmpty();
        assertThat(OlapExecute.tokenAt("FROM", 2, 1)).as("past the text").isEmpty();
        assertThat(OlapExecute.tokenAt("A B", 1, 2)).as("on a space").isEmpty();
    }
}
