/*
* Copyright (c) 2025 Contributors to the Eclipse Foundation.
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
package org.eclipse.daanse.olap.api.element;

import java.util.Locale;
import java.util.Optional;

public interface KPI {
    /**
     * The name of the measure group this KPI belongs to.
     *
     * <p>A client shows a KPI beside the measures it is made of, and a metadata document names the group
     * for it. Nothing means the catalog does not say, and then the group of the measure its value names is
     * the answer -- a KPI is made of measures, and they all come from the same facts.
     */
    default Optional<String> measureGroup() {
        return Optional.empty();
    }

    String getName();

    String getDisplayFolder();

    String getCurrentTimeMember();

    String getTrend();

    String getWeight();

    String getTrendGraphic();

    String getStatusGraphic();

    KPI getParentKpi();

    String getValue();

    String getGoal();

    String getStatus();

    String getDescription();

    /**
     * The text a client shows for this indicator, which is its name unless the catalog says otherwise.
     */
    default String getCaption() {
        return getName();
    }

    /** The caption, description or display folder in a language; without a translation the own text. */
    default String getLocalized(OlapElement.LocalizedProperty property, Locale locale) {
        return switch (property) {
        case CAPTION -> getCaption();
        case DESCRIPTION -> getDescription();
        case DISPLAY_FOLDER -> getDisplayFolder();
        };
    }
}
