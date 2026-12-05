/*
 * Copyright (c) 2026 Contributors to the Eclipse Foundation.
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 */
package org.eclipse.daanse.olap.testkit.core;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.eclipse.daanse.olap.api.evaluator.Evaluator;
import org.junit.jupiter.api.Test;

class EvaluatorsTest {

    @Test
    void aTokenRefusesEveryQuestionByName() {
        Evaluator token = Evaluators.token();

        assertThatThrownBy(token::getCube).isInstanceOf(UnsupportedOperationException.class)
                .hasMessage("Evaluator.getCube is not answered by Evaluators.token(), which is only passed through");
        assertThatThrownBy(() -> token.setNonEmpty(true)).hasMessageContaining("Evaluator.setNonEmpty");
    }

    @Test
    void aTokenIsEqualOnlyToItself() {
        Evaluator token = Evaluators.token();

        assertThat(token).isEqualTo(token).isNotEqualTo(Evaluators.token());
        assertThat(token).hasToString("Evaluators.token(), which is only passed through");
    }
}
