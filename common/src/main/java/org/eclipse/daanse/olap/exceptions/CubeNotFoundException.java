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
 *   SmartCity Jena - initial
 *   Stefan Bischof (bipolis.org) - initial
 */
package org.eclipse.daanse.olap.exceptions;

import java.text.MessageFormat;

import org.eclipse.daanse.olap.api.exception.OlapRuntimeException;

/** A statement names a cube the catalog does not have; the name is kept, so a caller can answer with it. */
@SuppressWarnings("serial")
public class CubeNotFoundException extends OlapRuntimeException {

    private final String cubeName;

    public CubeNotFoundException(String cubeName) {
        super(MessageFormat.format("MDX cube ''{0}'' not found", cubeName));
        this.cubeName = cubeName;
    }

    /** The name as the statement wrote it. */
    public String cubeName() {
        return cubeName;
    }
}
