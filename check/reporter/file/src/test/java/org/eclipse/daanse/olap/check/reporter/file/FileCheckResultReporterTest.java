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
package org.eclipse.daanse.olap.check.reporter.file;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import java.io.File;
import java.lang.annotation.Annotation;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.stream.Stream;

import org.eclipse.daanse.olap.check.model.check.AttributeCheckResult;
import org.eclipse.daanse.olap.check.model.check.CatalogCheckResult;
import org.eclipse.daanse.olap.check.model.check.CheckExecutionResult;
import org.eclipse.daanse.olap.check.model.check.CheckStatus;
import org.eclipse.daanse.olap.check.model.check.CubeCheckResult;
import org.eclipse.daanse.olap.check.model.check.OlapCheckFactory;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The file report: one Markdown file per suite inside the output directory.
 */
class FileCheckResultReporterTest {

    static FileCheckResultReporterConfig into(Path dir) {
        return new FileCheckResultReporterConfig() {
            @Override
            public Class<? extends Annotation> annotationType() {
                return FileCheckResultReporterConfig.class;
            }

            @Override
            public String output_dir() {
                return dir.toString();
            }
        };
    }

    static CheckExecutionResult run(String name, boolean success) {
        CheckExecutionResult run = OlapCheckFactory.eINSTANCE.createCheckExecutionResult();
        run.setName(name);
        run.setSuccess(success);
        run.setSuccessCount(success ? 3 : 2);
        run.setFailureCount(success ? 0 : 1);
        run.setTotalExecutionTimeMs(7);
        return run;
    }

    @Test
    void aSuiteBecomesOneFileInsideTheNestedDirectoryWhateverItsName(@TempDir Path temp) throws Exception {
        Path nested = temp.resolve("a").resolve("b");
        FileCheckResultReporter reporter = new FileCheckResultReporter();
        reporter.activate(into(nested));
        reporter.report(List.of(run("default", true)), "../up/and:over");
        try (Stream<Path> files = Files.list(nested)) {
            assertThat(files.map(path -> path.getFileName().toString()).toList()).containsExactly("__up_and_over.md");
        }
        try (Stream<Path> above = Files.list(temp)) {
            assertThat(above.map(path -> path.getFileName().toString()).toList()).containsExactly("a");
        }
    }

    @Test
    void theHeadSaysStatusAndCountsAndAnUnnamedResultIsTheConnectionCheck(@TempDir Path temp) throws Exception {
        FileCheckResultReporter reporter = new FileCheckResultReporter();
        reporter.activate(into(temp));
        reporter.report(List.of(run("default", true), run(null, false)), "suite");
        List<String> lines = Files.readAllLines(temp.resolve("suite.md"));
        assertThat(lines).contains("## default", "| Status | **PASSED** |", "| Passed | 3 |", "## Connection Check",
                "| Status | **FAILED** |", "| Failed | 1 |");
    }

    @Test
    void startAndEndStandInTheHeadOnlyWhenTheyAreSet(@TempDir Path temp) throws Exception {
        CheckExecutionResult timed = run("timed", true);
        timed.setStartedAt(Instant.parse("2026-10-06T10:00:00Z"));
        timed.setEndedAt(Instant.parse("2026-10-06T10:00:07Z"));
        FileCheckResultReporter reporter = new FileCheckResultReporter();
        reporter.activate(into(temp));
        reporter.report(List.of(timed, run("untimed", true)), "suite");
        List<String> lines = Files.readAllLines(temp.resolve("suite.md"));

        List<String> timedHead = lines.subList(lines.indexOf("## timed"), lines.indexOf("## untimed"));
        List<String> untimedHead = lines.subList(lines.indexOf("## untimed"), lines.size());
        assertThat(timedHead).filteredOn(line -> line.startsWith("| Started | 2026-10-06 ")).hasSize(1);
        assertThat(timedHead).filteredOn(line -> line.startsWith("| Ended | 2026-10-06 ")).hasSize(1);
        assertThat(untimedHead).noneMatch(line -> line.startsWith("| Started") || line.startsWith("| Ended"));
    }

    @Test
    void reportingBeforeActivateIsLoggedAndNotThrown() {
        assertThatCode(() -> new FileCheckResultReporter().report(List.of(run("default", true)), "suite")).doesNotThrowAnyException();
    }

    /**
     * A report that cannot be written - here into a directory that became read-only - is logged and does not reach
     * the caller; a query result without a language is reported like any other (see the test over all kinds).
     */
    @Test
    void aReportThatCannotBeWrittenIsLoggedAndNotThrown(@TempDir Path temp) throws Exception {
        FileCheckResultReporter reporter = new FileCheckResultReporter();
        reporter.activate(into(temp));
        File directory = temp.toFile();
        Assumptions.assumeTrue(directory.setWritable(false), "the directory cannot be made read-only");
        try {
            Assumptions.assumeFalse(Files.isWritable(temp), "running with rights that ignore it");
            assertThatCode(() -> reporter.report(List.of(run("default", true)), "suite")).doesNotThrowAnyException();
        } finally {
            directory.setWritable(true);
        }
    }

