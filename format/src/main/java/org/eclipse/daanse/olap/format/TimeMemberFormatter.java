/*
 * Copyright (c) 2024 Contributors to the Eclipse Foundation.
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
package org.eclipse.daanse.olap.format;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.formatter.MemberFormatter;

public class TimeMemberFormatter implements MemberFormatter {

    // HH, the hour of the day: hh (1 to 12) refused the names of members at 00:00 and 15:00 with a
    // DateTimeParseException
    private final DateTimeFormatter inFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.S");

    // the month in English whatever the default locale of the JVM: 15-Jan-2020, not 15-Jan.-2020 under de-DE
    private final DateTimeFormatter outFormatter = DateTimeFormatter.ofPattern("dd-MMM-yyyy", Locale.ENGLISH);

    public String format(Member member) {
        return LocalDateTime.parse(member.getName(), inFormatter).format(outFormatter);
    }

}
