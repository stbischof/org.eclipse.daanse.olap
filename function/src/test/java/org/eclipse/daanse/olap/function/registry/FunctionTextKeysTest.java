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
 */
package org.eclipse.daanse.olap.function.registry;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.eclipse.daanse.olap.api.function.FunctionMetaData;
import org.eclipse.daanse.olap.api.function.FunctionParameter;
import org.eclipse.daanse.olap.function.services.standard.StandardFunctions;
import org.eclipse.daanse.olap.testkit.function.SignatureText;
import org.junit.jupiter.api.Test;

// outside the integration package, which the parent POM keeps out of surefire (OSGi-run tests): here
// it runs in every build, and the DrilldownLevel keys it found had drifted since 03.10. unnoticed
public class FunctionTextKeysTest {

	@Test
	void parameterNamesAreUniqueWithinAnOverload() {
	    List<String> offenders = new ArrayList<>();
	    for (FunctionMetaData metaData : StandardFunctions.standard().getFunctionMetaDatas()) {
	        Map<String, List<FunctionParameter>> byName = new LinkedHashMap<>();
	        for (FunctionParameter parameter : metaData.parameters()) {
	            parameter.name().ifPresent(n ->
	                    byName.computeIfAbsent(n, k -> new ArrayList<>()).add(parameter));
	        }
	        byName.forEach((name, group) -> {
	            // a repeat group is one logical parameter and may share a name
	            boolean oneRepeatGroup = group.size() > 1
	                    && group.stream().allMatch(p -> p.repeatGroup() > 0)
	                    && group.stream().map(FunctionParameter::repeatGroup).distinct().count() == 1;
	            if (group.size() > 1 && !oneRepeatGroup) {
	                offenders.add(SignatureText.ofDeclaration(metaData) + "  ->  " + name
	                        + " x" + group.size());
	            }
	        });
	    }
	    assertThat(offenders)
	            .as("""
	                Two independent parameters share a name. They then share one text key, so
	                MDSCHEMA_FUNCTIONS cannot tell them apart and they cannot be localised
	                separately. A repeat group is exempt: there it is one logical parameter.
	                """)
	            .isEmpty();
	}

	@Test
	void textKeysAreUniqueUnlessTheTextsMatch() {
	    List<String> offenders = new ArrayList<>();
	    Map<String, List<FunctionMetaData>> byTextKey = new LinkedHashMap<>();
	    for (FunctionMetaData metaData : StandardFunctions.standard().getFunctionMetaDatas()) {
	        byTextKey.computeIfAbsent(metaData.textKey(), k -> new ArrayList<>()).add(metaData);
	    }
	    byTextKey.forEach((textKey, group) -> {
	        if (group.size() < 2) {
	            return;
	        }
	        offenders.add(textKey + "  ->  " + group.stream()
	                .map(SignatureText::ofDeclaration)
	                .reduce((a, b) -> a + " | " + b)
	                .orElse(""));
	    });
	    assertThat(offenders)
	            .as("""
	                Two overloads share a text key but describe different things. Since the
	                localisation bundle has one entry per text key, one description/caption
	                silently wins and the others are lost. Give the overload a distinct,
	                suffixed textKey() (see the javadoc on FunctionMetaData.textKey()).
	                """)
	            .isEmpty();
	}

}
