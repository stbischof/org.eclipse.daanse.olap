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

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

import org.eclipse.daanse.olap.api.access.AccessHierarchy;
import org.eclipse.daanse.olap.api.catalog.CatalogReader;
import org.eclipse.daanse.olap.api.element.Cube;
import org.eclipse.daanse.olap.api.element.Hierarchy;
import org.eclipse.daanse.olap.api.element.Level;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.execution.Statement;
import org.eclipse.daanse.olap.api.result.Cell;
import org.eclipse.daanse.olap.api.result.CellSet;
import org.junit.jupiter.api.Test;

/**
 * What the engine promises about answering a query, whoever built the catalog. Every check reads the catalog
 * through the api, works out its own query from what it finds, and compares answers with answers -- so the
 * suite needs no knowledge of the data.
 *
 * <p>Among them: a member named in the slicer means the same as a member named on an axis, and the All member
 * means the same as naming nothing.
 */
public abstract class QueryContract {

    /** The catalog under test. */
    protected abstract ConformanceWorld world();

    /** A cube with a measure that is not calculated, or nothing to ask about. */
    private Optional<Cube> cubeWithAMeasure() {
        for (Cube cube : world().connection().getCatalog().getCubes()) {
            if (!storedMeasures(cube).isEmpty()) {
                return Optional.of(cube);
            }
        }
        return Optional.empty();
    }

    private static List<Member> storedMeasures(Cube cube) {
        List<Member> result = new ArrayList<>();
        for (Member measure : cube.getMeasures()) {
            if (!measure.isCalculated()) {
                result.add(measure);
            }
        }
        return result;
    }

    /**
     * A hierarchy of the cube that holds members to name, measures aside -- and that the role of the
     * connection may read at all. A cube shows hierarchies a role keeps closed, and asking for their
     * members is answered with an internal error rather than with nothing, so they are left alone here.
     */
    private Optional<Hierarchy> hierarchyWithMembers(Cube cube) {
        for (Hierarchy hierarchy : cube.getHierarchies()) {
            if (hierarchy.getDimension().isMeasures() || hierarchy.getLevels().isEmpty()
                    || world().connection().getRole().getAccess(hierarchy) == AccessHierarchy.NONE) {
                continue;
            }
            return Optional.of(hierarchy);
        }
        return Optional.empty();
    }

    /** The values of a query whose only axis holds the columns, an empty cell reading as nothing. */
    private List<Object> valuesOf(String mdx) {
        Statement statement = world().connection().createStatement();
        try {
            CellSet cellSet = statement.executeQuery(mdx);
            List<Object> values = new ArrayList<>();
            for (int i = 0; i < cellSet.getAxes().getFirst().getPositions().size(); i++) {
                Cell cell = cellSet.getCell(List.of(i));
                values.add(cell.isNull() ? null : cell.getValue());
            }
            return values;
        } finally {
            statement.close();
        }
    }

    /** The values down the rows of a query with a measure on the columns, an empty cell as nothing. */
    private List<Object> rowsOf(String mdx) {
        Statement statement = world().connection().createStatement();
        try {
            CellSet cellSet = statement.executeQuery(mdx);
            List<Object> values = new ArrayList<>();
            for (int row = 0; row < cellSet.getAxes().get(1).getPositions().size(); row++) {
                Cell cell = cellSet.getCell(List.of(0, row));
                values.add(cell.isNull() ? null : cell.getValue());
            }
            return values;
        } finally {
            statement.close();
        }
    }

    /** The members standing down the rows of a query. */
    private List<Member> membersOnRows(String mdx) {
        Statement statement = world().connection().createStatement();
        try {
            List<Member> members = new ArrayList<>();
            statement.executeQuery(mdx).getAxes().get(1).getPositions()
                    .forEach(position -> members.addAll(position.getMembers()));
            return members;
        } finally {
            statement.close();
        }
    }

    /** How many places the named axis of a query holds. */
    private int positionsOn(String mdx, int axis) {
        Statement statement = world().connection().createStatement();
        try {
            return statement.executeQuery(mdx).getAxes().get(axis).getPositions().size();
        } finally {
            statement.close();
        }
    }

