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
package org.eclipse.daanse.olap.query.base;

import static org.assertj.core.api.Assertions.assertThat;
import static org.eclipse.daanse.olap.query.base.StatementRouter.Kind.DMV;
import static org.eclipse.daanse.olap.query.base.StatementRouter.Kind.MDX;
import static org.eclipse.daanse.olap.query.base.StatementRouter.Kind.SQL;

import org.junit.jupiter.api.Test;

class StatementRouterTest {

    @Test
    void aSystemTableMakesADmv() {
        assertThat(StatementRouter.classify("SELECT * FROM $SYSTEM.DBSCHEMA_CATALOGS"))
                .isEqualTo(DMV);
        assertThat(StatementRouter.classify(
                "select CATALOG_NAME from $system.DBSCHEMA_CATALOGS where CATALOG_NAME = 'x'"))
                .isEqualTo(DMV);
        assertThat(StatementRouter.classify("SELECT\n  *\nFROM\n  $SYSTEM.MDSCHEMA_CUBES"))
                .isEqualTo(DMV);
    }

    @Test
    void systemRestrictSchemaIsADmvToo() {
        assertThat(StatementRouter.classify(
                "SELECT * FROM SYSTEMRESTRICTSCHEMA($SYSTEM.MDSCHEMA_MEMBERS,"
                        + " [CATALOG_NAME] = 'FoodMart')")).isEqualTo(DMV);
        assertThat(StatementRouter.classify(
                "Select * from SYSTEMRESTRICTSCHEMA ( $System.Discover_csdl_metadata,"
                        + " [CATALOG_NAME] = 'x' )")).isEqualTo(DMV);
    }

    @Test
    void aSystemSpelledInsideNamesOrLiteralsDoesNotReroute() {
        assertThat(StatementRouter.classify(
                "SELECT [FROM $SYSTEM.Fake] ON COLUMNS FROM [Cube]")).isEqualTo(MDX);
        assertThat(StatementRouter.classify(
                "SELECT [Measures].[X] ON 0 FROM [Cube] WHERE [Dim].[from $SYSTEM.y]"))
                .isEqualTo(MDX);
    }

    @Test
    void mdxReadsAsMdx() {
        assertThat(StatementRouter.classify(
                "SELECT [Measures].Members ON COLUMNS FROM [Cube]")).isEqualTo(MDX);
        assertThat(StatementRouter.classify(
                "WITH MEMBER [Measures].[m] AS 1 SELECT FROM [Cube]")).isEqualTo(MDX);
        assertThat(StatementRouter.classify(
                "DRILLTHROUGH SELECT FROM [Cube]")).isEqualTo(MDX);
        assertThat(StatementRouter.classify("REFRESH CUBE [Cube]")).isEqualTo(MDX);
        assertThat(StatementRouter.classify("BEGIN TRANSACTION")).isEqualTo(MDX);
        assertThat(StatementRouter.classify("SELECT FROM [Cube]")).isEqualTo(MDX);
    }

    @Test
    void sqlReadsAsSql() {
        assertThat(StatementRouter.classify(
                "SELECT name, id FROM customers WHERE id = 1")).isEqualTo(SQL);
        assertThat(StatementRouter.classify("select count(*) from sales")).isEqualTo(SQL);
    }

    @Test
    void leadingCommentsAndWhitespaceCarryNoMeaning() {
        assertThat(StatementRouter.classify(
                "  /* a comment */ SELECT * FROM $SYSTEM.MDSCHEMA_CUBES")).isEqualTo(DMV);
        assertThat(StatementRouter.classify(
                "-- line comment\nSELECT [M].[x] ON 0 FROM [Cube]")).isEqualTo(MDX);
        assertThat(StatementRouter.classify(
                "// slashes too\nSELECT a FROM b")).isEqualTo(SQL);
    }

    @Test
    void aStatementBeginsBehindItsLeadingComments() {
        assertThat(StatementRouter.withoutLeadingComments(" /* a */ -- b\n// c\n SELECT 1 /* d */"))
                .isEqualTo("SELECT 1 /* d */");
        assertThat(StatementRouter.withoutLeadingComments("-- no line end")).isEmpty();
        assertThat(StatementRouter.withoutLeadingComments(null)).isEmpty();
    }

    @Test
    void theUnclassifiableDefaultsToMdxSoTheParserStatesTheError() {
        assertThat(StatementRouter.classify("")).isEqualTo(MDX);
        assertThat(StatementRouter.classify(null)).isEqualTo(MDX);
        assertThat(StatementRouter.classify("GARBAGE IN")).isEqualTo(MDX);
        assertThat(StatementRouter.classify("/* only a comment */")).isEqualTo(MDX);
    }

    @Test
    void anEscapedBracketInsideANameDoesNotEndTheName() {
        assertThat(StatementRouter.classify("SELECT [a]] FROM $SYSTEM.x] ON 0 FROM [Cube]")).isEqualTo(MDX);
    }

