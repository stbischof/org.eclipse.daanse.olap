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

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.eclipse.daanse.olap.testkit.result.FakeResult.axis;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;

import java.lang.reflect.Proxy;

import org.eclipse.daanse.olap.api.element.Member;
import org.junit.jupiter.api.Test;
import org.opentest4j.AssertionFailedError;

/** A member on an axis is checked for what it says about its own visibility. */
class MemberVisibilityAssertTest {

    private static final Member HIDDEN = hidden(Shop.JENA);

    private static Member hidden(Member member) {
        return (Member) Proxy.newProxyInstance(MemberVisibilityAssertTest.class.getClassLoader(),
                new Class<?>[] { Member.class },
                (proxy, method, args) -> "isVisible".equals(method.getName()) ? Boolean.FALSE
                        : method.invoke(member, args));
    }

    private static FakeResult cities() {
        return FakeResult.of(axis(Shop.AMOUNT), axis(Shop.BERLIN, HIDDEN)).cells(FakeCell.value(10),
                FakeCell.value(20));
    }

    @Test
    void aVisibleMemberPassesIsVisibleAndFailsIsNotVisible() {
        assertThatMdx(cities()).rows().position(0).member("Store").isVisible();

        assertThatThrownBy(() -> assertThatMdx(cities()).rows().position(0).member("Store").isNotVisible())
                .isInstanceOf(AssertionFailedError.class)
                .hasMessageContaining("ROWS position 0 Store ([Store].[Store].[Berlin]): expected visible false "
                        + "but was true");
    }

    @Test
    void aHiddenMemberPassesIsNotVisibleAndFailsIsVisible() {
        assertThatMdx(cities()).rows().position(1).member("Store").isNotVisible();

        assertThatThrownBy(() -> assertThatMdx(cities()).rows().position(1).member("Store").isVisible())
                .isInstanceOf(AssertionFailedError.class)
                .hasMessageContaining("expected visible true but was false");
    }
}
