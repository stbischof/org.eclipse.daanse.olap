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
 */
package org.eclipse.daanse.olap.xmla.connector.discover.csdl;

import java.util.Objects;
import java.util.Optional;

import org.eclipse.daanse.olap.api.tabular.TableView;

/**
 * What a DISCOVER_CSDL_METADATA asks for.
 *
 * @param view how the cube is shown as tables, as the client's connection chooses it
 */
public record CsdlRequest(CsdlVersion version, Optional<String> perspective, LocalePolicy localePolicy,
        TableView view) {

    public CsdlRequest {
        Objects.requireNonNull(view, "view");
    }

    /** A request for the view {@link TableView#DIMENSION_TABLES}, the default. */
    public CsdlRequest(CsdlVersion version, Optional<String> perspective, LocalePolicy localePolicy) {
        this(version, perspective, localePolicy, TableView.DIMENSION_TABLES);
    }
}
