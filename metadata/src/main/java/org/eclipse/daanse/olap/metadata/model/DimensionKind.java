/*
 * Copyright (c) 2026 Contributors to the Eclipse Foundation.
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 * SPDX-License-Identifier: EPL-2.0
 *
 * Contributors:
 *   Stefan Bischof (bipolis.org) - initial
 */
package org.eclipse.daanse.olap.metadata.model;

/**
 * What a dimension holds. {@link #TIME} makes the time functions of MDX apply; the other kinds are Analysis
 * Services' dimension types ([MS-SSAS] MDSCHEMA_DIMENSIONS.DIMENSION_TYPE: account, customer, geography,
 * channel …), which a client reads to know what it is shown -- the engine treats them as {@link #STANDARD}.
 */
public enum DimensionKind {
    STANDARD, TIME, QUANTITATIVE, ACCOUNTS, CUSTOMERS, PRODUCTS, SCENARIO, UTILITY, CURRENCY, RATES, CHANNEL,
    PROMOTION, ORGANIZATION, BILL_OF_MATERIALS, GEOGRAPHY
}
