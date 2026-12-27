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
 *   Stefan Bischof (bipolis.org) - initial
 */
package org.eclipse.daanse.olap.itests.common.evaluator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.eclipse.daanse.olap.testkit.result.Expect.expect;
import static org.eclipse.daanse.olap.testkit.result.Expect.value;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;

import org.eclipse.daanse.mdx.model.api.expression.operation.FunctionOperationAtom;
import org.eclipse.daanse.olap.api.DataType;
import org.eclipse.daanse.olap.api.calc.Calc;
import org.eclipse.daanse.olap.api.calc.compiler.ExpressionCompiler;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.evaluator.Evaluator;
import org.eclipse.daanse.olap.api.function.FunctionMetaData;
import org.eclipse.daanse.olap.api.function.FunctionService;
import org.eclipse.daanse.olap.api.query.component.ResolvedFunCall;
import org.eclipse.daanse.olap.calc.base.nested.AbstractNestedStringCalc;
import org.eclipse.daanse.olap.function.core.AbstractFunctionDefinition;
import org.eclipse.daanse.olap.function.core.FunctionMetaDataR;
import org.eclipse.daanse.olap.function.core.FunctionParameterR;
import org.eclipse.daanse.olap.function.core.resolver.ParametersCheckingFunctionDefinitionResolver;
import org.eclipse.daanse.olap.function.services.standard.StandardFunctions;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.model.CatalogDef;
import org.eclipse.daanse.olap.testkit.world.ProfileProbe;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;

/**
 * A compiled expression says which hierarchies it depends on. Where the context asks for it, every such
 * claim is put to the test: the expression is worked out again with a hierarchy it says it does not need
 * moved to another member, and it must answer the same. A claim that does not hold stops the query.
 * <p>
 * Until now nothing armed that check. It was wired for one kind of catalog and read by a handful of tests
 * that only wanted to know whether it was on; the setting's default is off, so it never ran. These are the
 * first cases that turn it on, and they go red two ways: if an answer changes while the check moves the
 * context around, or if the check raises an alarm that does not hold.
 *
 * <pre>
 * Store            Amount
 * ├─ DE              30
 * │  ├─ Berlin       10
 * │  └─ Jena         20
 * └─ FR              40
 * Time: 2025, 2026
 * </pre>
 */
class ClaimedIndependenceIsPutToTheTestTest {

    static final CatalogDef SHOP = Olap.catalog("Shop")
            .cube("Sales", c -> c
                    .dimension("Store", d -> d.hierarchy(h -> h.level("Country").level("City")))
                    .dimension("Time", d -> d.hierarchy(h -> h.level("Year")))
                    .measure("Amount")
                    .calculatedMember("Double", "[Measures].[Amount] * 2")
                    .calculatedMember("Share", "[Measures].[Amount] / ([Measures].[Amount], [Store].[Store].[DE])"))
            .build();

    static World checking() {
        return World.of(SHOP, store -> store
                .fact("Sales").at("Store", "DE", "Berlin").at("Time", "2025").value("Amount", 10).add()
                .fact("Sales").at("Store", "DE", "Jena").at("Time", "2026").value("Amount", 20).add()
                .fact("Sales").at("Store", "FR", "Paris").at("Time", "2026").value("Amount", 40).add())
                .config("testExpDependencies", 3);
    }


    @Test
    void theEngineAnswersTheSameWhileEveryClaimIsBeingChecked() {
        try (World world = checking()) {
            assertThat(world.connection().getContext().getConfig().testExpDependencies()).isEqualTo(3);
            assertThatMdx(world.run("SELECT {[Measures].[Amount], [Measures].[Double]} ON 0,"
                    + " [Store].[Store].[Country].Members ON 1 FROM [Sales]"))
                    .matches(expect().at("DE", "Amount", value(30)).at("DE", "Double", value(60))
                            .at("FR", "Amount", value(40)).at("FR", "Double", value(80)));
        }
    }

    @Test
    void aFormulaThatReachesForAnotherMemberIsCheckedToo() {
        try (World world = checking()) {
            assertThatMdx(world.run("SELECT {[Measures].[Share]} ON 0,"
                    + " [Store].[Store].[Country].Members ON 1 FROM [Sales]"))
                    .matches(expect().at("DE", "Share", value(1)).at("FR", "Share", value(40.0 / 30.0)));
        }
    }

    static final FunctionMetaData WHERE_AM_I = new FunctionMetaDataR(new FunctionOperationAtom("WhereAmI"),
            "the name of the current store", DataType.STRING, new FunctionParameterR[0]);

    /**
     * Reads the current member of every hierarchy but claims, by having no children, to depend on none. The
     * check moves one claimed-independent hierarchy at random, so the function reads them all: whichever
     * moves, the answer changes.
     */
    static final class WhereAmI extends AbstractFunctionDefinition {
        WhereAmI() {
            super(WHERE_AM_I);
        }