    @Test
    void askingTheSameQuestionTwiceGivesTheSameAnswer() {
        Cube cube = cubeWithAMeasure().orElse(null);
        assumeTrue(cube != null, "the catalog holds no cube with a measure of its own");
        String mdx = "SELECT {" + storedMeasures(cube).getFirst().getUniqueName() + "} ON 0 FROM ["
                + cube.getName() + "]";
        assertThat(valuesOf(mdx)).as("%s: %s", world().implementation(), mdx)
                .isEqualTo(valuesOf(mdx));
    }

    @Test
    void aMemberNamedInTheSlicerMeansWhatItMeansOnAnAxis() {
        Cube cube = cubeWithAMeasure().orElse(null);
        assumeTrue(cube != null, "the catalog holds no cube with a measure of its own");
        Hierarchy hierarchy = hierarchyWithMembers(cube).orElse(null);
        assumeTrue(hierarchy != null, "the cube holds no hierarchy besides its measures");
        Level level = hierarchy.getLevels().getFirst();
        List<Member> members = world().connection().getCatalogReader().getLevelMembers(level, false);
        assumeTrue(!members.isEmpty(), "the hierarchy holds no member to name");

        String measure = storedMeasures(cube).getFirst().getUniqueName();
        String member = members.getFirst().getUniqueName();
        String from = " FROM [" + cube.getName() + "]";
        List<Object> inTheSlicer = valuesOf("SELECT {" + measure + "} ON 0" + from + " WHERE {" + member + "}");
        List<Object> onAnAxis = valuesOf("SELECT {(" + measure + ", " + member + ")} ON 0" + from);

        assertThat(inTheSlicer).as("%s: %s in the slicer against the same member in a tuple",
                world().implementation(), member).isEqualTo(onAnAxis);
    }

    @Test
    void theAllMemberMeansTheSameAsNamingNothing() {
        Cube cube = cubeWithAMeasure().orElse(null);
        assumeTrue(cube != null, "the catalog holds no cube with a measure of its own");
        Hierarchy hierarchy = hierarchyWithMembers(cube).filter(Hierarchy::hasAll).orElse(null);
        assumeTrue(hierarchy != null, "the cube holds no hierarchy with an All member");
        // With one member under All, All carries that member's value and the promise cannot be
        // broken: a green answer would say nothing. Such a world is skipped, not passed.
        Level below = hierarchy.getLevels().get(hierarchy.getLevels().size() > 1 ? 1 : 0);
        assumeTrue(world().connection().getCatalogReader().getLevelMembers(below, false).size() > 1,
                "the hierarchy holds one member under its All member, so All cannot differ from it");

        String measure = storedMeasures(cube).getFirst().getUniqueName();
        String from = " FROM [" + cube.getName() + "]";
        List<Object> naming = valuesOf(
                "SELECT {" + measure + "} ON 0" + from + " WHERE {" + hierarchy.getAllMember().getUniqueName() + "}");
        List<Object> nothing = valuesOf("SELECT {" + measure + "} ON 0" + from);

        assertThat(naming).as("%s: the All member of %s against naming nothing", world().implementation(),
                hierarchy.getUniqueName()).isEqualTo(nothing);
    }

    /**
     * The promise is not merely that fewer places are left: exactly the empty ones go, and every place
     * that stays holds something. A level whose every place is empty, or none, cannot break it, so such
     * a world is skipped rather than passed.
     */
    @Test
    void droppingTheEmptyPlacesDropsTheEmptyOnesAndKeepsTheRest() {
        // A level whose places are all filled, or all empty, cannot break the promise. The promise is
        // the catalog's, not its first cube's, so the whole catalog is searched for a place that can
        // break it -- and the case is skipped, not passed, when there is none.
        String found = null;
        List<Object> all = List.of();
        for (Cube cube : world().connection().getCatalog().getCubes()) {
            Hierarchy hierarchy = hierarchyWithMembers(cube).orElse(null);
            if (hierarchy == null) {
                continue;
            }
            for (Member measure : storedMeasures(cube)) {
                for (Level level : hierarchy.getLevels()) {
                    String set = level.getUniqueName() + ".Members";
                    List<Object> values = rowsOf("SELECT {" + measure.getUniqueName() + "} ON 0, {" + set
                            + "} ON 1 FROM [" + cube.getName() + "]");
                    if (values.contains(null) && values.stream().anyMatch(Objects::nonNull)) {
                        found = "SELECT {" + measure.getUniqueName() + "} ON 0, NON EMPTY {" + set
                                + "} ON 1 FROM [" + cube.getName() + "]";
                        all = values;
                        break;
                    }
                }
                if (found != null) {
                    break;
                }
            }
            if (found != null) {
                break;
            }
        }
        assumeTrue(found != null,
                "no level of this catalog holds an empty place beside a filled one, so nothing could be dropped");

        List<Object> expected = new ArrayList<>();
        for (Object value : all) {
            if (value != null) {
                expected.add(value);
            }
        }
        assertThat(rowsOf(found)).as("%s: the places left after dropping the empty ones of %s",
                world().implementation(), found).isEqualTo(expected);
    }

