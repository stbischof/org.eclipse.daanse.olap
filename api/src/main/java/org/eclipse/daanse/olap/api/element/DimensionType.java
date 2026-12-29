/*
 * This software is subject to the terms of the Eclipse Public License v1.0
 * Agreement, available at the following URL:
 * http://www.eclipse.org/legal/epl-v10.html.
 * You must accept the terms of that agreement to use this software.
 *
 * Copyright (C) 2004-2005 Galt Johnson
 * Copyright (C) 2004-2005 Julian Hyde
 * Copyright (C) 2005-2017 Hitachi Vantara and others
 * All Rights Reserved.
 *
 * ---- All changes after Fork in 2023 ------------------------
 *
 * Project: Eclipse daanse
 *
 * Copyright (c) 2023 Contributors to the Eclipse Foundation.
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 *
 * Contributors after Fork in 2023:
 *   SmartCity Jena - initial
 *   Stefan Bischof (bipolis.org) - initial
 */

package org.eclipse.daanse.olap.api.element;

/**
 * Enumerates the types of dimensions.
 *
 * @author Galt Johnson
 * @since 5 April, 2004
 */
public enum DimensionType {
    /**
     * Indicates that the dimension is not related to time.
     */
    STANDARD_DIMENSION("StandardDimension"),

    /**
     * Indicates that a dimension is a time dimension.
     */
    TIME_DIMENSION("TimeDimension"),

    /**
     * Indicates the a dimension is the measures dimension.
     */
    MEASURES_DIMENSION("MeasuresDimension"),

    // SSAS's dimension types ([MS-SSAS] MDSCHEMA_DIMENSIONS.DIMENSION_TYPE): what a client is shown; the engine treats
    // them as a standard dimension -- it asks a type only for time and measures

    QUANTITATIVE_DIMENSION("QuantitativeDimension"),
    ACCOUNTS_DIMENSION("AccountsDimension"),
    CUSTOMERS_DIMENSION("CustomersDimension"),
    PRODUCTS_DIMENSION("ProductsDimension"),
    SCENARIO_DIMENSION("ScenarioDimension"),
    UTILITY_DIMENSION("UtilityDimension"),
    CURRENCY_DIMENSION("CurrencyDimension"),
    RATES_DIMENSION("RatesDimension"),
    CHANNEL_DIMENSION("ChannelDimension"),
    PROMOTION_DIMENSION("PromotionDimension"),
    ORGANIZATION_DIMENSION("OrganizationDimension"),
    BILL_OF_MATERIALS_DIMENSION("BillOfMaterialsDimension"),
    GEOGRAPHY_DIMENSION("GeographyDimension");

    private final String value;

    DimensionType(String v) {
        value = v;
    }

    public String getValue() {
        return value;
    }

    public static DimensionType fromValue(String v) {
        for (DimensionType c : DimensionType.values()) {
            if (c.value.equals(v)) {
                return c;
            }
        }
        // the message names what was asked for, also when nothing was
        throw new IllegalArgumentException("Unknown DimensionType: " + v);
    }
}
