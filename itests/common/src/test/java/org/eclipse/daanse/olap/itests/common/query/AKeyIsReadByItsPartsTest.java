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
package org.eclipse.daanse.olap.itests.common.query;

import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.on;

import java.util.List;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.model.ValueKind;
import org.eclipse.daanse.olap.metadata.relational.LevelColumns;
import org.eclipse.daanse.olap.metadata.relational.PhysicalColumnDef;
import org.eclipse.daanse.olap.metadata.relational.RelationalSource;
import org.eclipse.daanse.olap.metadata.relational.TableDef;
import org.eclipse.daanse.olap.provider.api.spi.MemberSpec;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;

/** A member's key read by its parts, KEY0..KEYn, plain or with TYPED, as a table view's client reads it. */
class AKeyIsReadByItsPartsTest {

    private static final TableDef LOCKS = new TableDef("lock", null, TableDef.Kind.TABLE, null);

    private static final World MOSELLE = World.of(Olap.catalog("Moselle")
            .description("The locks of the German Moselle, numbered upstream from Koblenz.")
            .cube("Passages", c -> c.description("The ships that passed a lock.")
                    .dimension("Lock", d -> d.description("A lock, known by its number and named after its town.")
                            .hierarchy(h -> h.allMember("All Locks").rows(RelationalSource.Table.of(LOCKS),
                                    column("lock_no", ValueKind.INTEGER))
                                    .level("Lock", l -> l.uniqueMembers().columns(new LevelColumns(
                                            List.of(column("lock_no", ValueKind.INTEGER)),
                                            column("town", ValueKind.STRING), null, null, List.of(), null)))))
                    .measure("Ships", m -> m.description("The ships that passed.")))
            .build(), store -> {
                store.members("Lock").addPath(MemberSpec.of(1, "Koblenz")).addPath(MemberSpec.of(2, "Lehmen"))
                        .addPath(MemberSpec.of(3, "Müden"));
                store.fact("Passages").at("Lock", 1).value("Ships", 40).add();
                store.fact("Passages").at("Lock", 2).value("Ships", 25).add();
                store.fact("Passages").at("Lock", 3).value("Ships", 15).add();
            });

    private static PhysicalColumnDef column(String name, ValueKind type) {
        return new PhysicalColumnDef(name, LOCKS, type, null, null, false);
    }

    @AfterAll
    static void close() {
        MOSELLE.close();
    }

    private static String keyOf(String member, String call) {
        return "WITH MEMBER [Measures].[Key] AS " + member + call + " SELECT {[Measures].[Key]} ON 0 FROM [Passages]";
    }

    @Test
    void theFirstPartIsTheKey() {
        assertThatMdx(MOSELLE.run(keyOf("[Lock].[Lock].[Lehmen]", ".Properties(\"KEY0\")")))
                .cell(on("Measures", "Key")).hasNumber(2);
    }

    @Test
    void typedTheFirstPartIsTheKeyInItsType() {
        assertThatMdx(MOSELLE.run(keyOf("[Lock].[Lock].[Müden]", ".Properties(\"KEY0\", TYPED)")))
                .cell(on("Measures", "Key")).hasNumber(3);
    }

    @Test
    void aPartBeyondTheKeyIsNothing() {
        assertThatMdx(MOSELLE.run(keyOf("[Lock].[Lock].[Koblenz]", ".Properties(\"KEY1\", TYPED)")))
                .cell(on("Measures", "Key")).isEmpty();
    }

    @Test
    void theMembersAreFilteredByTheirTypedKey() {
        assertThatMdx(MOSELLE.run("""
                WITH MEMBER [Lock].[Lock].[Upstream] AS
                  Aggregate(Filter([Lock].[Lock].[Lock].Members, [Lock].[Lock].CurrentMember.Properties("KEY0", TYPED) > 1))
                SELECT {[Measures].[Ships]} ON 0 FROM [Passages] WHERE [Lock].[Lock].[Upstream]
                """)).cell(on("Measures", "Ships")).hasNumber(40);
    }
}
