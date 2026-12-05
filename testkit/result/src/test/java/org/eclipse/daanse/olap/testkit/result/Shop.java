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

import static org.eclipse.daanse.olap.testkit.result.FakeResult.axis;

import org.eclipse.daanse.olap.testkit.core.Fake;
import org.eclipse.daanse.olap.testkit.core.FakeHierarchy;
import org.eclipse.daanse.olap.testkit.core.FakeMember;

/**
 * Small fake results over a shop: two measures, three cities, two years and a weekly hierarchy of time, for
 * example {@code Shop.twoByTwo()}.
 *
 * <pre>
 *          Amount                    Margin
 * Berlin   10 ("10.00", #,##0.00)    0.25 ("0.25")
 * Jena     (empty)                   #ERR Division by zero
 * </pre>
 */
final class Shop {

    static final FakeHierarchy STORE = Fake.hierarchy("Store").level("City").members("Berlin", "Jena", "Paris")
            .build();
    static final FakeHierarchy MEASURES = Fake.measures("Amount", "Margin");
    static final FakeHierarchy TIME = Fake.hierarchy("Time").level("Year").members("2024", "2025").build();
    static final FakeHierarchy WEEKLY = Fake.hierarchy("Time", "Weekly").level("Week").members("W01", "W02")
            .build();

    static final FakeMember BERLIN = STORE.member("Berlin");
    static final FakeMember JENA = STORE.member("Jena");
    static final FakeMember PARIS = STORE.member("Paris");
    static final FakeMember AMOUNT = MEASURES.member("Amount");
    static final FakeMember MARGIN = MEASURES.member("Margin");
    static final FakeMember Y2024 = TIME.member("2024");
    static final FakeMember Y2025 = TIME.member("2025");
    static final FakeMember W01 = WEEKLY.member("W01");
    static final FakeMember W02 = WEEKLY.member("W02");

    private Shop() {
    }

    static FakeResult twoByTwo() {
        return FakeResult.of(axis(AMOUNT, MARGIN), axis(BERLIN, JENA)).cells(
                FakeCell.value(10, "10.00").formatString("#,##0.00").with("FORE_COLOR", "255")
                        .with("FONT_FLAGS", 5).with("LANGUAGE", 1031),
                FakeCell.value(0.25, "0.25"), FakeCell.empty().formatString("#,##0.00"),
                FakeCell.error("Division by zero"));
    }

    static FakeResult threeAxes() {
        return FakeResult.of(axis(AMOUNT), axis(BERLIN, JENA), axis(Y2024, Y2025)).cells(FakeCell.value(10),
                FakeCell.value(20), FakeCell.value(30), FakeCell.empty());
    }
}
