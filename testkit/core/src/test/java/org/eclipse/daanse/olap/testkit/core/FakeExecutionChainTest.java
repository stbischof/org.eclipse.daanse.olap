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

import org.eclipse.daanse.olap.api.ContextConfig;
import org.eclipse.daanse.olap.api.execution.Execution;
import org.eclipse.daanse.olap.api.execution.QueryCanceledException;
import org.junit.jupiter.api.Test;

class FakeExecutionChainTest {

    @Test
    void theConfigIsReachedFromTheEvaluatorAlongTheWholeChain() {
        FakeEvaluator evaluator = Fake.evaluator().config("checkCancelOrTimeoutInterval", 1000).build();

        int interval = evaluator.getQuery().getStatement().getCurrentExecution().getDaanseStatement()
                .getDaanseConnection().getContext().getConfig().checkCancelOrTimeoutInterval();

        assertThat(interval).isEqualTo(1000);
        assertThat(evaluator.getQuery().getConnection()).isSameAs(evaluator.chain().connection());
    }

    @Test
    void anUnsetValueIsRefusedWithTheWayToSetIt() {
        ContextConfig config = Fake.evaluator().buildChain().config();

        assertThatThrownBy(config::iterationLimit).isInstanceOf(UnsupportedOperationException.class)
                .hasMessageContaining("ContextConfig.iterationLimit is not configured")
                .hasMessageContaining("config(\"iterationLimit\", value)");
    }

    @Test
    void unknownKeysAndWrongTypesAreRejectedWhenConfigured() {
        ExecutionChainBuilder builder = Fake.evaluator();

        assertThatThrownBy(() -> builder.config("iterationLimt", 3)).isInstanceOf(IllegalArgumentException.class)
                .hasMessage("ContextConfig has no setting named iterationLimt");
        assertThatThrownBy(() -> builder.config("iterationLimit", "three"))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("needs a Integer");
    }

    @Test
    void numbersAreWidenedAndDefaultsFillTheRest() {
        ContextConfig defaults = Fake.evaluator().config("iterationLimit", 7).buildChain().config();
        ContextConfig config = Fake.evaluator().config("executeDuration", 5).defaults(defaults).buildChain()
                .config();

        assertThat(config.executeDuration()).isEqualTo(5L);
        assertThat(config.iterationLimit()).isEqualTo(7);
    }

    @Test
    void aSettingChangedWhileRunningIsReadAtOnce() {
        FakeExecutionChain chain = Fake.evaluator().config("maxConstraints", 10).buildChain();

        chain.configure("maxConstraints", 20);

        assertThat(chain.config().maxConstraints()).isEqualTo(20);
    }

    @Test
    void theExecutionLetsTheGivenNumberOfChecksPassAndCountsThem() {
        FakeExecutionChain chain = Fake.evaluator().cancelAfterChecks(2).buildChain();
        Execution execution = chain.execution();

        execution.checkCancelOrTimeout();
        execution.checkCancelOrTimeout();

        assertThat(execution.isCancelOrTimeout()).isTrue();
        assertThatThrownBy(execution::checkCancelOrTimeout).isInstanceOf(QueryCanceledException.class)
                .hasMessage("canceled by the fake execution at check 3");
        assertThat(chain.checkCount()).isEqualTo(3);
    }

    @Test
    void withoutCancellationEveryCheckPasses() {
        FakeExecutionChain chain = Fake.evaluator().buildChain();

        chain.execution().checkCancelOrTimeout();

        assertThat(chain.execution().isCancelOrTimeout()).isFalse();
        assertThat(chain.checkCount()).isEqualTo(1);
    }

    @Test
    void aFakeCubeLendsItsCatalogReaderWhichKnowsTheChainContext() {
        FakeCube sales = Fake.cube("Sales").measures("Amount")
                .hierarchy(Fake.hierarchy("Geo").level("City").members("A")).build();
        FakeExecutionChain chain = Fake.evaluator().cube(sales).buildChain();

        assertThat(chain.evaluator().getCatalogReader()).isSameAs(sales.catalogReader());
        assertThat(chain.evaluator().getCatalogReader().getContext()).isSameAs(chain.context());
        assertThat(chain.query().getCube()).isSameAs(sales);
    }

    @Test
    void aMissingLinkNamesTheBuilderOption() {
        FakeExecutionChain chain = Fake.evaluator().buildChain();

        assertThatThrownBy(() -> chain.query().getCube()).hasMessageContaining("Fake.evaluator().cube(..)");
        assertThatThrownBy(() -> chain.statement().executeQuery("SELECT"))
                .isInstanceOf(UnsupportedOperationException.class)
                .hasMessage("Statement.executeQuery is not answered by the fake statement");
    }
}
