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
package org.eclipse.daanse.olap.knowledge;

import java.io.IOException;
import java.io.InputStream;
import java.io.Reader;

/**
 * Reads a glossary kept elsewhere into the knowledge of a catalog or of a knowledge package: from a spreadsheet saved
 * as CSV, or from a SKOS vocabulary. The vocabulary is read under one id, the id it is imported or bound by: a
 * glossary where it has one language, a business domain with a glossary per language where it has several.
 */
public final class GlossaryImport {

    /**
     * The glossary a vocabulary is read as.
     *
     * @param id       the id of the glossary, or of the domain the glossaries of several languages lie in
     * @param name     its name; for SKOS null takes the name of the concept scheme
     * @param language the language of a term that names none, and for SKOS the language a concept is named in
     * @param licence  the licence the words are under; for SKOS null takes the scheme's; none where none is stated
     */
    public record Glossary(String id, String name, String language, String licence) {
    }

    private GlossaryImport() {
    }

    /**
     * Reads a CSV file: one row per term, the columns named in the first row, in any order. {@code term} is required;
     * {@code id}, {@code language}, {@code definition}, {@code example}, {@code preferred} (the term to say instead,
     * by its text in the same language or its id), {@code abbreviation} ({@code yes} for an abbreviation of the
     * preferred term), {@code broader} (the broader term, the same way), {@code cube}, {@code type} and
     * {@code element} (what the term is about) may be there. The columns are separated by commas, or by semicolons
     * where the first row has those and no comma; a value with either, or with a quote, is quoted with {@code "}.
     *
     * @return {@code into}, with the containers, the terms and what they are about
     * @throws IllegalArgumentException for a file without the column {@code term}, with a column of another name, or
     *                                  with a row whose term, preferred or broader term or element cannot be read;
     *                                  the message names the row
     */
    public static CatalogKnowledge.Builder csv(Reader csv, Glossary glossary, CatalogKnowledge.Builder into)
            throws IOException {
        return CsvGlossary.read(csv, glossary, into);
    }

    /**
     * Reads a SKOS vocabulary in RDF/XML. Each concept becomes a concept of a taxonomy ({@code id:concepts}), each of
     * its preferred labels a term of its language that names it, each alternative label a term that says to use the
     * preferred one; definitions, examples and scope notes go to the term of their language, broader, narrower and
     * related concepts to the terms of the same language. The containers lie in a business domain of the id.
     *
     * @return {@code into}, with the containers, the concepts and the terms
     * @throws IllegalArgumentException for a file that is not RDF/XML, that declares a document type, or that holds no
     *                                  concept
     */
    public static CatalogKnowledge.Builder skos(InputStream rdfXml, Glossary glossary, CatalogKnowledge.Builder into)
            throws IOException {
        return SkosGlossary.read(rdfXml, glossary, into);
    }
}
