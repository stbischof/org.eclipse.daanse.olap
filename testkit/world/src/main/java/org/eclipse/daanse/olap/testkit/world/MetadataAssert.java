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
package org.eclipse.daanse.olap.testkit.world;

import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;

import org.eclipse.daanse.olap.api.Parameter;
import org.eclipse.daanse.olap.api.catalog.CatalogReader;
import org.eclipse.daanse.olap.api.element.Cube;
import org.eclipse.daanse.olap.api.element.Dimension;
import org.eclipse.daanse.olap.api.element.DimensionType;
import org.eclipse.daanse.olap.api.element.DrillThroughAction;
import org.eclipse.daanse.olap.api.element.Hierarchy;
import org.eclipse.daanse.olap.api.element.Level;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.element.NamedSet;
import org.eclipse.daanse.olap.api.element.OlapElement;
import org.opentest4j.AssertionFailedError;

/**
 * Assertions on the metadata of a world, walking from a cube down to its levels, as a reader of the world
 * sees it; the reader of a role hides what the role may not see.
 *
 * <pre>{@code
 * MetadataAssert.thatCube(world, "Sales").hasDimensions("Measures", "Store")
 *     .dimension("Store").hierarchy("Store").hasLevels("(All)", "Country", "City");
 * }</pre>
 */
public final class MetadataAssert {

    private MetadataAssert() {
    }

    public static CubeAssert thatCube(World world, String cubeName) {
        return thatCube(world.reader(), cubeName);
    }

    /** The parameter of the catalog of this name, such as {@code MetadataAssert.thatParameter(world, "Limit")}. */
    public static ParameterAssert thatParameter(World world, String name) {
        return new ParameterAssert(world.parameter(name));
    }

    /**
     * What a parameter of the catalog says about itself: its description, whether a client may set it and what
     * it holds; the default of a parameter is an MDX expression the catalog compiles and does not hand out.
     */
    public static final class ParameterAssert {

        private final Parameter parameter;

        ParameterAssert(Parameter parameter) {
            this.parameter = parameter;
        }

        public Parameter parameter() {
            return parameter;
        }

        public ParameterAssert hasDescription(String description) {
            return check("description", description, parameter.getDescription());
        }

        /** The value a client set, {@code null} while the default of the catalog still applies. */
        public ParameterAssert hasValue(Object value) {
            return check("value", value, parameter.getValue());
        }

        public ParameterAssert isModifiable() {
            return check("modifiable", true, parameter.isModifiable());
        }

        public ParameterAssert isNotModifiable() {
            return check("modifiable", false, parameter.isModifiable());
        }

        private ParameterAssert check(String what, Object expected, Object actual) {
            if (!Objects.equals(expected, actual)) {
                throw new AssertionFailedError(what + " of parameter " + parameter.getName() + "\nexpected: "
                        + expected + "\nactual:   " + actual, expected, actual);
            }
            return this;
        }
    }

    /** The cube as this reader sees it, such as {@code world.reader("Guest")}. */
    public static CubeAssert thatCube(CatalogReader reader, String cubeName) {
        return new CubeAssert(reader, World.cube(reader, cubeName));
    }

    private static <T extends OlapElement> T named(String what, List<T> elements, String name,
            Function<T, String> key) {
        return elements.stream().filter(e -> key.apply(e).equals(name)).findFirst()
                .orElseThrow(() -> new AssertionError("No " + what + " " + name + " among "
                        + elements.stream().map(key).toList()));
    }

    private static List<String> names(List<? extends OlapElement> elements) {
        return elements.stream().map(OlapElement::getName).toList();
    }

    public static final class CubeAssert extends ElementAssert<CubeAssert, Cube> {

        CubeAssert(CatalogReader reader, Cube cube) {
            super(reader, cube);
        }

        /** The names of the dimensions the reader sees, the measures included. */
        public CubeAssert hasDimensions(String... names) {
            return checkNames("dimensions", List.of(names), names(reader.getCubeDimensions(element)));
        }

        /** The names of the stored measures the reader lists. */
        public CubeAssert hasMeasures(String... names) {
            Hierarchy measures = reader.getCubeDimensions(element).stream().filter(Dimension::isMeasures)
                    .findFirst().map(d -> reader.getDimensionHierarchies(d).get(0)).orElse(null);
            // stored ones asked for explicitly: the roots of the hierarchy hold the calculated measures as well
            List<String> actual = measures == null ? List.of() : names(World.storedRoots(reader, measures));
            return checkNames("measures", List.of(names), actual);
        }

