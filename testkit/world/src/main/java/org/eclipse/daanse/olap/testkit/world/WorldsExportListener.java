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
package org.eclipse.daanse.olap.testkit.world;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;

import org.junit.platform.launcher.TestExecutionListener;
import org.junit.platform.launcher.TestPlan;

/**
 * Exports the worlds when a run of them ends: with the {@link WorldLedger} on ({@code -Ddaanse.worldledger=<dir>}),
 * the sources named ({@code -Ddaanse.worldledger.sources=<test sources root>}) and the export named
 * ({@code -Ddaanse.worldledger.export=<file>}), the run starts with an empty ledger and ends by writing the export
 * ({@link WorldsExport}) -- so that every run of the worlds module writes them out as data.
 */
public final class WorldsExportListener implements TestExecutionListener {

    static final String SOURCES = "daanse.worldledger.sources";
    static final String EXPORT = "daanse.worldledger.export";

    @Override
    public void testPlanExecutionStarted(TestPlan plan) {
        String ledger = System.getProperty(WorldLedger.PROPERTY);
        if (ledger == null || System.getProperty(EXPORT) == null) {
            return;
        }
        // what an earlier run left in the ledger would join this run's export
        try (Stream<Path> old = Files.exists(Path.of(ledger)) ? Files.list(Path.of(ledger)) : Stream.empty()) {
            for (Path file : old.filter(f -> f.getFileName().toString().matches("worlds-\\d+\\.jsonl")).toList()) {
                Files.delete(file);
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Override
    public void testPlanExecutionFinished(TestPlan plan) {
        String ledger = System.getProperty(WorldLedger.PROPERTY);
        String sources = System.getProperty(SOURCES);
        String export = System.getProperty(EXPORT);
        if (ledger == null || sources == null || export == null || !Files.isDirectory(Path.of(ledger))) {
            return;
        }
        try {
            // the folder the small worlds wrote their model files to, where the run wrote them
            String models = System.getProperty("daanse.worlds.model.export");
            int[] counts = WorldsExport.write(Path.of(sources), Path.of(ledger), Path.of(export),
                    models == null ? null : Path.of(models));
            System.out.println("worlds export: " + counts[0] + " worlds, " + counts[1] + " tests with MDX, " + counts[2]
                    + " runs -> " + export);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
