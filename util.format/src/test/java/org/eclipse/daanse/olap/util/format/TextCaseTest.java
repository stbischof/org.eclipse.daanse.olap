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
package org.eclipse.daanse.olap.util.format;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Locale;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;

/**
 * The text formats &gt; and &lt; change case the same way whatever the default locale of the JVM.
 */
@Isolated("sets the default locale of the JVM")
class TextCaseTest {

    @Test
    void underATurkishDefaultLocaleAnIStaysAnI() {
        Locale before = Locale.getDefault();
        try {
            Locale.setDefault(Locale.forLanguageTag("tr-TR"));
            assertThat(new Format(">", Locale.US).format("iii")).isEqualTo("III");
            assertThat(new Format("<", Locale.US).format("III")).isEqualTo("iii");
        } finally {
            Locale.setDefault(before);
        }
    }
}
