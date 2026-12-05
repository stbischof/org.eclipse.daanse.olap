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

import java.util.List;

import org.eclipse.daanse.olap.api.element.Cube;
import org.eclipse.daanse.olap.api.element.Hierarchy;
import org.eclipse.daanse.olap.api.element.Level;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.execution.Statement;
import org.junit.jupiter.api.Test;

/**
 * What the engine promises about the way it asks for data, rather than about the answer; the count of
 * questions comes from a {@link CountingWorld}.
 *
 * <p>That a value is asked for at all is not promised: an implementation may answer from what it kept from an
 * earlier question, and that is right, not wrong. What is promised is the shape of the asking when it
 * happens.
 */
public abstract class SourceContract {

    /** The catalog under test, counting what was asked of it. */
    protected abstract CountingWorld world();

    private Cube cubeWithAMeasureAndAHierarchy() {
        for (Cube cube : world().connection().getCatalog().getCubes()) {
            boolean stored = cube.getMeasures().stream().anyMatch(m -> !m.isCalculated());
            boolean named = cube.getHierarchies().stream()
                    .anyMatch(h -> !h.getDimension().isMeasures() && !h.getLevels().isEmpty());
            if (stored && named) {
                return cube;
            }
        }
        return null;
    }

    private void ask(String mdx) {
        Statement statement = world().connection().createStatement();
        try {
            statement.executeQuery(mdx).getAxes().forEach(axis -> axis.getPositions().size());
        } finally {
            statement.close();
        }
    }

    /**
     * The engine gathers what it needs and asks in rounds; it does not ask once per cell. A query over
     * few cells cannot show the difference, so such a world is skipped rather than passed.
     */
    @Test
    void theDataIsAskedForInRoundsRatherThanOncePerCell() {
        Cube cube = cubeWithAMeasureAndAHierarchy();
        assumeTrue(cube != null, "the catalog holds no cube with a measure and a hierarchy of its own");
        Member measure = cube.getMeasures().stream().filter(m -> !m.isCalculated()).findFirst().orElseThrow();
        Hierarchy hierarchy = cube.getHierarchies().stream()
                .filter(h -> !h.getDimension().isMeasures() && !h.getLevels().isEmpty()).findFirst().orElseThrow();

        Level widest = hierarchy.getLevels().getFirst();
        int places = 0;
        for (Level level : hierarchy.getLevels()) {
            List<Member> members = world().connection().getCatalogReader().getLevelMembers(level, false);
            if (members.size() > places) {
                places = members.size();
                widest = level;
            }
        }
        assumeTrue(places >= 4, "no level holds enough places for rounds to differ from one ask per cell");

        world().forgetWhatWasAsked();
        ask("SELECT {" + measure.getUniqueName() + "} ON 0, {" + widest.getUniqueName() + ".Members} ON 1 FROM ["
                + cube.getName() + "]");

        assertThat(world().cellsAsked()).as("%s: %s places asked of the data behind %s",
                world().implementation(), places, cube.getName()).isLessThan(places);
    }
}
