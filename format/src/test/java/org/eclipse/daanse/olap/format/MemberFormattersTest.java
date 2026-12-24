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
package org.eclipse.daanse.olap.format;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;

import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.element.MemberBase;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The member formatters that come with the engine: the time formatter, the default member formatter and the
 * property adapter over the default number formatter.
 */
class MemberFormattersTest {

    /** A member that answers its name and records which methods were asked. */
    static Member named(String name, List<String> asked) {
        return (Member) Proxy.newProxyInstance(Member.class.getClassLoader(), new Class<?>[] { Member.class },
                (proxy, method, args) -> {
                    asked.add(method.getName());
                    return switch (method.getName()) {
                    case "getName", "toString" -> name;
                    case "hashCode" -> name.hashCode();
                    case "equals" -> proxy == args[0];
                    default -> null;
                    };
                });
    }

    @ParameterizedTest
    @CsvSource({ "2020-01-15 10:30:00.0, 15-Jan-2020", "2020-01-15 00:00:00.0, 15-Jan-2020",
            "2020-01-15 15:00:00.0, 15-Jan-2020" })
    void theTimeFormatterShowsTheDayOfAMemberAtAnyHour(String name, String shown) {
        assertThat(new TimeMemberFormatter().format(named(name, new ArrayList<>()))).isEqualTo(shown);
    }

    @Test
    void noProductionClassFormatsWithAFixedTestPrefix() {
        assertThatThrownBy(() -> Class.forName("org.eclipse.daanse.olap.format.CellFormatterImpl"))
                .isInstanceOf(ClassNotFoundException.class);
    }

    @Test
    void theDefaultMemberFormatterRefusesAMemberOutsideTheBaseWithoutAskingItsCaption() {
        List<String> asked = new ArrayList<>();
        Member foreign = named("Berlin", asked);

        assertThatThrownBy(() -> new DefaultRolapMemberFormatter(new DefaultFormatter()).format(foreign))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("RolapMemberBase");
        assertThat(asked).doesNotContain("getCaption");
    }

    @Test
    void thePropertyAdapterFormatsTheValueWithoutExponentAndKeepsNull() {
        PropertyFormatterAdapter adapter = new PropertyFormatterAdapter(new DefaultFormatter());
        Member member = named("Berlin", new ArrayList<>());

        assertThat(adapter.format(member, null, 1.0E7)).isEqualTo("10000000");
        assertThat(adapter.format(member, null, null)).isNull();
    }

    /** A member of the member base with nothing but a caption value; it records when its caption is asked. */
    static final class CaptionOnly extends MemberBase {
        private final Object captionValue;
        final List<String> asked = new ArrayList<>();

        CaptionOnly(Object captionValue) {
            this.captionValue = captionValue;
        }

        @Override
        public String getName() {
            return "m";
        }

        @Override
        public void setName(String name) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void setProperty(String name, Object value) {
            throw new UnsupportedOperationException();
        }

        @Override
        public boolean isCalculatedInQuery() {
            return false;
        }

        @Override
        public Object getCaptionValue() {
            return captionValue;
        }

        @Override
        public String getCaption() {
            asked.add("getCaption");
            return super.getCaption();
        }

        @Override
        protected Logger getLogger() {
            return LoggerFactory.getLogger(CaptionOnly.class);
        }
    }

    @ParameterizedTest
    @CsvSource(nullValues = "null", value = { "1.0E7, 10000000", "0.25, 0.25", "null, null" })
    void theDefaultMemberFormatterFormatsTheCaptionValueOfAMemberOfTheBase(Double value, String shown) {
        CaptionOnly member = new CaptionOnly(value);

        assertThat(new DefaultRolapMemberFormatter(new DefaultFormatter()).format(member)).isEqualTo(shown);
        assertThat(member.asked).isEmpty();
    }
}