    /** As many places stand on an axis as the reader names members for that level -- no more, no fewer. */
    @Test
    void anAxisHoldsAsManyPlacesAsTheReaderNamesMembers() {
        Cube cube = cubeWithAMeasure().orElse(null);
        assumeTrue(cube != null, "the catalog holds no cube with a measure of its own");
        Hierarchy hierarchy = hierarchyWithMembers(cube).orElse(null);
        assumeTrue(hierarchy != null, "the cube holds no hierarchy besides its measures");

        for (Level level : hierarchy.getLevels()) {
            List<Member> named = world().connection().getCatalogReader().getLevelMembers(level, false);
            if (named.isEmpty()) {
                continue;
            }
            String mdx = "SELECT {" + storedMeasures(cube).getFirst().getUniqueName() + "} ON 0, {"
                    + level.getUniqueName() + ".Members} ON 1 FROM [" + cube.getName() + "]";
            assertThat(positionsOn(mdx, 1)).as("%s: the places of %s against the members the reader names",
                    world().implementation(), level.getUniqueName()).isEqualTo(named.size());
        }
    }

    /** What a query names beside its axes stands on the slicer, and nothing else does. */
    @Test
    void theSlicerHoldsWhatTheQueryNamedBesideItsAxes() {
        Cube cube = cubeWithAMeasure().orElse(null);
        assumeTrue(cube != null, "the catalog holds no cube with a measure of its own");
        Hierarchy hierarchy = hierarchyWithMembers(cube).orElse(null);
        assumeTrue(hierarchy != null, "the cube holds no hierarchy besides its measures");
        List<Member> members = world().connection().getCatalogReader()
                .getLevelMembers(hierarchy.getLevels().getFirst(), false);
        assumeTrue(!members.isEmpty(), "the hierarchy holds no member to name");

        String named = members.getFirst().getUniqueName();
        String mdx = "SELECT {" + storedMeasures(cube).getFirst().getUniqueName() + "} ON 0 FROM ["
                + cube.getName() + "] WHERE {" + named + "}";
        Statement statement = world().connection().createStatement();
        try {
            List<String> onTheSlicer = new ArrayList<>();
            statement.executeQuery(mdx).getFilterAxis().getPositions()
                    .forEach(position -> position.getMembers().forEach(m -> onTheSlicer.add(m.getUniqueName())));
            assertThat(onTheSlicer).as("%s: what stands on the slicer of %s", world().implementation(), mdx)
                    .contains(named);
        } finally {
            statement.close();
        }
    }

    /**
     * The engine tells members apart by who they are, not by what they are called, and it does so
     * across queries: two answers that name the same member name the same object.
     */
    @Test
    void twoAnswersNamingTheSameMemberNameTheSameObject() {
        Cube cube = cubeWithAMeasure().orElse(null);
        assumeTrue(cube != null, "the catalog holds no cube with a measure of its own");
        Hierarchy hierarchy = hierarchyWithMembers(cube).orElse(null);
        assumeTrue(hierarchy != null, "the cube holds no hierarchy besides its measures");

        String measure = storedMeasures(cube).getFirst().getUniqueName();
        String set = hierarchy.getLevels().getFirst().getUniqueName() + ".Members";
        String mdx = "SELECT {" + measure + "} ON 0, {" + set + "} ON 1 FROM [" + cube.getName() + "]";
        List<Member> once = membersOnRows(mdx);
        List<Member> twice = membersOnRows(mdx);
        assumeTrue(!once.isEmpty(), "the level holds no member to name");

        assertThat(once).as("%s: the members of %s read twice", world().implementation(), set)
                .hasSameSizeAs(twice);
        for (int i = 0; i < once.size(); i++) {
            assertThat(once.get(i)).as("%s: %s is a second object in the second answer",
                    world().implementation(), once.get(i).getUniqueName()).isSameAs(twice.get(i));
        }
    }

