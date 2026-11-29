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
/**
 * The elements every art of catalog runs on. {@link org.eclipse.daanse.olap.runtime.RuntimeBinder} builds
 * them from a description; the members and cells come through the sources a {@link
 * org.eclipse.daanse.olap.runtime.RuntimeContext} supplies.
 *
 * <p>An element carries two attachments the runtime never looks inside: the {@code binding()} its provider
 * gives it and the {@code family()} a source family gives it.
 */
@org.osgi.annotation.bundle.Export
@org.osgi.annotation.versioning.Version("0.0.1")
package org.eclipse.daanse.olap.runtime;
