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
 *   Stefan Bischof (bipolis.org) - initial
 */
package org.eclipse.daanse.olap.function.def;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import org.eclipse.daanse.olap.api.function.FunctionMetaData;
import org.eclipse.daanse.olap.api.function.FunctionResolver;
import org.eclipse.daanse.olap.function.def.aggregate.count.CountResolver;
import org.eclipse.daanse.olap.function.def.crossjoin.StarCrossJoinResolver;
import org.eclipse.daanse.olap.function.def.member.members.NonFunctionMembersResolver;
import org.eclipse.daanse.olap.function.def.operators.multiply.MultiplyResolver;
import org.eclipse.daanse.olap.function.def.set.level.AllMembersFunDef;
import org.eclipse.daanse.olap.function.def.set.level.LevelMembersCalc;
import org.eclipse.daanse.olap.function.def.set.level.LevelMembersFunDef;
import org.eclipse.daanse.olap.function.def.set.level.LevelMembersResolver;
import org.eclipse.daanse.olap.function.def.set.members.MembersCalc;
import org.eclipse.daanse.olap.function.def.set.members.MembersFunDef;
import org.eclipse.daanse.olap.function.def.set.members.MembersResolver;
import org.eclipse.daanse.olap.function.def.tuplecount.TupleCountResolver;
import org.eclipse.daanse.olap.function.def.vba.round.RoundFunDef;
import org.junit.jupiter.api.Test;

class FunctionGroupTest {

    /** The packages of function definitions, as the sources hold them. */
    private static List<String> packages() throws Exception {
        try (Stream<Path> listed = Files.list(Path.of("src/main/java/org/eclipse/daanse/olap/function/def"))) {
            return listed.filter(Files::isDirectory).map(p -> p.getFileName().toString()).sorted().toList();
        }
    }

    @Test
    void everyPackageOfFunctionsHasAGroup() throws Exception {
        List<String> without = packages().stream().filter(p -> FunctionGroup.ofPackage(p).isEmpty()).toList();

        assertThat(without).as("a new package of functions needs its group in FunctionGroup").isEmpty();
    }

    @Test
    void noGroupNamesAPackageThatIsNotThere() throws Exception {
        List<String> named = new ArrayList<>();
        for (FunctionGroup group : FunctionGroup.values()) {
            named.addAll(group.packages());
        }

        assertThat(packages()).containsAll(named);
        assertThat(named).doesNotHaveDuplicates();
    }

    @Test
    void aDefinitionIsGroupedByItsPackage() {
        assertThat(FunctionGroup.of(RoundFunDef.class)).contains(FunctionGroup.VBA);
        assertThat(FunctionGroup.of(String.class)).isEmpty();
        assertThat(FunctionGroup.NAVIGATION.spoken()).isEqualTo("navigation");
    }

    /**
     * Two resolvers answer {@code .Count}: the one of a set lies in the package {@code aggregate}, the one of a tuple
     * in {@code tuplecount}. Each form takes the group of the resolver that offers it, whatever the order the resolvers
     * come in: the reference of the functions gave both forms the group of whichever came first, {@code set} in one
     * run and {@code aggregate} in the next.
     */
    @Test
    void aFunctionTakesTheGroupOfTheResolverThatOffersItWhateverTheOrder() {
        FunctionResolver ofASet = new CountResolver();
        FunctionResolver ofATuple = new TupleCountResolver();
        FunctionMetaData setCount = ofASet.getRepresentativeFunctionMetaDatas().get(0);
        FunctionMetaData tupleCount = ofATuple.getRepresentativeFunctionMetaDatas().get(0);
        for (List<FunctionResolver> order : List.of(List.of(ofASet, ofATuple), List.of(ofATuple, ofASet))) {
            List<String> named = order.stream().map(r -> r.getClass().getSimpleName()).toList();
            assertThat(FunctionGroup.of(setCount, order)).as("<Set>.Count, the resolvers in the order %s", named)
                    .contains(FunctionGroup.AGGREGATE);
            assertThat(FunctionGroup.of(tupleCount, order)).as("<Tuple>.Count, the resolvers in the order %s", named)
                    .contains(FunctionGroup.SET);
        }
    }

    /**
     * The members of a level and of a hierarchy are a step through the hierarchy, as those of a dimension are, though
     * their definitions lie in the package {@code set}: three resolvers answer {@code .Members} and each form reads
     * {@code navigation}, whatever the order, and so does a call by the class of its definition. The members of a level
     * with its calculated ones beside them ({@code AllMembers}, in the same package) and the cross join written as
     * {@code *} stay {@code set}.
     */
    @Test
    void theMembersOfALevelAndOfAHierarchyAreNavigationWhateverTheOrder() {
        FunctionResolver ofALevel = new LevelMembersResolver();
        FunctionResolver ofAHierarchy = new MembersResolver();
        FunctionResolver ofADimension = new NonFunctionMembersResolver();
        List<FunctionResolver> resolvers = List.of(ofALevel, ofAHierarchy, ofADimension);
        for (List<FunctionResolver> order : List.of(resolvers, resolvers.reversed())) {
            List<String> named = order.stream().map(r -> r.getClass().getName()).toList();
            for (FunctionResolver resolver : resolvers) {
                FunctionMetaData members = resolver.getRepresentativeFunctionMetaDatas().get(0);
                assertThat(FunctionGroup.of(members, order))
                        .as("%s, the resolvers in the order %s", members.textKey(), named)
                        .contains(FunctionGroup.NAVIGATION);
            }
        }
        for (Class<?> definition : List.of(LevelMembersFunDef.class, LevelMembersCalc.class,
                MembersFunDef.class,
                MembersCalc.class)) {
            assertThat(FunctionGroup.of(definition)).as("a call defined by %s", definition.getName())
                    .contains(FunctionGroup.NAVIGATION);
        }

        assertThat(FunctionGroup.of(AllMembersFunDef.class))
                .as("<Level>.AllMembers").contains(FunctionGroup.SET);
        assertThat(FunctionGroup.of(org.eclipse.daanse.olap.function.def.set.hierarchy.AllMembersFunDef.class))
                .as("<Hierarchy>.AllMembers").contains(FunctionGroup.SET);
        FunctionResolver crossJoin = new StarCrossJoinResolver();
        FunctionResolver multiply = new MultiplyResolver();
        FunctionMetaData setTimesSet = crossJoin.getRepresentativeFunctionMetaDatas().get(0);
        for (List<FunctionResolver> order : List.of(List.of(crossJoin, multiply), List.of(multiply, crossJoin))) {
            assertThat(FunctionGroup.of(setTimesSet, order)).as("<Set> * <Set>").contains(FunctionGroup.SET);
        }
    }

    /** What a group takes from the packages of other groups names definitions that are there. */
    @Test
    void everyDefinitionTakenFromAnotherPackageIsThere() throws Exception {
        Path def = Path.of("src/main/java/org/eclipse/daanse/olap/function/def");
        List<String> names;
        try (Stream<Path> walked = Files.walk(def)) {
            names = walked.filter(p -> p.toString().endsWith(".java"))
                    .map(p -> def.relativize(p).toString().replace(File.separatorChar, '.')).toList();
        }
        for (FunctionGroup group : FunctionGroup.values()) {
            for (String taken : group.taken()) {
                assertThat(names).as("%s takes %s", group, taken).anyMatch(n -> n.startsWith(taken));
                assertThat(FunctionGroup.ofPackage(taken.substring(0, taken.indexOf('.'))))
                        .as("%s takes %s from a package of another group", group, taken).isPresent()
                        .get().isNotEqualTo(group);
            }
        }
    }
}
