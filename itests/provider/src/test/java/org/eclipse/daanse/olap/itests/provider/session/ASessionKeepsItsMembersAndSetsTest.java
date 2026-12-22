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
package org.eclipse.daanse.olap.itests.provider.session;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;

import org.eclipse.daanse.mdx.model.api.select.SelectWithClause;
import org.eclipse.daanse.olap.api.connection.Connection;
import org.eclipse.daanse.olap.api.connection.SessionFormulas;
import org.eclipse.daanse.olap.api.element.NamedSet;
import org.eclipse.daanse.olap.api.result.Result;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.model.CatalogDef;
import org.eclipse.daanse.olap.testkit.world.World;
import org.eclipse.daanse.olap.query.base.SessionFormulaCommands;
import org.eclipse.daanse.olap.api.query.component.CreateFormula;
import org.eclipse.daanse.olap.api.query.component.DropFormula;
import org.eclipse.daanse.olap.api.query.component.QueryComponent;
import org.junit.jupiter.api.Test;

/**
 * CREATE MEMBER, CREATE SET and DROP keep calculated members and named sets for the later statements of a
 * session, as Analysis Services answers them: the session's objects are read as if the query had named them
 * in WITH; a query's own member of the same name wins, its own set of the same name is refused; a static set
 * is evaluated once, a dynamic one in each query; an object another reads cannot be dropped; and another
 * session sees none of it. The statements are parsed and run as the XMLA connector runs them.
 */
class ASessionKeepsItsMembersAndSetsTest {

    private static CatalogDef shop() {
        return Olap.catalog("Shop").cube("Sales", c -> c
                .dimension("Geo", d -> d.hierarchy(h -> h.allMember("All Geo").level("Country")))
                .dimension("Time", d -> d.hierarchy(h -> h.allMember("All Time").level("Year")))
                .measure("Amount")).build();
    }

    private static World world() {
        return World.of(shop(), store -> store
                .fact("Sales").at("Geo", "DE").at("Time", "2024").value("Amount", 10).add()
                .fact("Sales").at("Geo", "FR").at("Time", "2025").value("Amount", 20).add()
                .fact("Sales").at("Geo", "IT").at("Time", "2025").value("Amount", 30).add());
    }

    private static SelectWithClause body(World world, String text) {
        try {
            return world.context().getMdxParserProvider()
                    .newParser(text, world.context().getFunctionService().getPropertyWords()).parseSelectWithClause();
        } catch (Exception e) {
            throw new AssertionError(text, e);
        }
    }

    /** Parses a CREATE or DROP statement and runs it; the request names the cube {@code requestCube}. */
    private static void statement(Connection connection, String text, String requestCube) {
        QueryComponent component = connection.parseStatement(text);
        switch (component) {
        case CreateFormula create -> SessionFormulaCommands.create(connection, create, requestCube);
        case DropFormula drop -> SessionFormulaCommands.drop(connection, drop, requestCube);
        default -> throw new AssertionError("no CREATE or DROP: " + text);
        }
    }

    private static void statement(Connection connection, String text) {
        statement(connection, text, null);
    }

    private static void createMember(Connection connection, String body) {
        statement(connection, "CREATE MEMBER [Sales]." + body);
    }

    private static void createSet(Connection connection, String body, boolean dynamic) {
        statement(connection, "CREATE " + (dynamic ? "DYNAMIC " : "") + "SET [Sales]." + body);
    }

    private static Result run(Connection connection, String mdx) {
        return connection.execute(connection.parseQuery(mdx));
    }

    private static double value(Result result, int... at) {
        return ((Number) result.getCell(at).getValue()).doubleValue();
    }

    private static List<String> rows(Result result) {
        return result.getAxes()[1].getPositions().stream().map(p -> p.get(0).getName()).toList();
    }

    @Test
    void aMemberTheSessionCreatedIsReadByItsLaterQueries() {
        try (World world = world()) {
            Connection connection = world.context().getConnectionWithDefaultRole();
            createMember(connection, "[Measures].[Twice] AS [Measures].[Amount] * 2");

            assertThat(value(run(connection, "SELECT {[Measures].[Twice]} ON 0 FROM [Sales]"), 0)).isEqualTo(120.0);
        }
    }

    @Test
    void aNameTheSessionHasCannotBeCreatedAgain() {
        try (World world = world()) {
            Connection connection = world.context().getConnectionWithDefaultRole();
            createMember(connection, "[Measures].[Twice] AS [Measures].[Amount] * 2");
            createSet(connection, "[Some] AS {[Geo].[Geo].[DE]}", false);

            assertThatThrownBy(() -> createMember(connection, "[Measures].[Twice] AS 1"))
                    .hasMessage("The 'Twice' calculated member cannot be created because a calculated member with the"
                            + " same name already exists.");
            assertThatThrownBy(() -> createSet(connection, "[Some] AS {}", false))
                    .hasMessage("The 'Some' named set cannot be created because a set with the same name already"
                            + " exists.");
        }
    }

