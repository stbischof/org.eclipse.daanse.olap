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
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.eclipse.daanse.olap.api.access.AccessHierarchy;
import org.eclipse.daanse.olap.api.catalog.CatalogReader;
import org.eclipse.daanse.olap.api.element.Catalog;
import org.eclipse.daanse.olap.api.element.Cube;
import org.eclipse.daanse.olap.api.element.HideMemberCondition;
import org.eclipse.daanse.olap.api.element.Hierarchy;
import org.eclipse.daanse.olap.api.element.Level;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.element.NamedSet;
import org.eclipse.daanse.olap.api.element.Property;
import org.eclipse.daanse.olap.api.query.NameSegment;
import org.eclipse.daanse.olap.api.query.Quoting;
import org.junit.jupiter.api.Test;
import org.eclipse.daanse.olap.api.element.Measure;
import org.eclipse.daanse.olap.api.element.Dimension;

/**
 * What the engine promises about the elements of a catalog, whoever built it. An implementation inherits this
 * class and hands over a world; every check reads the catalog through the api alone.
 *
 * <p>Among them: the kind of a cube as a question rather than a class, a datatype spelled the way every
 * reader spells it, and one member being one instance.
 */
public abstract class CatalogContract {

    /** The names a reader of the datatype property understands; anything else is a word nobody reads. */
    private static final Set<String> DATATYPES = Set.of("String", "Numeric", "Integer", "Currency",
            "Percent", "Boolean", "Date", "Time", "Timestamp");

    /** The catalog under test. */
    protected abstract ConformanceWorld world();

    private List<Cube> cubes() {
        List<Cube> cubes = world().connection().getCatalog().getCubes();
        assumeTrue(!cubes.isEmpty(), "the catalog holds no cube");
        return cubes;
    }

    /**
     * Every cube names its measure groups and says whether some of its measures miss some of its dimensions;
     * neither may fail. The groups, not the class of the cube, say whether it is virtual.
     */
    @Test
    void everyCubeSaysWhatItsGroupsReach() {
        for (Cube cube : cubes()) {
            assertThatCode(() -> {
                cube.getMeasureGroups();
                cube.hasMeasuresOfPartialReach();
            }).as("%s: cube %s", world().implementation(), cube.getName()).doesNotThrowAnyException();
        }
    }

    /**
     * Asked about any measure -- one of its own, or one it never heard of -- a cube still answers rather
     * than failing: the question is about a pairing, and a pairing that does not exist is an answer of no.
     * <p>
     * Asked of the cube with the measure, not with the cube the measure came from: a catalog that groups
     * its measures some other way than by cube has no such cube to name.
     */
    @Test
    void aCubeOfPartialReachAnswersAboutAnyMeasureItIsAskedAbout() {
        for (Cube cube : cubes()) {
            if (!cube.hasMeasuresOfPartialReach()) {
                continue;
            }
            for (Member measure : cube.getMeasures()) {
                if (!(measure instanceof Measure asked)) {
                    continue;
                }
                assertThatCode(() -> cube.unrelatedDimensionsStayFor(asked))
                        .as("%s: cube %s asked about %s", world().implementation(), cube.getName(),
                                measure.getName())
                        .doesNotThrowAnyException();
            }
        }
    }

    /**
     * Every measure says which of a tuple's dimensions it does not reach, which of its facts are counted,
     * and which level of its own dimensionality answers for a level it is asked about. None of the three
     * may fail: a measure that reaches everything simply says so.
     */
    @Test
    void everyMeasureSaysWhatItReaches() {
        for (Cube cube : cubes()) {
            for (Member member : cube.getMeasures()) {
                if (!(member instanceof Measure measure)) {
                    continue;
                }
                assertThatCode(() -> {
                    measure.dimensionsNotReached(new Member[] { member });
                    measure.factCount();
                    for (Dimension dimension : cube.getDimensions()) {
                        for (Hierarchy hierarchy : dimension.getHierarchies()) {
                            for (Level level : hierarchy.getLevels()) {
                                measure.levelReached(level);
                            }
                        }
                    }
                }).as("%s: measure %s of %s", world().implementation(), measure.getName(), cube.getName())
                        .doesNotThrowAnyException();
            }
        }
    }

