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
package org.eclipse.daanse.olap.check.reporter.log;

import java.util.List;

import org.eclipse.daanse.olap.check.model.check.CheckExecutionResult;
import org.eclipse.daanse.olap.check.model.check.CheckFailure;
import org.eclipse.daanse.olap.check.model.check.CheckResult;
import org.eclipse.daanse.olap.check.model.check.CheckSkipped;
import org.eclipse.daanse.olap.check.model.check.CheckStatus;
import org.eclipse.daanse.olap.check.reporter.api.CheckResultReporter;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EStructuralFeature;
import org.osgi.service.component.annotations.Component;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@Component(service = CheckResultReporter.class)
public class LogCheckResultReporter implements CheckResultReporter {

    private static final Logger logger = LoggerFactory.getLogger(LogCheckResultReporter.class);

    @Override
    public void report(List<CheckExecutionResult> results, String suiteName) {
        for (CheckExecutionResult result : results) {
            if (result.isSuccess()) {
                logger.info("Check suite '{}': {} passed, {} failed, {} skipped ({}ms)", suiteName,
                        result.getSuccessCount(), result.getFailureCount(), result.getSkippedCount(),
                        result.getTotalExecutionTimeMs());
            } else {
                logger.warn("Check suite '{}': {} passed, {} failed, {} skipped ({}ms)", suiteName,
                        result.getSuccessCount(), result.getFailureCount(), result.getSkippedCount(),
                        result.getTotalExecutionTimeMs());
            }

            for (CheckResult checkResult : result.getCheckResults()) {
                reportCheckResult(checkResult, "  ");
            }
        }
    }

    private void reportCheckResult(CheckResult result, String indent) {
        if (result.getStatus() == CheckStatus.FAILURE) {
            logger.error("{}FAILED: {}{}{}{}", indent, result.getCheckName(), message(result), comparison(result),
                    exception(result));
        } else if (result.getStatus() == CheckStatus.SKIPPED) {
            logger.info("{}SKIPPED: {}{}", indent, result.getCheckName(), message(result));
        }

        reportChildren(result, indent + "  ");
    }

    /** Every result below this one, whatever kind of element it stands for. */
    private void reportChildren(CheckResult result, String indent) {
        for (EObject child : result.eContents()) {
            if (child instanceof CheckResult childResult) {
                reportCheckResult(childResult, indent);
            }
        }
    }

    private static String message(CheckResult result) {
        return switch (result) {
        case CheckFailure failure -> failure.getMessage() == null ? "" : " - " + failure.getMessage();
        case CheckSkipped skipped -> skipped.getReason() == null ? "" : " - " + skipped.getReason();
        default -> "";
        };
    }

    /** What the check expected and what the element holds, when the result names both. */
    private static String comparison(CheckResult result) {
        String expected = textFeature(result, "expectedValue");
        String actual = textFeature(result, "actualValue");
        if (expected == null && actual == null) {
            return "";
        }
        return " (expected='" + expected + "', actual='" + actual + "')";
    }

    /** The exception text a failure carries. */
    private static String exception(CheckResult result) {
        String exception = textFeature(result, "exception");
        return exception == null ? "" : " exception: " + exception;
    }

    private static String textFeature(EObject object, String name) {
        EStructuralFeature feature = object.eClass().getEStructuralFeature(name);
        if (feature == null || object.eGet(feature) == null) {
            return null;
        }
        return object.eGet(feature).toString();
    }
}