    @Test
    void anAxisWithoutABracketedCubeIsMdx() {
        assertThat(StatementRouter.classify("select {m} on 0 from C")).isEqualTo(MDX);
        assertThat(StatementRouter.classify("SELECT {[Measures].[m]} ON ROWS FROM Sales")).isEqualTo(MDX);
        assertThat(StatementRouter.classify("EXPLAIN PLAN FOR SELECT FROM [C]")).isEqualTo(MDX);
        assertThat(StatementRouter.classify("COMMIT TRANSACTION")).isEqualTo(MDX);
    }

    @Test
    void insertDeleteAndACommonTableExpressionAreSql() {
        assertThat(StatementRouter.classify("INSERT INTO t VALUES (1)")).isEqualTo(SQL);
        assertThat(StatementRouter.classify("delete from t where id = 1")).isEqualTo(SQL);
        assertThat(StatementRouter.classify("WITH recent AS (SELECT * FROM sales) SELECT * FROM recent")).isEqualTo(SQL);
        assertThat(StatementRouter.classify("with t (a, b) as (select 1, 2) select a from t")).isEqualTo(SQL);
        assertThat(StatementRouter.classify("WITH SET [S] AS {} SELECT [S] ON 0 FROM [C]")).isEqualTo(MDX);
        // the documented limit of the heuristic: a bracketed SQL table reads as MDX
        assertThat(StatementRouter.classify("SELECT a FROM [table]")).isEqualTo(MDX);
    }

    @Test
    void anUnclosedCommentReadsAsMdx() {
        assertThat(StatementRouter.classify("/* never closed SELECT a FROM b")).isEqualTo(MDX);
        assertThat(StatementRouter.classify("-- no line end")).isEqualTo(MDX);
    }

    @Test
    void theSystemTableNeedsAFromOrAnOpeningParenthesisRightBeforeIt() {
        assertThat(StatementRouter.classify("FROM $SYSTEM.DISCOVER_SESSIONS")).isEqualTo(DMV);
        assertThat(StatementRouter.classify("SELECT * FROM\n\t$SYSTEM.MDSCHEMA_CUBES")).isEqualTo(DMV);
        assertThat(StatementRouter.classify("SELECT * FROM SYSTEMRESTRICTSCHEMA($SYSTEM.X, A = 'b')")).isEqualTo(DMV);
        // FROM as the end of a longer word is no FROM, and a $SYSTEM after anything else is no table
        assertThat(StatementRouter.classify("SELECT * XFROM $SYSTEM.X")).isEqualTo(SQL);
        assertThat(StatementRouter.classify("SELECT $SYSTEM.X FROM t")).isEqualTo(SQL);
        assertThat(StatementRouter.classify("$SYSTEM.X")).isEqualTo(MDX);
        // a name in brackets and a literal hide it, also after a closed bracket and an escaped one
        assertThat(StatementRouter.classify("SELECT [a]]b] FROM [c] WHERE x = '$SYSTEM.' ON 0")).isEqualTo(MDX);
        assertThat(StatementRouter.classify("SELECT [a] FROM $SYSTEM.X")).isEqualTo(DMV);
    }

    @Test
    void commentsOfEveryKindInARowAreAllSkipped() {
        assertThat(StatementRouter.classify("/* a */ -- b\n// c\n  SELECT a FROM b")).isEqualTo(SQL);
        assertThat(StatementRouter.classify("/**/SELECT a FROM b")).isEqualTo(SQL);
        // one dash or one slash opens no comment: the statement starts there and reads as nothing known
        assertThat(StatementRouter.classify("-x\nSELECT a FROM b")).isEqualTo(MDX);
        assertThat(StatementRouter.classify("/x\nSELECT a FROM b")).isEqualTo(MDX);
        assertThat(StatementRouter.classify("-")).isEqualTo(MDX);
        assertThat(StatementRouter.classify("/")).isEqualTo(MDX);
    }

    /** Excel's offline cube: refused before the MDX parser, which does not know the statement. */
    @Test
    void aLocalCubeIsAskedForByCreateGlobalCube() {
        assertThat(StatementRouter.asksForALocalCube("CREATE GLOBAL CUBE [Sales] STORAGE 'C:\\x\\Sales.cub' FROM [Sales]"
                + " ( MEASURE [Sales].[Unit Sales], DIMENSION [Sales].[Gender].[Gender] ( LEVEL [(All)], LEVEL [Gender] ) )"))
                .isTrue();
        assertThat(StatementRouter.asksForALocalCube("/* offline */\n create   global\tcube [x] STORAGE 'x' FROM [y]")).isTrue();
        assertThat(StatementRouter.asksForALocalCube("CREATE SESSION MEMBER [Sales].[Measures].[x] AS 1")).isFalse();
        assertThat(StatementRouter.asksForALocalCube("CREATE GLOBAL SET [x] AS {}")).isFalse();
    }
}
