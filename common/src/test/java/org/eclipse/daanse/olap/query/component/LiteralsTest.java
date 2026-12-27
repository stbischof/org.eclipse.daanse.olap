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
package org.eclipse.daanse.olap.query.component;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

import org.eclipse.daanse.olap.api.DataType;
import org.eclipse.daanse.olap.api.calc.Calc;
import org.eclipse.daanse.olap.api.calc.compiler.ExpressionCompiler;
import org.eclipse.daanse.olap.api.query.Validator;
import org.eclipse.daanse.olap.common.Util;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/** A literal is its own value: it is written back as it was read, and neither validation nor compiling changes it. */
class LiteralsTest {

    @Nested
    class WhenTheTextIsEmpty {

        @Test
        void everyEmptyTextIsTheOneSharedLiteral() {
            assertThat(StringLiteralImpl.create("")).isSameAs(StringLiteralImpl.EMPTY_STRING_LITERAL)
                    .isSameAs(StringLiteralImpl.create(""));
            assertThat(StringLiteralImpl.create("a")).isNotSameAs(StringLiteralImpl.create("a"));
        }
    }

    @Nested
    class WhenThereIsNoTextAtAll {

        @Test
        @Disabled("Expected: create(null) is turned down at once with a message that says a literal needs a"
                + " text. Today it hands out a literal whose value is null and the first unparse throws a"
                + " NullPointerException out of org.eclipse.daanse.olap.common.Util.quoteForMdx.")
        void theLiteralIsTurnedDownWithAMessage() {
            assertThatThrownBy(() -> StringLiteralImpl.create(null)).hasMessageContaining("text");
        }
    }

    @Nested
    class WhenALiteralIsWrittenBack {

        @Test
        void aTextGetsDoubleQuotesAndDoublesTheOnesInside() {
            assertThat(Util.unparse(StringLiteralImpl.create("a\"b"))).isEqualTo("\"a\"\"b\"");
            assertThat(Util.unparse(StringLiteralImpl.create("plain"))).isEqualTo("\"plain\"");
        }

        @Test
        void aSymbolIsWrittenWithoutAnyQuotes() {
            assertThat(Util.unparse(SymbolLiteralImpl.create("ASC"))).isEqualTo("ASC");
        }
    }

    @Nested
    class WhenALiteralIsValidatedOrCopied {

        @Test
        void theSameInstanceComesBackAndTheValidatorIsNeverAsked() {
            Validator validator = mock(Validator.class);
            StringLiteralImpl text = StringLiteralImpl.create("a\"b");
            AbstractLiteralImpl<String> symbol = SymbolLiteralImpl.create("ASC");

            assertThat(text.accept(validator)).isSameAs(text);
            assertThat(text.cloneExp()).isSameAs(text);
            assertThat(symbol.accept(validator)).isSameAs(symbol);
            assertThat(symbol.cloneExp()).isSameAs(symbol);
            verifyNoInteractions(validator);
        }
    }

    @Nested
    class WhenALiteralIsCompiled {

        @Test
        void theCalcIsTheValueItselfAndTheCompilerIsNeverAsked() {
            ExpressionCompiler compiler = mock(ExpressionCompiler.class);

            Calc<?> ofText = StringLiteralImpl.create("a\"b").accept(compiler);
            Calc<?> ofSymbol = SymbolLiteralImpl.create("ASC").accept(compiler);

            assertThat(ofText.evaluate(null)).isEqualTo("a\"b");
            assertThat(ofSymbol.evaluate(null)).isEqualTo("ASC");
            verifyNoInteractions(compiler);
        }
    }

    @Nested
    class WhenALiteralIsAskedWhatItIs {

        @Test
        void aTextSaysStringAndASymbolSaysSymbol() {
            assertThat(StringLiteralImpl.create("a").getCategory()).isEqualTo(DataType.STRING);
            assertThat(SymbolLiteralImpl.create("ASC").getCategory()).isEqualTo(DataType.SYMBOL);
        }
    }
}
