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
package org.eclipse.daanse.olap.runtime;

import org.eclipse.daanse.olap.api.type.Type;
import org.eclipse.daanse.olap.common.CatalogParameterBase;

/** A parameter the description of a catalog declares; every art reads it alike. */
public class RuntimeCatalogParameter extends CatalogParameterBase {

    public RuntimeCatalogParameter(String name, String defaultExpression, String description, Type type,
            boolean modifiable) {
        super(name, defaultExpression, description, type, modifiable);
    }

    /** A member parameter, its default checked against the hierarchy {@code memberOf}. */
    public RuntimeCatalogParameter(String name, String defaultExpression, String description, Type type,
            boolean modifiable, String memberOf) {
        super(name, defaultExpression, description, type, modifiable, memberOf);
    }
}