        @Override
        public Calc<?> compileCall(ResolvedFunCall call, ExpressionCompiler compiler) {
            return new AbstractNestedStringCalc(call.getType()) {
                @Override
                public String evaluateInternal(Evaluator evaluator) {
                    StringBuilder where = new StringBuilder();
                    for (Member member : evaluator.getMembers()) {
                        where.append(member.getUniqueName()).append(' ');
                    }
                    return where.toString();
                }
            };
        }
    }

    /**
     * The check has to catch a calc that claims more independence than it has. The provider handed the
     * compiler back unchanged, so the claim was never put to the test and the query answered.
     */
    @Test
    void aFalseClaimOfIndependenceIsCaught() {
        FunctionService service = StandardFunctions.standard();
        service.addResolver(new ParametersCheckingFunctionDefinitionResolver(new WhereAmI()));
        // the number of checks is capped at random against the number of evaluations, and earlier calcs use up
        // the cap; a large setting lifts it, so the claim of WhereAmI is checked every time
        // two stored measures: the check moves one hierarchy at random, and with a single measure a move of
        // [Measures] finds no other member and changes nothing
        CatalogDef twoMeasures = Olap.catalog("Shop").cube("Sales", c -> c
                .dimension("Store", d -> d.hierarchy(h -> h.level("Country").level("City")))
                .dimension("Time", d -> d.hierarchy(h -> h.level("Year")))
                .measure("Amount").measure("Count")).build();
        try (World world = World.of(twoMeasures, store -> store
                .fact("Sales").at("Store", "DE", "Berlin").at("Time", "2025").value("Amount", 10).value("Count", 1).add()
                .fact("Sales").at("Store", "FR", "Paris").at("Time", "2026").value("Amount", 40).value("Count", 2).add())
                .config("testExpDependencies", 1_000_000).functions(service)) {
            String mdx = "WITH MEMBER [Measures].[Where] AS 'WhereAmI()'"
                    + " SELECT {[Measures].[Where]} ON 0, [Store].[Store].[Country].Members ON 1 FROM [Sales]";
            // the first cell is always checked (no check has run yet that the budget of checks could count),
            // and a false claim ends the query: it is a defect of the engine, not a value of the cell
            assertThatMdx(world.run(mdx)).failed().withMessageContaining("Expression 'WhereAmI()' claims to be independent");
        }
    }

    /**
     * A statement that profiles is checked too. Profiling and the check were decorators of the compiler, one or the
     * other, and profiling trumped: a profiled statement was never checked. Both are hooks of the one compiler now
     * (compiler, C3), the profile hull innermost.
     */
    @Test
    void aFalseClaimIsCaughtWhileTheStatementProfiles() {
        FunctionService service = StandardFunctions.standard();
        service.addResolver(new ParametersCheckingFunctionDefinitionResolver(new WhereAmI()));
        CatalogDef twoMeasures = Olap.catalog("Shop").cube("Sales", c -> c
                .dimension("Store", d -> d.hierarchy(h -> h.level("Country").level("City")))
                .dimension("Time", d -> d.hierarchy(h -> h.level("Year")))
                .measure("Amount").measure("Count")).build();
        try (World world = World.of(twoMeasures, store -> store
                .fact("Sales").at("Store", "DE", "Berlin").at("Time", "2025").value("Amount", 10).value("Count", 1).add()
                .fact("Sales").at("Store", "FR", "Paris").at("Time", "2026").value("Amount", 40).value("Count", 2).add())
                .config("testExpDependencies", 1_000_000).functions(service)) {
            String mdx = "WITH MEMBER [Measures].[Where] AS 'WhereAmI()'"
                    + " SELECT {[Measures].[Where]} ON 0, [Store].[Store].[Country].Members ON 1 FROM [Sales]";
            ProfileProbe probe =
                    ProfileProbe.profiling(world, mdx);
            assertThatMdx(probe.outcome()).failed()
                    .withMessageContaining("Expression 'WhereAmI()' claims to be independent");
        }
    }

    /** Checked and profiled at once: the values stay, and the profile explains the query. */
    @Test
    void aCheckedStatementIsProfiledAndAnswersTheSame() {
        try (World world = checking()) {
            ProfileProbe probe =
                    ProfileProbe.profiling(world,
                            "SELECT {[Measures].[Amount]} ON 0 FROM [Sales]");
            assertThatMdx(probe.outcome()).succeeded();
            assertThat(probe.titles()).contains("QueryBody:");
        }
    }

    @Test
    void aQueryOverTwoHierarchiesIsCheckedInBoth() {
        try (World world = checking()) {
            assertThatMdx(world.run("SELECT {[Measures].[Amount]} ON 0,"
                    + " CrossJoin([Store].[Store].[Country].Members, [Time].[Time].[Year].Members) ON 1"
                    + " FROM [Sales]"))
                    .rows().hasSize(4);
        }
    }
}
