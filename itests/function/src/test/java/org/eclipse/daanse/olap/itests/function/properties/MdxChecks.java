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
package org.eclipse.daanse.olap.itests.function.properties;

import org.eclipse.daanse.olap.testkit.world.ExprAssert;
import org.eclipse.daanse.olap.testkit.world.SetAssert;
import org.eclipse.daanse.olap.testkit.world.World;

/**
 * The two ways the tests of this package read MDX, named so that the check stands at the front:
 * {@code assertThatExpression(world, "[Store].Name").is("Store")}.
 */
final class MdxChecks {

    private MdxChecks() {
    }

    /** The value one expression has over the only cube of the world. */
    static ExprAssert assertThatExpression(World world, String expression) {
        return ExprAssert.thatExpr(world, expression);
    }

    /** The value one expression has for a connection with these roles. */
    static ExprAssert assertThatExpression(World world, String expression, String... roles) {
        return ExprAssert.thatExpr(world, expression, roles);
    }

    /** The members one set expression holds, in their order. */
    static SetAssert assertThatMembers(World world, String set) {
        return SetAssert.thatSet(world, set);
    }
}
