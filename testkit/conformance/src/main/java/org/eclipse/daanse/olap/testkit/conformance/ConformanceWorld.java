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
package org.eclipse.daanse.olap.testkit.conformance;

import org.eclipse.daanse.olap.api.connection.Connection;

/**
 * What an implementation hands to a contract suite: a name for the messages and a connection to a catalog of
 * its own making. The suite never learns how the catalog was built.
 *
 * <p>The catalog has to hold at least one cube with one measure that is not calculated and one dimension
 * besides the measures, or the suites have nothing to ask about and say so. A view an art does not offer is
 * empty, and its case is skipped with that reason, so an empty offer never reads as a pass.
 */
public interface ConformanceWorld {

    /** Which implementation is answering, for the failure messages. */
    String implementation();

    /** A connection to the catalog under test; the suite does not close it. */
    Connection connection();

    /**
     * A connection whose role is given a hierarchy only between two levels, together with what must hold
     * under it.
     *
     * @return the view, or nothing when this art brings no role that bounds a hierarchy
     */
    default java.util.Optional<RestrictedView> restrictedView() {
        return java.util.Optional.empty();
    }

    /**
     * A connection whose role rolls up a hierarchy the way the view says, together with the parent whose cell
     * shows it.
     *
     * @return the view, or nothing when this art brings no role that rolls up other than in full
     */
    default java.util.Optional<RollupView> rollupView() {
        return java.util.Optional.empty();
    }

    /**
     * A connection whose catalog knows a set by name above its cubes, and the cubes a query may name it in.
     *
     * @return the view, or nothing when this art brings no set above the cubes
     */
    default java.util.Optional<CatalogSetView> catalogSetView() {
        return java.util.Optional.empty();
    }

    /**
     * A set the catalog knows by name.
     *
     * @param connection the connection to read it through
     * @param setName the name the catalog knows the set by
     * @param cubeNames the cubes a query may name it in; every one of them must find it
     * @param unknownSetName a name no set of this catalog carries, so that the answer is not a yes to
     *        everything
     */
    record CatalogSetView(Connection connection, String setName, java.util.List<String> cubeNames,
            String unknownSetName) {
    }

    /**
     * A connection whose catalog has a level that hides members, so that its hierarchy is read with gaps.
     *
     * @return the view, or nothing when this art brings no level that hides members
     */
    default java.util.Optional<RaggedView> raggedView() {
        return java.util.Optional.empty();
    }

    /**
     * A catalog with a level that hides members. The promise finds the level itself, so that no art has
     * to spell out names that mean nothing to the other.
     *
     * @param connection the connection to read it through
     */
    record RaggedView(Connection connection) {
    }

    /** How a role adds up what stands below a member it may see. */
    enum Rollup {
        /** Everything below the member counts, seen or not. */
        FULL,
        /** Only what the role may see counts. */
        PARTIAL,
        /** Nothing counts: the member holds no value at all. */
        HIDDEN
    }

    /**
     * What a role that rolls up a hierarchy must answer at one parent. The view says how the catalog is
     * set, never which number comes out: the suite works the number out from the children the role is
     * shown, so no art states its own truth here.
     *
     * @param connection              a connection under that role; the suite does not close it
     * @param cubeName                the cube the grant is about
     * @param measureUniqueName       the measure to read, which must add its children up
     * @param parentMemberUniqueName  a member with children, one of which the role may not see
     * @param rollup                  how the role is set to roll up
     */
    record RollupView(Connection connection, String cubeName, String measureUniqueName,
            String parentMemberUniqueName, Rollup rollup) {
    }

    /**
     * What a role that may not see above a granted top level must answer.
     *
     * @param connection             a connection under that role; the suite does not close it
     * @param cubeName               the cube the grant is about, because the same hierarchy may stand in
     *                               several cubes and a grant speaks of one of them
     * @param hierarchyUniqueName    the hierarchy the grant bounds
     * @param deniedMemberUniqueName a member above the granted top level
     * @param emptyLevelUniqueName   the level of that member, which holds no member for this role
     * @param visibleMemberUniqueName a member the role does see, on the granted level
     */
    record RestrictedView(Connection connection, String cubeName, String hierarchyUniqueName,
            String deniedMemberUniqueName, String emptyLevelUniqueName, String visibleMemberUniqueName) {
    }
}
