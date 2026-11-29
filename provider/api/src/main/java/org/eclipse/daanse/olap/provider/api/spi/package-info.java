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
/**
 * Where the data of a programmatic provider comes from. A source is addressed with refs: plain
 * values that name a cube, a hierarchy in the place it takes in a cube, a level, a member by its
 * key path, a measure. Refs are addresses for this SPI; the runtime keeps its own objects.
 *
 * <p>The two halves differ on purpose. {@link MemberSource} is broad: the more of it a source
 * answers itself, the less the runtime materialises. {@link CellSource} is narrow: one batched
 * fetch that may answer more than was asked.
 */
@org.osgi.annotation.bundle.Export
@org.osgi.annotation.versioning.Version("0.0.1")
package org.eclipse.daanse.olap.provider.api.spi;