    @Test
    void everyMeasureThatIsNotCalculatedNamesADatatypeAReaderUnderstands() {
        List<String> wrong = new ArrayList<>();
        for (Cube cube : cubes()) {
            for (Member measure : cube.getMeasures()) {
                if (measure.isCalculated()) {
                    continue;
                }
                Object datatype = measure.getPropertyValue("DATATYPE");
                if (datatype == null || !DATATYPES.contains(datatype.toString())) {
                    wrong.add(cube.getName() + " / " + measure.getName() + " = " + datatype);
                }
            }
        }
        assertThat(wrong).as("%s: measures whose datatype no reader understands, one of %s expected",
                world().implementation(), DATATYPES).isEmpty();
    }

    @Test
    void everyMemberOfTheMeasuresDimensionSaysItIsAMeasure() {
        for (Cube cube : cubes()) {
            for (Member measure : cube.getMeasures()) {
                assertThat(measure.isMeasure())
                        .as("%s: %s", world().implementation(), measure.getUniqueName())
                        .isTrue();
                assertThat(measure.getDimension().isMeasures())
                        .as("%s: the dimension of %s", world().implementation(), measure.getUniqueName())
                        .isTrue();
            }
        }
    }

    @Test
    void theHierarchiesOfACubeTakeOnePlaceEach() {
        for (Cube cube : cubes()) {
            Map<Integer, String> byOrdinal = new LinkedHashMap<>();
            for (Hierarchy hierarchy : cube.getHierarchies()) {
                String taken = byOrdinal.put(hierarchy.getOrdinalInCube(), hierarchy.getUniqueName());
                assertThat(taken).as("%s: cube %s, place %s is asked for by %s and by %s",
                        world().implementation(), cube.getName(), hierarchy.getOrdinalInCube(), taken,
                        hierarchy.getUniqueName()).isNull();
            }
        }
    }

    @Test
    void askingForTheSameChildrenTwiceGivesTheSameMemberObjects() {
        CatalogReader reader = world().connection().getCatalogReader();
        for (Cube cube : cubes()) {
            for (Hierarchy hierarchy : cube.getHierarchies()) {
                // A cube shows hierarchies a role keeps closed, and asking for their members is answered
                // with an internal error rather than with nothing, so they are left alone here.
                if (hierarchy.getDimension().isMeasures()
                        || world().connection().getRole().getAccess(hierarchy) == AccessHierarchy.NONE) {
                    continue;
                }
                Level top = hierarchy.getLevels().getFirst();
                List<Member> once = reader.getLevelMembers(top, false);
                List<Member> twice = reader.getLevelMembers(top, false);
                assertThat(once).as("%s: hierarchy %s", world().implementation(),
                        hierarchy.getUniqueName()).hasSameSizeAs(twice);
                for (int i = 0; i < once.size(); i++) {
                    assertThat(once.get(i)).as("%s: member %s of %s is a second object the second time"
                            + " it is read; the engine tells members apart by identity",
                            world().implementation(), once.get(i).getUniqueName(),
                            hierarchy.getUniqueName()).isSameAs(twice.get(i));
                }
            }
        }
    }

    /**
     * A role that is given a hierarchy only between two levels must be taken at its word: what stands above
     * the top level is not among the members the role is shown, and what stands on the granted level is.
     *
     * <p>The default member of such a hierarchy is not asked: the two arts answer it differently on purpose.
     */
    @Test
    void aRoleThatIsGivenAHierarchyBetweenTwoLevelsIsTakenAtItsWord() {
        Optional<ConformanceWorld.RestrictedView> offered = world().restrictedView();
        assumeTrue(offered.isPresent(),
                world().implementation() + " brings no role that bounds a hierarchy by level");
        ConformanceWorld.RestrictedView view = offered.get();
        CatalogReader reader = view.connection().getCatalogReader();

        Hierarchy bounded = null;
        for (Cube cube : view.connection().getCatalog().getCubes()) {
            if (!cube.getName().equals(view.cubeName())) {
                // the same hierarchy stands in every cube that uses its dimension; the grant is about one
                continue;
            }
            for (Hierarchy hierarchy : cube.getHierarchies()) {
                if (hierarchy.getUniqueName().equals(view.hierarchyUniqueName())) {
                    bounded = hierarchy;
                }
            }
        }
        assertThat(bounded).as("%s: the cube %s names the hierarchy %s", world().implementation(),
                view.cubeName(), view.hierarchyUniqueName()).isNotNull();

        Level emptyLevel = null;
        List<String> shown = new ArrayList<>();
        for (Level level : bounded.getLevels()) {
            List<Member> members = reader.getLevelMembers(level, false);
            for (Member member : members) {
                shown.add(member.getUniqueName());
            }
            if (level.getUniqueName().equals(view.emptyLevelUniqueName())) {
                emptyLevel = level;
                assertThat(members).as("%s: the level %s above the granted top level holds no member for"
                        + " this role", world().implementation(), level.getUniqueName()).isEmpty();
            }
        }
        assertThat(emptyLevel).as("%s: the hierarchy %s names the level %s", world().implementation(),
                view.hierarchyUniqueName(), view.emptyLevelUniqueName()).isNotNull();
        assertThat(shown).as("%s: the member %s stands above the granted top level and is not shown",
                world().implementation(), view.deniedMemberUniqueName())
                .doesNotContain(view.deniedMemberUniqueName());
        assertThat(shown).as("%s: the member %s stands on a granted level and is shown",
                world().implementation(), view.visibleMemberUniqueName())
                .contains(view.visibleMemberUniqueName());
    }