    @Test
    void anotherSessionSeesNothingOfIt() {
        try (World world = world()) {
            Connection connection = world.context().getConnectionWithDefaultRole();
            createSet(connection, "[Some] AS {[Geo].[Geo].[DE]}", false);

            Connection other = world.context().getConnectionWithDefaultRole();
            assertThatThrownBy(() -> run(other, "SELECT [Some] ON 0 FROM [Sales]")).hasStackTraceContaining("Some");
        }
    }

    @Test
    void theQuerysOwnMemberWinsAndItsOwnSetOfTheSameNameIsRefused() {
        try (World world = world()) {
            Connection connection = world.context().getConnectionWithDefaultRole();
            createMember(connection, "[Measures].[Twice] AS [Measures].[Amount] * 2");
            createSet(connection, "[Some] AS {[Geo].[Geo].[DE]}", false);

            assertThat(value(run(connection,
                    "WITH MEMBER [Measures].[Twice] AS 99 SELECT {[Measures].[Twice]} ON 0 FROM [Sales]"), 0))
                    .isEqualTo(99.0);
            assertThatThrownBy(() -> run(connection, "WITH SET [Some] AS {[Geo].[Geo].[FR]} SELECT [Some] ON 0 FROM [Sales]"))
                    .hasStackTraceContaining("The 'Some' named set cannot be created because a set with the same name"
                            + " already exists.");
        }
    }

    /** A static set holds what it held when it was created; a dynamic one is worked out under the query's slicer. */
    @Test
    void aStaticSetIsEvaluatedOnceAndADynamicOneInEachQuery() {
        try (World world = world()) {
            Connection connection = world.context().getConnectionWithDefaultRole();
            String sold = "Filter([Geo].[Geo].[Country].Members, [Measures].[Amount] > 0)";
            createSet(connection, "[Sold Once] AS " + sold, false);
            createSet(connection, "[Sold Here] AS " + sold, true);

            String query = "SELECT {[Measures].[Amount]} ON 0, %s ON 1 FROM [Sales] WHERE ([Time].[Time].[2024])";
            assertThat(rows(run(connection, query.formatted("[Sold Once]")))).containsExactly("DE", "FR", "IT");
            assertThat(rows(run(connection, query.formatted("[Sold Here]")))).containsExactly("DE");
        }
    }

    @Test
    void sessionObjectsReadEachOtherAndOneThatIsReadCannotBeDropped() {
        try (World world = world()) {
            Connection connection = world.context().getConnectionWithDefaultRole();
            createSet(connection, "[Two] AS {[Geo].[Geo].[DE], [Geo].[Geo].[FR]}", false);
            createMember(connection, "[Measures].[Counted] AS Count([Two])");

            assertThat(value(run(connection, "SELECT {[Measures].[Counted]} ON 0 FROM [Sales]"), 0)).isEqualTo(2.0);
            assertThatThrownBy(() -> statement(connection, "DROP SET [Sales].[Two]"))
                    .hasMessage("Unable to drop the object 'Two', because it is referenced by at least one another"
                            + " object.");
            assertThat(value(run(connection, "SELECT {[Measures].[Counted]} ON 0 FROM [Sales]"), 0))
                    .as("still there").isEqualTo(2.0);

            statement(connection, "DROP MEMBER [Sales].[Measures].[Counted]");
            statement(connection, "DROP SET [Sales].[Two]");
            assertThat(connection.getSessionFormulas().of("Sales")).isEmpty();
            assertThatThrownBy(() -> statement(connection, "DROP SET [Sales].[Two]"))
                    .hasMessage("The Two named set does not exist.");
        }
    }

    /**
     * A DROP of several names drops them one after the other and ends at the first that cannot go; the names before it
     * are gone, as both recorded servers answer (steps 105-109): DROP SET A, Unknown drops A; DROP SET C, B drops C and
     * keeps B, which a member reads.
     */
    @Test
    void aDropOfSeveralNamesDropsThemInOrderUntilOneCannotGo() {
        try (World world = world()) {
            Connection connection = world.context().getConnectionWithDefaultRole();
            createSet(connection, "[A] AS {[Geo].[Geo].[DE]}", false);
            createSet(connection, "[B] AS {[Geo].[Geo].[FR]}", false);
            createSet(connection, "[C] AS {[Geo].[Geo].[IT]}", false);
            createMember(connection, "[Measures].[Reads B] AS Count([B])");

            assertThatThrownBy(() -> statement(connection, "DROP SET [Sales].[A], [Sales].[Unknown]"))
                    .hasMessage("The Unknown named set does not exist.");
            assertThatThrownBy(() -> statement(connection, "DROP SET [Sales].[C], [Sales].[B]"))
                    .hasMessage("Unable to drop the object 'B', because it is referenced by at least one another"
                            + " object.");

            assertThat(connection.getSessionFormulas().of("Sales")).extracting(SessionFormulas.Entry::name)
                    .containsExactly("[B]", "[Measures].[Reads B]");
        }
    }

