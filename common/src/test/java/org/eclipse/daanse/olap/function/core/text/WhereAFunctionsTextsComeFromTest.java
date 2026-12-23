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
package org.eclipse.daanse.olap.function.core.text;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Locale;
import java.util.Map;
import java.util.Optional;

import org.eclipse.daanse.mdx.model.api.expression.operation.FunctionOperationAtom;
import org.eclipse.daanse.olap.api.DataType;
import org.eclipse.daanse.olap.api.function.FunctionMetaData;
import org.eclipse.daanse.olap.api.function.FunctionTextProvider;
import org.eclipse.daanse.olap.api.function.FunctionTexts;
import org.eclipse.daanse.olap.api.function.ResolvedFunctionTexts;
import org.eclipse.daanse.olap.function.core.FunctionMetaDataR;
import org.eclipse.daanse.olap.function.core.FunctionParameterR;
import org.junit.jupiter.api.Test;

/**
 * Where a function's texts come from: the metadata when nobody else speaks, the providers in the fallback
 * chain exact locale, language only, metadata -- field by field -- and the resource bundle a provider reads.
 */
class WhereAFunctionsTextsComeFromTest {

    /** A probe with a description, a caption and two parameters, one with a text key of its own. */
    private static FunctionMetaData probe() {
        return FunctionMetaDataR.of(new FunctionOperationAtom("Probe"), "The probe, from the metadata", DataType.NUMERIC,
                FunctionParameterR.param(DataType.NUMERIC, "First_Day").describedAs("The first day"),
                FunctionParameterR.param(DataType.NUMERIC, "Value").key("Erster").describedAs("The value"))
                .withTextKey("Probe").caption("Probe Function");
    }

    private static FunctionTexts texts(String description, String caption, Map<String, FunctionTexts.ParameterTexts> parameters) {
        return new FunctionTexts(Optional.ofNullable(description), Optional.ofNullable(caption), Optional.empty(), Optional.empty(), parameters);
    }

    private static FunctionTextProvider providerFor(Locale locale, FunctionTexts answer) {
        return (key, asked) -> asked.equals(locale) ? Optional.of(answer) : Optional.empty();
    }

    /** Without a provider, or with locale null: the metadata; a parameter's display name is its key with spaces. */
    @Test
    void withoutAProviderTheMetadata() {
        FunctionTextServiceImpl service = new FunctionTextServiceImpl();

        for (Locale locale : new Locale[] { Locale.GERMANY, null }) {
            ResolvedFunctionTexts resolved = service.resolve(probe(), locale);
            assertThat(resolved.description()).isEqualTo("The probe, from the metadata");
            assertThat(resolved.caption()).isEqualTo("Probe Function");
            assertThat(resolved.parameters().get("First_Day").displayName()).isEqualTo("First Day");
            assertThat(resolved.parameters().get("Erster").displayName()).isEqualTo("Erster");
        }
    }

    /** The chain exact locale, then language, then metadata, field by field, providers in registration order. */
    @Test
    void theFallbackChainFieldByField() {
        FunctionTextServiceImpl service = new FunctionTextServiceImpl();
        service.addProvider(providerFor(Locale.GERMANY, texts("Beschreibung de-DE", null, Map.of())));
        service.addProvider(providerFor(Locale.GERMANY, texts("zweite de-DE", "Caption de-DE zweiter", Map.of())));
        service.addProvider(providerFor(Locale.GERMAN, texts("Beschreibung de", "Caption de",
                Map.of("Erster", new FunctionTexts.ParameterTexts(Optional.of("Erster de"), Optional.empty())))));

        ResolvedFunctionTexts resolved = service.resolve(probe(), Locale.GERMANY);

        assertThat(resolved.description()).isEqualTo("Beschreibung de-DE");           // first provider of the exact locale
        assertThat(resolved.caption()).isEqualTo("Caption de-DE zweiter");            // the first lacks it: the second of the same stage
        assertThat(resolved.parameters().get("Erster").displayName()).isEqualTo("Erster de");   // only the language stage has it
        assertThat(resolved.parameters().get("Erster").description()).hasValue("The value");    // nobody has it: the metadata
        assertThat(resolved.example()).isEmpty();
    }

