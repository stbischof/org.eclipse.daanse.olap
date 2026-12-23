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
package org.eclipse.daanse.olap.check.reporter.file;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

import org.eclipse.daanse.olap.check.model.check.CheckExecutionResult;
import org.eclipse.daanse.olap.check.model.check.CheckFailure;
import org.eclipse.daanse.olap.check.model.check.CheckResult;
import org.eclipse.daanse.olap.check.model.check.CheckSkipped;
import org.eclipse.daanse.olap.check.model.check.CheckStatus;
import org.eclipse.daanse.olap.check.reporter.api.CheckResultReporter;
import org.eclipse.emf.ecore.EAttribute;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EStructuralFeature;
import org.osgi.service.component.annotations.Activate;
import org.osgi.service.component.annotations.Component;
import org.osgi.service.metatype.annotations.Designate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@Component(service = CheckResultReporter.class, configurationPid = "daanse.olap.check.reporter.file")
@Designate(factory = true, ocd = FileCheckResultReporterConfig.class)
public class FileCheckResultReporter implements CheckResultReporter {

    private static final Logger logger = LoggerFactory.getLogger(FileCheckResultReporter.class);
    private static final DateTimeFormatter TIMESTAMP_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
            .withZone(ZoneId.systemDefault());

    private Path outputDir;

    @Activate
    public void activate(FileCheckResultReporterConfig config) throws IOException {
        this.outputDir = Path.of(config.output_dir());
        Files.createDirectories(outputDir);
    }

    @Override
    public void report(List<CheckExecutionResult> results, String suiteName) {
        // before activate there is no directory to write to: say so instead of failing the caller
        //
        if (outputDir == null) {
            logger.error("the file reporter was asked to report suite {} before it was activated; nothing is written",
                    suiteName);
            return;
        }
        StringBuilder sb = new StringBuilder();

        sb.append("# Check Results: ").append(suiteName).append("\n\n");

        for (CheckExecutionResult result : results) {
            appendExecutionResult(sb, result);
        }

        // a suite name never leaves the directory: slashes, colons and.. become _
        String fileName = suiteName.replace("..", "_").replace("/", "_").replace("\\", "_").replace(":", "_") + ".md";
        Path filePath = outputDir.resolve(fileName);
        try {
            Files.writeString(filePath, sb.toString());
            logger.info("Check results written to: {}", filePath);
        } catch (IOException e) {
            logger.error("Failed to write check results to: {}", filePath, e);
        }
    }

    private void appendExecutionResult(StringBuilder sb, CheckExecutionResult result) {
        String status = result.isSuccess() ? "PASSED" : "FAILED";

        sb.append("## ").append(result.getName() != null ? result.getName() : "Connection Check").append("\n\n");

        sb.append("| Property | Value |\n");
        sb.append("|----------|-------|\n");
        sb.append("| Status | **").append(status).append("** |\n");
        sb.append("| Passed | ").append(result.getSuccessCount()).append(" |\n");
        sb.append("| Failed | ").append(result.getFailureCount()).append(" |\n");
        sb.append("| Skipped | ").append(result.getSkippedCount()).append(" |\n");
        sb.append("| Duration | ").append(result.getTotalExecutionTimeMs()).append("ms |\n");

        if (result.getStartedAt() != null) {
            sb.append("| Started | ").append(TIMESTAMP_FMT.format(result.getStartedAt())).append(" |\n");
        }
        if (result.getEndedAt() != null) {
            sb.append("| Ended | ").append(TIMESTAMP_FMT.format(result.getEndedAt())).append(" |\n");
        }
        sb.append("\n");

        if (result.getFailureCount() > 0) {
            sb.append("### Failures\n\n");
            sb.append("| Check | Message | Expected | Actual | Exception |\n");
            sb.append("|-------|---------|----------|--------|-----------|\n");
            collectFailures(sb, result.getCheckResults());
            sb.append("\n");
        }

        StringBuilder skipped = new StringBuilder();
        collectSkipped(skipped, result.getCheckResults());
        if (!skipped.isEmpty()) {
            sb.append("### Skipped\n\n");
            sb.append("| Check | Reason |\n");
            sb.append("|-------|--------|\n");
            sb.append(skipped);
            sb.append("\n");
        }

        sb.append("### Details\n\n");
        for (CheckResult checkResult : result.getCheckResults()) {
            appendCheckResult(sb, checkResult, 0);
        }
        sb.append("\n");
    }