    /**
     * A set the catalog knows by name stands above the cubes: the catalog answers it by name, and a
     * reader of any cube finds it, so a query on any cube may name it. A name the catalog does not
     * know is answered with nothing, so that the answer is not a yes to everything.
     */
    @Test
    void aSetTheCatalogKnowsIsFoundFromEveryCube() {
        Optional<ConformanceWorld.CatalogSetView> offered = world().catalogSetView();
        assumeTrue(offered.isPresent(), world().implementation() + " declares no set above its cubes");
        ConformanceWorld.CatalogSetView view = offered.get();
        Catalog catalog = view.connection().getCatalog();

        NamedSet known = catalog.getNamedSet(view.setName());
        assertThat(known).as("%s: the catalog knows the set %s by name", world().implementation(),
                view.setName()).isNotNull();
        assertThat(catalog.getNamedSet(view.unknownSetName()))
                .as("%s: the catalog knows no set named %s", world().implementation(), view.unknownSetName())
                .isNull();

        for (String cubeName : view.cubeNames()) {
            Cube cube = catalog.getCubes().stream().filter(c -> c.getName().equals(cubeName)).findFirst()
                    .orElse(null);
            assertThat(cube).as("%s: the catalog has a cube %s", world().implementation(), cubeName)
                    .isNotNull();
            NamedSet found = cube.getCatalogReader(null).getNamedSet(List.of(new ByName(view.setName())));
            assertThat(found).as("%s: a reader of the cube %s finds the set %s the catalog knows",
                    world().implementation(), cubeName, view.setName()).isNotNull();
        }
    }

    /**
     * Every level says what kind of value the keys of its members hold, and the answer is never a guess.
     * A level that says nothing answers {@code TYPE_OTHER}, which a reader is free to read as text; but a
     * level whose members really hold numbers as keys may not call them text, because a client that writes
     * a metadata document takes that answer literally.
     */
    @Test
    void everyLevelSaysWhatKindOfValueItsKeysHold() {
        CatalogReader reader = world().connection().getCatalogReader();
        int levelsWithANumberForAKey = 0;
        for (Cube cube : cubes()) {
            for (Hierarchy hierarchy : cube.getHierarchies()) {
                if (hierarchy.getDimension().isMeasures()
                        || world().connection().getRole().getAccess(hierarchy) == AccessHierarchy.NONE) {
                    continue;
                }
                for (Level level : hierarchy.getLevels()) {
                    Property.Datatype kind = level.getKeyType();
                    assertThat(kind).as("%s: level %s says nothing at all about its keys",
                            world().implementation(), level.getUniqueName()).isNotNull();
                    if (level.isAll() || !holdsANumberForAKey(reader, level)) {
                        continue;
                    }
                    levelsWithANumberForAKey++;
                    assertThat(kind).as("%s: the members of level %s hold numbers as keys, so the level may"
                            + " not answer that its keys are text", world().implementation(),
                            level.getUniqueName()).isNotEqualTo(Property.Datatype.TYPE_STRING);
                }
            }
        }
        assumeTrue(levelsWithANumberForAKey > 0,
                world().implementation() + ": no level of this catalog holds a number as a member key");
    }

    /** Whether the first member of this level answers a number when asked for its key. */
    private static boolean holdsANumberForAKey(CatalogReader reader, Level level) {
        List<Member> members = reader.getLevelMembers(level, false);
        if (members.isEmpty()) {
            return false;
        }
        // the name of the property, not the constant: the kit knows the api and nothing else
        Object key = members.getFirst().getPropertyValue("KEY");
        return key instanceof Number;
    }

