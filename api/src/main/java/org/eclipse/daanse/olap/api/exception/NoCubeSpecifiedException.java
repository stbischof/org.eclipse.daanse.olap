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
package org.eclipse.daanse.olap.api.exception;

/**
 * A session statement that names no cube: the positional {@code CREATE [Measures].[X] = <expression>} of a
 * cube script, sent on its own. Analysis Services takes that form only inside a cube's script and refuses it
 * as a statement with the error {@value #CODE} and these words, also when a cube name stands in front of the
 * member, which the form reads as part of the member's name. The keyword form
 * {@code CREATE MEMBER <cube>.<member> AS ...} is the session's form and runs.
 */
@SuppressWarnings("serial")
public class NoCubeSpecifiedException extends OlapRuntimeException {

    /** The error code Analysis Services gives it, 0xC10A007B. */
    public static final long CODE = 0xC10A007BL;

    /** The words of the error. */
    public static final String WORDS = "No cube specified. A cube must be specified for this command to work.";

    public NoCubeSpecifiedException() {
        super(WORDS);
    }
}