    /**
     * Every failed node, at any depth and of any kind: its name, its message (a node without one names its
     * kind and element), expected, actual and the exception text.
     */
    private void collectFailures(StringBuilder sb, List<CheckResult> results) {
        for (CheckResult result : results) {
            if (result.getStatus() == CheckStatus.FAILURE || result instanceof CheckFailure) {
                String message = text(result, "message");
                if (message.isEmpty()) {
                    message = describe(result);
                }
                sb.append("| ").append(esc(result.getCheckName()));
                sb.append(" | ").append(esc(message));
                sb.append(" | ").append(esc(text(result, "expectedValue")));
                sb.append(" | ").append(esc(text(result, "actualValue")));
                sb.append(" | ").append(esc(text(result, "exception")));
                sb.append(" |\n");
            }
            collectFailures(sb, children(result));
        }
    }

    /** The results a node holds, of every kind, in the order of the model. */
    private static List<CheckResult> children(CheckResult result) {
        List<CheckResult> children = new ArrayList<>();
        for (EObject child : result.eContents()) {
            if (child instanceof CheckResult childResult) {
                children.add(childResult);
            }
        }
        return children;
    }

    /** The value of a feature the node's kind may or may not have, as text; empty when it has none. */
    private static String text(CheckResult result, String feature) {
        EStructuralFeature f = result.eClass().getEStructuralFeature(feature);
        Object value = f == null ? null : result.eGet(f);
        return value == null ? "" : String.valueOf(value);
    }

    /** "Cube : Sales": the kind of a node and the first element name it carries. */
    private static String describe(CheckResult result) {
        String kind = result.eClass().getName().replace("CheckResult", "");
        for (EAttribute attribute : result.eClass().getEAllAttributes()) {
            String name = attribute.getName();
            if (name.endsWith("Name") && !name.equals("checkName") && result.eGet(attribute) != null) {
                return kind + " : " + result.eGet(attribute);
            }
        }
        return kind;
    }

    /**
     * Every node that did not run, at any depth: a disabled check and an attribute without a value skipped by
     * skipIfMissing as well as an explicit skip.
     */
    private void collectSkipped(StringBuilder sb, List<CheckResult> results) {
        for (CheckResult result : results) {
            if (result.getStatus() == CheckStatus.SKIPPED || result instanceof CheckSkipped) {
                sb.append("| ").append(esc(result.getCheckName()));
                sb.append(" | ").append(esc(skipReason(result)));
                sb.append(" |\n");
            }
            collectSkipped(sb, children(result));
        }
    }

    private static String skipReason(CheckResult result) {
        if (result instanceof CheckSkipped skipped) {
            return String.valueOf(skipped.getReason());
        }
        EStructuralFeature actual = result.eClass().getEStructuralFeature("actualValue");
        if (actual != null) {
            return result.eGet(actual) == null ? "no value" : "skipped";
        }
        return "disabled";
    }

    private void appendCheckResult(StringBuilder sb, CheckResult result, int depth) {
        String prefix = "  ".repeat(depth);
        String icon = switch (result.getStatus()) {
        case SUCCESS -> "[x]";
        case FAILURE -> "[ ]";
        case SKIPPED -> "[-]";
        };

        sb.append(prefix).append("- ").append(icon).append(" ").append(esc(result.getCheckName()));

        if (result instanceof CheckFailure failure && failure.getMessage() != null) {
            sb.append(" - ").append(esc(failure.getMessage()));
        }
        sb.append("\n");

        appendChildResults(sb, result, depth + 1);
    }

    /** Every node of every kind stands in the tree, one indent deeper than its parent. */
    private void appendChildResults(StringBuilder sb, CheckResult result, int depth) {
        children(result).forEach(child -> appendCheckResult(sb, child, depth));
    }

    private static String esc(String value) {
        if (value == null) {
            return "";
        }
        return value.replace("|", "\\|").replace("\n", " ");
    }
}