        public CubeAssert hasNamedSets(String... names) {
            return checkNames("named sets", List.of(names),
                    Arrays.stream(element.getNamedSets()).map(NamedSet::getName).toList());
        }

        public CubeAssert hasDrillThroughActions(String... names) {
            return checkNames("drill-through actions", List.of(names),
                    element.getDrillThroughActions().stream().map(DrillThroughAction::getName).toList());
        }

        /** The unique names of the elements the default drill-through action returns. */
        public CubeAssert hasDefaultDrillThroughReturning(String... uniqueNames) {
            DrillThroughAction action = element.getDefaultDrillThroughAction();
            List<String> actual = action == null ? List.of()
                    : action.getOlapElements().stream().map(OlapElement::getUniqueName).toList();
            return checkNames("default drill-through action", List.of(uniqueNames), actual);
        }

        public DimensionAssert dimension(String name) {
            return new DimensionAssert(reader,
                    named("dimension", reader.getCubeDimensions(element), name, OlapElement::getName));
        }

        /** The hierarchy of this unique name, such as {@code "[Store].[Store]"}. */
        public HierarchyAssert hierarchy(String uniqueName) {
            List<Hierarchy> all = reader.getCubeDimensions(element).stream()
                    .flatMap(d -> reader.getDimensionHierarchies(d).stream()).toList();
            return new HierarchyAssert(reader, named("hierarchy", all, uniqueName, OlapElement::getUniqueName));
        }

        /** The member of this MDX name, resolved in this cube the way a query resolves it. */
        public MemberAssert member(String mdxName) {
            return new MemberAssert(reader, World.member(reader, element, mdxName));
        }

        public MemberAssert measure(String name) {
            return member("[Measures].[" + name.replace("]", "]]") + "]");
        }
    }

    public static final class DimensionAssert extends ElementAssert<DimensionAssert, Dimension> {

        DimensionAssert(CatalogReader reader, Dimension dimension) {
            super(reader, dimension);
        }

        public DimensionAssert hasHierarchies(String... names) {
            return checkNames("hierarchies", List.of(names), names(reader.getDimensionHierarchies(element)));
        }

        public DimensionAssert hasType(DimensionType type) {
            return check("type", type, element.getDimensionType());
        }

        public HierarchyAssert hierarchy(String name) {
            return new HierarchyAssert(reader,
                    named("hierarchy", reader.getDimensionHierarchies(element), name, OlapElement::getName));
        }
    }

    public static final class HierarchyAssert extends ElementAssert<HierarchyAssert, Hierarchy> {

        HierarchyAssert(CatalogReader reader, Hierarchy hierarchy) {
            super(reader, hierarchy);
        }

        public HierarchyAssert hasLevels(String... names) {
            return checkNames("levels", List.of(names), names(reader.getHierarchyLevels(element)));
        }

        /** The unique name of the member a query takes when it names nothing of this hierarchy. */
        public HierarchyAssert hasDefaultMember(String uniqueName) {
            Member member = reader.getHierarchyDefaultMember(element);
            return check("default member", uniqueName, member == null ? null : member.getUniqueName());
        }

        /** The name of the all member; {@code null} for a hierarchy without one. */
        public HierarchyAssert hasAllMember(String name) {
            return check("all member", name, element.hasAll() ? element.getAllMember().getName() : null);
        }

        public HierarchyAssert hasRootMembers(String... names) {
            return checkNames("root members", List.of(names), names(reader.getHierarchyRootMembers(element)));
        }

        public LevelAssert level(String name) {
            return new LevelAssert(reader, named("level", reader.getHierarchyLevels(element), name,
                    OlapElement::getName));
        }
    }

    public static final class LevelAssert extends ElementAssert<LevelAssert, Level> {

        LevelAssert(CatalogReader reader, Level level) {
            super(reader, level);
        }

        public LevelAssert hasDepth(int depth) {
            return check("depth", depth, element.getDepth());
        }

        /** The names of the members of the level, calculated members left out. */
        public LevelAssert hasMembers(String... names) {
            return checkNames("members", List.of(names), names(reader.getLevelMembers(element, false)));
        }

        /** The number of members of the level, counted exactly. */
        public LevelAssert hasCardinality(int cardinality) {
            return check("cardinality", cardinality, reader.getLevelCardinality(element, false, true));
        }
    }
}