    /**
     * A role that rolls up only part of a hierarchy is taken at its word at the parent: the cell of a
     * member is the sum of the cells of exactly those children the role is shown -- no more, or it counts
     * what it hides, and no less. Rolling up in full counts the hidden child too, and hiding the rollup
     * leaves the parent without a value.
     *
     * <p>The number is not given by the art: it is worked out here from the children the reader hands over
     * under that role, so that both arts are held to the same sentence rather than to each other.
     */
    @Test
    void aParentCountsTheChildrenItsRoleMaySee() {
        Optional<ConformanceWorld.RollupView> offered = world().rollupView();
        assumeTrue(offered.isPresent(),
                world().implementation() + " brings no role that rolls up other than in full");
        ConformanceWorld.RollupView view = offered.get();
        CatalogReader reader = view.connection().getCatalogReader();

        Member parent = memberOf(view, reader);
        assertThat(parent).as("%s: the cube %s holds the member %s", world().implementation(),
                view.cubeName(), view.parentMemberUniqueName()).isNotNull();

        double ofTheParent = numberAt(view, view.parentMemberUniqueName());
        List<Member> shownChildren = reader.getMemberChildren(parent);
        double ofTheChildren = 0;
        for (Member child : shownChildren) {
            ofTheChildren += numberAt(view, child.getUniqueName());
        }

        switch (view.rollup()) {
        case PARTIAL -> assertThat(ofTheParent).as("%s: under a role that rolls up partly, %s counts what"
                + " the role is shown below it (%s of its children) and nothing else",
                world().implementation(), view.parentMemberUniqueName(), shownChildren.size())
                .isEqualTo(ofTheChildren);
        case FULL -> assertThat(ofTheParent).as("%s: under a role that rolls up in full, %s counts more"
                + " than the children it is shown", world().implementation(),
                view.parentMemberUniqueName()).isGreaterThan(ofTheChildren);
        case HIDDEN -> assertThat(ofTheParent).as("%s: under a role that hides the rollup, %s holds no"
                + " value", world().implementation(), view.parentMemberUniqueName()).isZero();
        }
    }

    /**
     * The member the view names, looked up by walking the cube it names. The kit knows the api alone, so it
     * does not take the shortcut of parsing an identifier.
     */
    private Member memberOf(ConformanceWorld.RollupView view, CatalogReader reader) {
        for (Cube cube : view.connection().getCatalog().getCubes()) {
            if (!cube.getName().equals(view.cubeName())) {
                continue;
            }
            for (Hierarchy hierarchy : cube.getHierarchies()) {
                if (hierarchy.getDimension().isMeasures()
                        || view.connection().getRole().getAccess(hierarchy) == AccessHierarchy.NONE) {
                    continue;
                }
                for (Level level : hierarchy.getLevels()) {
                    for (Member member : reader.getLevelMembers(level, false)) {
                        if (member.getUniqueName().equals(view.parentMemberUniqueName())) {
                            return member;
                        }
                    }
                }
            }
        }
        return null;
    }

    /** What one cell of the view's measure reads at one member, an empty cell counting as nothing. */
    private static double numberAt(ConformanceWorld.RollupView view, String memberUniqueName) {
        String mdx = "SELECT {" + view.measureUniqueName() + "} ON COLUMNS, {" + memberUniqueName
                + "} ON ROWS FROM [" + view.cubeName() + "]";
        Statement statement = view.connection().createStatement();
        try {
            CellSet cellSet = statement.executeQuery(mdx);
            Cell cell = cellSet.getCell(List.of(0, 0));
            return cell.isNull() || !(cell.getValue() instanceof Number number) ? 0 : number.doubleValue();
        } finally {
            statement.close();
        }
    }
}