    /**
     * A member is equal to itself and to nothing else the reader hands out. The engine tells members apart
     * by identity, so an implementation whose equality is looser than that quietly merges two points of a
     * cube: a set keeps one where it should keep two, and a tuple matches where it should not.
     *
     * <p>Stricter is allowed -- an art may ask for the key as well as the name -- because a stricter
     * equality never merges what the engine keeps apart.
     */
    @Test
    void aMemberIsEqualToItselfAndToNothingElseTheReaderHandsOut() {
        CatalogReader reader = world().connection().getCatalogReader();
        for (Cube cube : cubes()) {
            for (Hierarchy hierarchy : cube.getHierarchies()) {
                if (world().connection().getRole().getAccess(hierarchy) == AccessHierarchy.NONE) {
                    continue;
                }
                for (Level level : hierarchy.getLevels()) {
                    // a fixture is small; a handful per level is enough to catch a looser equality
                    List<Member> members = reader.getLevelMembers(level, false);
                    List<Member> some = members.size() > 8 ? members.subList(0, 8) : members;
                    for (Member one : some) {
                        assertThat(one.equals(one)).as("%s: the member %s is not equal to itself",
                                world().implementation(), one.getUniqueName()).isTrue();
                        assertThat(one.hashCode()).as("%s: the member %s answers two hash codes in a row",
                                world().implementation(), one.getUniqueName()).isEqualTo(one.hashCode());
                        for (Member other : some) {
                            if (one == other) {
                                continue;
                            }
                            assertThat(one.equals(other)).as("%s: the members %s and %s are two objects of"
                                    + " one level and must not be equal", world().implementation(),
                                    one.getUniqueName(), other.getUniqueName()).isFalse();
                        }
                    }
                }
            }
        }
    }

    /**
     * A level that hides members leaves gaps, not blanks: nothing a reader hands out on such a level, or
     * under a member above it, is a member the level hides. The hierarchy says so of itself, so that a
     * client knows a parent's children need not all stand on the next level down.
     */
    @Test
    void aLevelThatHidesMembersLeavesGapsAndNotBlanks() {
        Optional<ConformanceWorld.RaggedView> offered = world().raggedView();
        assumeTrue(offered.isPresent(), world().implementation() + " brings no level that hides members");
        // reading members may go to a source, which an art may only do inside its own scope
        CatalogReader reader = offered.get().connection().getCatalogReader().withLocus();

        List<Level> hiding = new ArrayList<>();
        for (Cube cube : offered.get().connection().getCatalog().getCubes()) {
            for (Hierarchy hierarchy : cube.getHierarchies()) {
                for (Level level : hierarchy.getLevels()) {
                    if (level.getHideMemberCondition() != HideMemberCondition.NEVER) {
                        hiding.add(level);
                        assertThat(hierarchy.isRagged()).as("%s: the hierarchy %s says it is read with gaps,"
                                + " because its level %s hides members", world().implementation(),
                                hierarchy.getUniqueName(), level.getUniqueName()).isTrue();
                    }
                }
            }
        }
        assertThat(hiding).as("%s: the catalog of this view has a level that hides members",
                world().implementation()).isNotEmpty();

        for (Level level : hiding) {
            for (Member member : reader.getLevelMembers(level, false)) {
                assertThat(member.isHidden()).as("%s: the level %s hands out %s, which it hides",
                        world().implementation(), level.getUniqueName(), member.getUniqueName()).isFalse();
            }
            List<? extends Level> levels = level.getHierarchy().getLevels();
            int depth = levels.indexOf(level);
            if (depth <= 0) {
                continue;
            }
            for (Member above : reader.getLevelMembers(levels.get(depth - 1), false)) {
                for (Member child : reader.getMemberChildren(above)) {
                    assertThat(child.isHidden()).as("%s: %s is handed out under %s, though its level hides it",
                            world().implementation(), child.getUniqueName(), above.getUniqueName()).isFalse();
                }
            }
        }
    }

    /** A name as a query writes it, so that a promise may ask a reader for something by name. */
    private record ByName(String name) implements NameSegment {

        @Override
        public String getName() {
            return name;
        }

        @Override
        public Quoting getQuoting() {
            return Quoting.QUOTED;
        }

        @Override
        public List<NameSegment> getKeyParts() {
            return null;
        }

        @Override
        public boolean matches(String other) {
            return name.equals(other);
        }

        @Override
        public void toString(StringBuilder buf) {
            buf.append('[').append(name).append(']');
        }
    }
}
