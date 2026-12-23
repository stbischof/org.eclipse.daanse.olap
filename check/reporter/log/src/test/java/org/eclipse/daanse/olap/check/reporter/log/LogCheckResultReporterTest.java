/*
 * Copyright (c) 2026 Contributors to the Eclipse Foundation.
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 */
package org.eclipse.daanse.olap.check.reporter.log;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.eclipse.daanse.olap.check.model.check.AttributeCheckResult;
import org.eclipse.daanse.olap.check.model.check.CatalogCheckResult;
import org.eclipse.daanse.olap.check.model.check.CheckExecutionResult;
import org.eclipse.daanse.olap.check.model.check.CheckFailure;
import org.eclipse.daanse.olap.check.model.check.CheckStatus;
import org.eclipse.daanse.olap.check.model.check.CubeCheckResult;
import org.eclipse.daanse.olap.check.model.check.MeasureCheckResult;
import org.eclipse.daanse.olap.check.model.check.OlapCheckFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.event.Level;

/**
 * The log report of result trees built by hand: catalog {@code Shop} with cube {@code Sales}.
 */
class LogCheckResultReporterTest {

    static final OlapCheckFactory FACTORY = OlapCheckFactory.eINSTANCE;

    final LogCheckResultReporter reporter = new LogCheckResultReporter();

    @BeforeEach
    void forgetEarlierLines() {
        RecordedLog.clear();
    }

    static CheckExecutionResult run(boolean success, int successes, int failures, CatalogCheckResult catalog) {
        CheckExecutionResult run = FACTORY.createCheckExecutionResult();
        run.setName("default");
        run.setSuccess(success);
        run.setSuccessCount(successes);
        run.setFailureCount(failures);
        run.setTotalExecutionTimeMs(5);
        run.getCheckResults().add(catalog);
        return run;
    }

    static CatalogCheckResult shop(CheckStatus status, CubeCheckResult cube) {
        CatalogCheckResult catalog = FACTORY.createCatalogCheckResult();
        catalog.setCheckName("Shop");
        catalog.setStatus(status);
        catalog.getCubeResults().add(cube);
        return catalog;
    }

    static CubeCheckResult sales(CheckStatus status) {
        CubeCheckResult cube = FACTORY.createCubeCheckResult();
        cube.setCheckName("Sales");
        cube.setStatus(status);
        return cube;
    }

    static AttributeCheckResult attribute(CheckStatus status, String name, String expected, String actual) {
        AttributeCheckResult attribute = FACTORY.createAttributeCheckResult();
        attribute.setCheckName(name);
        attribute.setAttributeName(name);
        attribute.setStatus(status);
        attribute.setExpectedValue(expected);
        attribute.setActualValue(actual);
        return attribute;
    }

    @Test
    void aSuccessfulRunIsOneInfoSummaryWithoutALinePerNode() {
        reporter.report(List.of(run(true, 2, 0, shop(CheckStatus.SUCCESS, sales(CheckStatus.SUCCESS)))), "Shop");

        assertThat(RecordedLog.lines()).containsExactly("INFO Check suite 'Shop': 2 passed, 0 failed, 0 skipped (5ms)");
    }

    @Test
    void aFailedCubeIsAWarnSummaryAndAnErrorLineIndentedByItsDepth() {
        reporter.report(List.of(run(false, 0, 2, shop(CheckStatus.FAILURE, sales(CheckStatus.FAILURE)))), "Shop");

        assertThat(RecordedLog.linesAt(Level.WARN)).containsExactly("Check suite 'Shop': 0 passed, 2 failed, 0 skipped"
                + " (5ms)");
        assertThat(RecordedLog.linesAt(Level.ERROR)).containsExactly("  FAILED: Shop", "    FAILED: Sales");
    }

    @Test
    void aFailedAttributeIsAnErrorLineWithExpectedAndActual() {
        CubeCheckResult cube = sales(CheckStatus.FAILURE);
        MeasureCheckResult amount = FACTORY.createMeasureCheckResult();
        amount.setCheckName("Amount");
        amount.setStatus(CheckStatus.FAILURE);
        amount.getAttributeResults().add(attribute(CheckStatus.FAILURE, "CAPTION", "Quantity", "Amount"));
        cube.getMeasureResults().add(amount);

        reporter.report(List.of(run(false, 0, 4, shop(CheckStatus.FAILURE, cube))), "Shop");

        assertThat(RecordedLog.linesAt(Level.ERROR)).anySatisfy(line -> assertThat(line).contains("CAPTION")
                .contains("Quantity").contains("Amount"));
    }

    @Test
    void aSkippedAttributeIsAnInfoLine() {
        CubeCheckResult cube = sales(CheckStatus.SUCCESS);
        cube.getAttributeResults().add(attribute(CheckStatus.SKIPPED, "DESCRIPTION", "about", null));

        reporter.report(List.of(run(true, 2, 0, shop(CheckStatus.SUCCESS, cube))), "Shop");

        assertThat(RecordedLog.linesAt(Level.INFO)).anySatisfy(line -> assertThat(line).contains("DESCRIPTION"));
    }

    @Test
    void aFailureWithAnExceptionNamesItsTextOnTheErrorLine() {
        CatalogCheckResult catalog = shop(CheckStatus.FAILURE, sales(CheckStatus.SUCCESS));
        CheckFailure broken = FACTORY.createCheckFailure();
        broken.setCheckName("connection");
        broken.setStatus(CheckStatus.FAILURE);
        broken.setMessage("no connection");
        broken.setException("java.io.IOException: refused");
        CheckExecutionResult run = run(false, 0, 1, catalog);
        run.getCheckResults().add(broken);

        reporter.report(List.of(run), "Shop");

        assertThat(RecordedLog.linesAt(Level.ERROR))
                .contains("  FAILED: connection - no connection exception: java.io.IOException: refused");
    }
}
