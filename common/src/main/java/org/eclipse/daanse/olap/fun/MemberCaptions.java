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
package org.eclipse.daanse.olap.fun;

import java.util.Locale;
import java.util.Optional;

import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.element.OlapElement;

/**
 * The caption of a member in a language: Analysis Services answers {@code Member_Caption},
 * {@code Properties("MEMBER_CAPTION")} and the captions of an answer's axes in the language of the session, the name
 * in none. A member formatter decides first, as it does for the caption itself;
 * otherwise the translation as the member's metadata finds it, else the caption.
 */
public final class MemberCaptions {

    private MemberCaptions() {
    }

    /** The caption of the member in this language; {@code null} for no language is the caption itself. */
    public static String inLanguage(Member member, Locale locale) {
        if (locale != null && (member.getLevel() == null || member.getLevel().getMemberFormatter() == null)
                && member.getMetaData() != null) {
            Optional<String> localized = member.getMetaData().getLocalized(OlapElement.LocalizedProperty.CAPTION,
                    locale);
            if (localized.isPresent()) {
                return localized.get();
            }
        }
        return member.getCaption();
    }
}