    @Test
    void aDisabledCheckAndAnAttributeWithoutAValueStandInTheSkippedTable(@TempDir Path temp) throws Exception {
        OlapCheckFactory factory = OlapCheckFactory.eINSTANCE;
        CheckExecutionResult run = run("default", true);
        CatalogCheckResult disabled = factory.createCatalogCheckResult();
        disabled.setCheckName("Old Catalog");
        disabled.setStatus(CheckStatus.SKIPPED);
        CatalogCheckResult shop = factory.createCatalogCheckResult();
        shop.setCheckName("Shop");
        shop.setStatus(CheckStatus.SUCCESS);
        CubeCheckResult sales = factory.createCubeCheckResult();
        sales.setCheckName("Sales");
        sales.setStatus(CheckStatus.SUCCESS);
        AttributeCheckResult caption = factory.createAttributeCheckResult();
        caption.setCheckName("caption of Sales");
        caption.setStatus(CheckStatus.SKIPPED);
        sales.getAttributeResults().add(caption);
        shop.getCubeResults().add(sales);
        run.getCheckResults().add(disabled);
        run.getCheckResults().add(shop);

        FileCheckResultReporter reporter = new FileCheckResultReporter();
        reporter.activate(into(temp));
        reporter.report(List.of(run), "suite");

        assertThat(Files.readAllLines(temp.resolve("suite.md"))).contains("### Skipped", "| Old Catalog | disabled |",
                "| caption of Sales | no value |");
    }

    /**
     * Catalog Shop &gt; Cube Sales with a failed KPI, named set, drill-through action and attribute, a
     * succeeded measure; a query with a failed cell; a check failure with an exception.
     */
    static CheckExecutionResult everyKind() {
        OlapCheckFactory factory = OlapCheckFactory.eINSTANCE;
        CheckStatus failed = CheckStatus.FAILURE;
        CheckStatus passed = CheckStatus.SUCCESS;
        CheckExecutionResult run = run("default", false);
        var shop = factory.createCatalogCheckResult();
        shop.setCheckName("Shop");
        shop.setCatalogName("Shop");
        shop.setStatus(failed);
        var sales = factory.createCubeCheckResult();
        sales.setCheckName("Sales");
        sales.setCubeName("Sales");
        sales.setStatus(failed);
        var kpi = factory.createKPICheckResult();
        kpi.setCheckName("Margin KPI");
        kpi.setKpiName("Margin");
        kpi.setStatus(failed);
        var set = factory.createNamedSetCheckResult();
        set.setCheckName("Top set");
        set.setNamedSetName("Top");
        set.setStatus(failed);
        var action = factory.createDrillThroughActionCheckResult();
        action.setCheckName("Details action");
        action.setActionName("Details");
        action.setStatus(failed);
        var attribute = factory.createAttributeCheckResult();
        attribute.setCheckName("caption of Sales");
        attribute.setAttributeName("caption");
        attribute.setExpectedValue("a|b");
        attribute.setActualValue("line\nbreak");
        attribute.setStatus(failed);
        var measure = factory.createMeasureCheckResult();
        measure.setCheckName("Amount");
        measure.setStatus(passed);
        sales.getKpiResults().add(kpi);
        sales.getNamedSetResults().add(set);
        sales.getDrillThroughActionResults().add(action);
        sales.getAttributeResults().add(attribute);
        sales.getMeasureResults().add(measure);
        var query = factory.createQueryCheckResult();
        query.setCheckName("Total query");
        query.setStatus(failed);
        var cell = factory.createCellCheckResult();
        cell.setCheckName("cell 0");
        cell.setExpectedValue("7");
        cell.setActualValue("8");
        cell.setStatus(failed);
        query.getCellResults().add(cell);
        shop.getCubeResults().add(sales);
        shop.getQueryResults().add(query);
        var broken = factory.createCheckFailure();
        broken.setCheckName("connection");
        broken.setStatus(failed);
        broken.setMessage("no connection");
        broken.setException("java.io.IOException: refused");
        run.getCheckResults().add(shop);
        run.getCheckResults().add(broken);
        return run;
    }

    @Test
    void everyFailedNodeOfEveryKindIsARowOfTheFailuresTableWithItsColumnsKept(@TempDir Path temp) throws Exception {
        FileCheckResultReporter reporter = new FileCheckResultReporter();
        reporter.activate(into(temp));
        reporter.report(List.of(everyKind()), "suite");
        List<String> lines = Files.readAllLines(temp.resolve("suite.md"));

        assertThat(lines).contains("| Check | Message | Expected | Actual | Exception |",
                "| Shop | Catalog : Shop |  |  |  |",
                "| Sales | Cube : Sales |  |  |  |",
                "| Margin KPI | KPI : Margin |  |  |  |",
                "| Top set | NamedSet : Top |  |  |  |",
                "| Details action | DrillThroughAction : Details |  |  |  |",
                "| caption of Sales | Attribute : caption | a\\|b | line break |  |",
                "| Total query | Query |  |  |  |",
                "| cell 0 | Cell | 7 | 8 |  |",
                "| connection | no connection |  |  | java.io.IOException: refused |");
        assertThat(lines).filteredOn(line -> line.startsWith("| caption of Sales"))
                .allSatisfy(line -> assertThat(line.split("(?<!\\\\)\\|", -1)).hasSize(7));
    }

    /** The children of a node stand in the order of the model's containments, not in the order of adding. */
    @Test
    void theDetailsTreeHoldsEveryNodeOneIndentBelowItsParent(@TempDir Path temp) throws Exception {
        FileCheckResultReporter reporter = new FileCheckResultReporter();
        reporter.activate(into(temp));
        reporter.report(List.of(everyKind()), "suite");
        List<String> lines = Files.readAllLines(temp.resolve("suite.md"));
        List<String> details = lines.subList(lines.indexOf("### Details") + 2, lines.size()).stream()
                .filter(line -> !line.isBlank()).toList();

        assertThat(details).containsExactly(
                "- [ ] Shop",
                "  - [ ] Sales",
                "    - [x] Amount",
                "    - [ ] Margin KPI",
                "    - [ ] Top set",
                "    - [ ] Details action",
                "    - [ ] caption of Sales",
                "  - [ ] Total query",
                "    - [ ] cell 0",
                "- [ ] connection - no connection");
    }
}