    /**
     * A catalog read anew may no longer hold what an object of the session names. The next query of the cube resolves
     * the objects again, in the order they were created, and drops the one that no longer resolves together with the
     * ones that read it; the others stay and the query runs.
     */
    @Test
    void anObjectTheCatalogNoLongerResolvesIsDroppedWithWhatReadsIt() {
        try (World world = world()) {
            Connection connection = world.context().getConnectionWithDefaultRole();
            createSet(connection, "[Some] AS {[Geo].[Geo].[DE]}", false);
            SessionFormulas store = connection.getSessionFormulas();
            // as a catalog read anew leaves them: they name a member the catalog does not hold
            store.put(new SessionFormulas.Entry("Sales", SessionFormulas.Kind.SET, "[Gone]",
                    body(world, "SET [Gone] AS {[Geo].[Geo].[XX]}"), false, false, "{[Geo].[Geo].[XX]}"));
            store.put(new SessionFormulas.Entry("Sales", SessionFormulas.Kind.MEMBER, "[Measures].[Reads Gone]",
                    body(world, "MEMBER [Measures].[Reads Gone] AS Count([Gone])"), false, false, "Count([Gone])"));
            createMember(connection, "[Measures].[Twice] AS [Measures].[Amount] * 2");

            assertThat(rows(run(connection, "SELECT {[Measures].[Twice]} ON 0, [Some] ON 1 FROM [Sales]")))
                    .containsExactly("DE");
            assertThat(store.of("Sales")).extracting(SessionFormulas.Entry::name)
                    .containsExactly("[Some]", "[Measures].[Twice]");
        }
    }

    /** A set takes a CAPTION and a DISPLAY_FOLDER, in WITH SET as in CREATE SET (MDPROPVAL_MNS_CAPTION, _DISPLAYFOLDER). */
    @Test
    void aSetTakesItsCaptionAndItsDisplayFolder() {
        try (World world = world()) {
            Connection connection = world.context().getConnectionWithDefaultRole();
            NamedSet with = connection.parseQuery(
                    "WITH SET [S] AS {[Geo].[Geo].[DE]}, CAPTION = 'Germany', DISPLAY_FOLDER = 'Probe'"
                            + " SELECT [S] ON 0 FROM [Sales]").getFormulas()[0].getNamedSet();
            assertThat(with.getCaption()).isEqualTo("Germany");
            assertThat(with.getDisplayFolder()).isEqualTo("Probe");

            createSet(connection, "[Kept] AS {[Geo].[Geo].[FR]}, CAPTION = 'France', DISPLAY_FOLDER = 'Probe'", false);
            NamedSet kept = SessionFormulaCommands
                    .resolved(connection, connection.getCatalog().lookupCube("Sales").orElseThrow()).get(0).formula()
                    .getNamedSet();
            assertThat(kept.getCaption()).as("a static set keeps its properties").isEqualTo("France");
            assertThat(kept.getDisplayFolder()).isEqualTo("Probe");
        }
    }

    @Test
    void theCubeIsNamedOrTheRequestSaysIt() {
        try (World world = world()) {
            Connection connection = world.context().getConnectionWithDefaultRole();
            String set = "CREATE SET CURRENTCUBE.[Some] AS {[Geo].[Geo].[DE]}";

            assertThatThrownBy(() -> statement(connection, set))
                    .hasMessage("No cube specified. A cube must be specified for this command to work.");
            // the first name after SET is the cube, also when it is the name of a dimension
            assertThatThrownBy(() -> statement(connection, "CREATE SET [Measures].[Some] AS {[Geo].[Geo].[DE]}"))
                    .hasMessage("The Measures cube either does not exist or has not been processed.");
            statement(connection, set, "Sales");
            assertThat(rows(run(connection, "SELECT {[Measures].[Amount]} ON 0, [Some] ON 1 FROM [Sales]")))
                    .containsExactly("DE");
        }
    }

    /** A calculated member of the session is one of the hierarchy's calculated members: in AllMembers, not Members. */
    @Test
    void aCalculatedMemberOfTheSessionIsInAllMembersAndNotInMembers() {
        try (World world = world()) {
            Connection connection = world.context().getConnectionWithDefaultRole();
            createMember(connection,
                    "[Geo].[Geo].[All Geo].[Two Countries] AS [Geo].[Geo].[DE] + [Geo].[Geo].[FR]");

            assertThat(rows(run(connection, "SELECT {[Measures].[Amount]} ON 0, [Geo].[Geo].Members ON 1 FROM [Sales]")))
                    .doesNotContain("Two Countries");
            Result all = run(connection, "SELECT {[Measures].[Amount]} ON 0, [Geo].[Geo].AllMembers ON 1 FROM [Sales]");
            assertThat(rows(all)).contains("Two Countries");
        }
    }
}