    /** Removing a provider: the next answers come from the rest; removing twice or an unknown one changes nothing else. */
    @Test
    void removingAProvider() {
        FunctionTextServiceImpl service = new FunctionTextServiceImpl();
        FunctionTextProvider first = providerFor(Locale.GERMAN, texts("erste", "Erste", Map.of()));
        FunctionTextProvider second = providerFor(Locale.GERMAN, texts("zweite", null, Map.of()));
        service.addProvider(first);
        service.addProvider(second);
        assertThat(service.resolve(probe(), Locale.GERMAN).description()).isEqualTo("erste");

        service.removeProvider(first);
        assertThat(service.resolve(probe(), Locale.GERMAN).description()).isEqualTo("zweite");
        assertThat(service.resolve(probe(), Locale.GERMAN).caption()).isEqualTo("Probe Function");

        service.removeProvider(first);
        service.removeProvider(providerFor(Locale.FRENCH, texts("x", "x", Map.of())));
        assertThat(service.resolve(probe(), Locale.GERMAN).description()).isEqualTo("zweite");

        service.removeProvider(second);
        assertThat(service.resolve(probe(), Locale.GERMAN).description()).isEqualTo("The probe, from the metadata");
    }

    /** Parameter texts: the description falls back to the metadata; a parameter without or with an empty key is left out. */
    @Test
    void parameterTexts() {
        FunctionMetaData three = FunctionMetaDataR.of(new FunctionOperationAtom("Drei"), "drei", DataType.NUMERIC,
                FunctionParameterR.param(DataType.NUMERIC, "A").key("a").describedAs("Erster"),
                FunctionParameterR.param(DataType.NUMERIC, "B").key("b"),
                FunctionParameterR.param(DataType.NUMERIC, "C").key(""));
        FunctionTextServiceImpl service = new FunctionTextServiceImpl();
        service.addProvider(providerFor(Locale.GERMAN, texts(null, null,
                Map.of("a", new FunctionTexts.ParameterTexts(Optional.of("Der erste"), Optional.empty())))));

        ResolvedFunctionTexts resolved = service.resolve(three, Locale.GERMAN);

        assertThat(resolved.parameters().get("a").displayName()).isEqualTo("Der erste");
        assertThat(resolved.parameters().get("a").description()).hasValue("Erster");
        assertThat(resolved.parameters()).containsKey("b");
        assertThat(resolved.parameters().get("b").displayName()).isEqualTo("b");
        assertThat(resolved.parameters()).doesNotContainKey("C").doesNotContainKey("");
    }

    /** The resource bundle: the keys of a function and its parameters; a parameter key without a field is ignored. */
    @Test
    void theResourceBundle() {
        ResourceBundleFunctionTextProvider provider = new ResourceBundleFunctionTextProvider(
                "org.eclipse.daanse.olap.function.core.text.probe", getClass().getClassLoader());

        FunctionTexts de = provider.texts("Probe", Locale.GERMAN).orElseThrow();
        assertThat(de.description()).hasValue("Die Probe-Funktion");
        assertThat(de.caption()).hasValue("Probe");
        assertThat(de.example()).hasValue("Probe(1)");
        assertThat(de.remarks()).hasValue("Nur zum Testen");
        assertThat(de.parameters().get("Erster").displayName()).hasValue("Erster Wert");
        assertThat(de.parameters().get("Erster").description()).hasValue("Der erste Wert");
        assertThat(de.parameters().get("Mit.Punkt").displayName()).hasValue("Mit Punkt");   // the last dot separates
        assertThat(de.parameters()).doesNotContainKey("Ohne");                                // no field: ignored
        assertThat(de.parameters()).doesNotContainKey("Fremd");                               // unknown field: ignored

        assertThat(provider.texts("Probe", Locale.GERMANY)).as("de for de-DE is no match").isEmpty();
        assertThat(provider.texts("Probe", Locale.FRENCH)).isEmpty();
        assertThat(provider.texts("Nirgends", Locale.GERMAN)).isEmpty();
        assertThat(provider.texts("Leer", Locale.GERMAN)).as("only an unknown field: an empty answer stays empty").isEmpty();
    }

    /** The bundled provider answers German, and nothing for any other language. */
    @Test
    void theBundledProvider() {
        BundledFunctionTextProvider provider = new BundledFunctionTextProvider();
        FunctionMetaData sum = FunctionMetaDataR.of(new FunctionOperationAtom("Sum"), "sum", DataType.NUMERIC,
                FunctionParameterR.param(DataType.SET));

        assertThat(provider.texts(sum.textKey(), Locale.GERMAN)).isPresent();
        assertThat(provider.texts(sum.textKey(), Locale.GERMAN).flatMap(FunctionTexts::description).orElse("")).isNotBlank();
        assertThat(provider.texts(sum.textKey(), Locale.FRENCH)).isEmpty();
    }
}
