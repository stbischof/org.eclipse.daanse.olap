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
 * Tests against a catalog described in code: a {@link org.eclipse.daanse.olap.testkit.world.World} holds the
 * catalog with its data, {@link org.eclipse.daanse.olap.testkit.world.OlapExtension} starts it for a class or
 * a test, {@link org.eclipse.daanse.olap.testkit.world.MdxAssert},
 * {@link org.eclipse.daanse.olap.testkit.world.SetAssert}, {@link org.eclipse.daanse.olap.testkit.world.ExprAssert},
 * {@link org.eclipse.daanse.olap.testkit.world.MetadataAssert} and
 * {@link org.eclipse.daanse.olap.testkit.world.MemberAssert} check what it answers;
 * {@link org.eclipse.daanse.olap.testkit.world.LoadTrace} and {@link org.eclipse.daanse.olap.testkit.world.LoadAssert}
 * show what the engine fetched from the cell source;
 * {@link org.eclipse.daanse.olap.testkit.world.EventTrace} and
 * {@link org.eclipse.daanse.olap.testkit.world.EventAssert} show what the context announced while a query
 * ran, and {@link org.eclipse.daanse.olap.testkit.world.MovingClock} lets the deadline of a query pass
 * without anybody waiting.
 */
@org.osgi.annotation.bundle.Export
@org.osgi.annotation.versioning.Version("0.0.1")
package org.eclipse.daanse.olap.testkit.world;
