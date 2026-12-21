/*
 * This software is subject to the terms of the Eclipse Public License v1.0
 * Agreement, available at the following URL:
 * http://www.eclipse.org/legal/epl-v10.html.
 * You must accept the terms of that agreement to use this software.
 *
 * Copyright (c) 2002-2017 Hitachi Vantara..  All rights reserved.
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
package org.eclipse.daanse.olap.api.evaluator;

import org.eclipse.daanse.olap.api.calc.ResultStyle;

/**
 * Allows expressions to be evaluated native, e.g. in SQL.
 *
 * @author av
 * @since Nov 11, 2005
 */

public interface NativeEvaluator {

    /**
     * The tuples, or {@code null} when the source declines the read after all -- a shape its query cannot express,
     * found only when the query is built. The caller then evaluates the set itself, as if no native evaluator had
     * been offered.
     */
    Object execute(ResultStyle resultStyle);

    /**
     * Whether {@link #execute} gives exactly the tuples asked for. A source may answer with more -- the non-empty
     * tuples of a crossjoin read over a hierarchy a measure navigates (Time.PrevMember) without restricting it -- and
     * says so here; the caller then checks each tuple against the cells.
     */
    default boolean complete() {
        return true;
    }
}
