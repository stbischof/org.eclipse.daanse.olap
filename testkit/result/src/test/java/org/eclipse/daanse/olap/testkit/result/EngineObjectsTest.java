/*
 * Copyright (c) 2026 Contributors to the Eclipse Foundation.
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 */
package org.eclipse.daanse.olap.testkit.result;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;
import static org.eclipse.daanse.olap.testkit.result.FakeResult.axis;

import java.lang.reflect.Proxy;

import org.eclipse.daanse.olap.api.connection.Connection;
import org.eclipse.daanse.olap.api.result.Result;
import org.junit.jupiter.api.Test;

/** What a run hands out besides the snapshot: the result, its one cell and the member of the engine. */
class EngineObjectsTest {

    private Connection connectionTo(Result result) {
        return (Connection) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[] { Connection.class },
                (proxy, method, args) -> "execute".equals(method.getName()) ? result : null);
    }

    @Test
    void theRunHandsOutTheResultOfTheEngine() {
        FakeResult shop = Shop.twoByTwo();

        assertThat(MdxRun.on(connectionTo(shop)).mdx("SELECT").result()).isSameAs(shop);
    }

    @Test
    void aResultOfOneCellHandsOutThatCellAndAWiderResultSaysHowWideItIs() {
        FakeResult single = FakeResult.of(axis(Shop.AMOUNT)).cells(FakeCell.value(10));

        assertThat(MdxRun.on(connectionTo(single)).mdx("SELECT").onlyCell().getValue()).isEqualTo(10);

        assertThatIllegalStateException()
                .isThrownBy(() -> MdxRun.on(connectionTo(Shop.twoByTwo())).mdx("SELECT").onlyCell())
                .withMessageContaining("one cell").withMessageContaining("[2, 2] positions");
    }

    @Test
    void aMemberOfTheSnapshotHandsOutTheMemberOfTheEngine() {
        ResultView view = ResultView.of(Shop.twoByTwo());

        assertThat(view.axis(1).orElseThrow().position(0).members().get(0).member()).isSameAs(Shop.BERLIN);
        assertThat(view.axis(1).orElseThrow().position(1).members().get(0).member()).isNotSameAs(Shop.BERLIN);
    }

    @Test
    void aRunWithoutMdxSaysSoBeforeItAsksTheConnection() {
        assertThatIllegalStateException().isThrownBy(() -> MdxRun.on(connectionTo(Shop.twoByTwo())).result())
                .withMessageContaining("no MDX to run");
    }
}
