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
 */
package org.eclipse.daanse.olap.api.tabular;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class TabularFormatsTest {

    @Test
    void namedNumberFormatsAreTheDotNetFormatsTheyStandFor() {
        assertThat(TabularFormats.of("Currency")).hasValue("\\$#,0.00;(\\$#,0.00);\\$#,0.00");
        assertThat(TabularFormats.of("currency")).hasValue("\\$#,0.00;(\\$#,0.00);\\$#,0.00");
        assertThat(TabularFormats.of("Standard")).hasValue("#,0.00");
        assertThat(TabularFormats.of("Percent")).hasValue("0.00%");
        assertThat(TabularFormats.of("Yes/No")).hasValue("\"Yes\";\"Yes\";\"No\"");
    }

    @Test
    void otherFormatsStay() {
        assertThat(TabularFormats.of("#,##0.00")).hasValue("#,##0.00");
        assertThat(TabularFormats.of("Short Date")).hasValue("Short Date");
    }

    @Test
    void generalNumberAndBlankAreNone() {
        assertThat(TabularFormats.of("General Number")).isEmpty();
        assertThat(TabularFormats.of(" ")).isEmpty();
        assertThat(TabularFormats.of(null)).isEmpty();
    }
}
