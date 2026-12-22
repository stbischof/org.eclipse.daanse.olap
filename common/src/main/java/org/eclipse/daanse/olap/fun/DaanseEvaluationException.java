/*
 * This software is subject to the terms of the Eclipse Public License v1.0
 * Agreement, available at the following URL:
 * http://www.eclipse.org/legal/epl-v10.html.
 * You must accept the terms of that agreement to use this software.
 *
 * Copyright (C) 2002-2005 Julian Hyde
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
 */


package org.eclipse.daanse.olap.fun;

import org.eclipse.daanse.olap.api.exception.OlapRuntimeException;

/**
 * Thrown while evaluating a cell expression
 *
 * @author jhyde, 14 June, 2002
 */
public class DaanseEvaluationException extends OlapRuntimeException {
    public DaanseEvaluationException(String s) {
        super(s);
    }

    /** An error of evaluation that names a failure by its class and its message. */
    public DaanseEvaluationException(Throwable failure) {
        super(failure.getClass().getName() + ": " + failure.getMessage());
    }
}
