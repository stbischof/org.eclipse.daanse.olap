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

import java.io.BufferedReader;
import java.io.IOException;
import java.io.Reader;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import org.eclipse.daanse.olap.knowledge.CatalogKnowledge.Container;
import org.eclipse.daanse.olap.knowledge.CatalogKnowledge.ContainerKind;
import org.eclipse.daanse.olap.knowledge.CatalogKnowledge.ElementType;
import org.eclipse.daanse.olap.knowledge.CatalogKnowledge.Target;
import org.eclipse.daanse.olap.knowledge.CatalogKnowledge.Term;

/** The reader of {@link GlossaryImport#csv}. */
final class CsvGlossary {

    private static final Set<String> COLUMNS = Set.of("id", "term", "language", "definition", "example", "preferred",
            "abbreviation", "broader", "cube", "type", "element");

    private CsvGlossary() {
    }

    static CatalogKnowledge.Builder read(Reader csv, GlossaryImport.Glossary glossary, CatalogKnowledge.Builder into)
            throws IOException {
        List<List<String>> rows = rows(csv);
        if (rows.isEmpty()) {
            throw new IllegalArgumentException("the file is empty: its first row names the columns");
        }
        Map<String, Integer> at = new LinkedHashMap<>();
        List<String> heading = rows.getFirst();
        for (int i = 0; i < heading.size(); i++) {
            String column = heading.get(i).strip().toLowerCase(Locale.ROOT);
            if (!COLUMNS.contains(column)) {
                throw new IllegalArgumentException("the column " + heading.get(i) + " is not one of " + COLUMNS);
            }
            at.put(column, i);
        }
        if (!at.containsKey("term")) {
            throw new IllegalArgumentException("the file has no column term");
        }
        record Row(int line, String id, String text, String language, List<String> cells) {
        }
        List<Row> read = new ArrayList<>();
        Set<String> languages = new LinkedHashSet<>();
        for (int i = 1; i < rows.size(); i++) {
            List<String> cells = rows.get(i);
            if (cells.stream().allMatch(String::isBlank)) {
                continue;
            }
            String text = cell(cells, at, "term");
            if (text == null) {
                throw new IllegalArgumentException("row " + (i + 1) + " names no term");
            }
            String language = cell(cells, at, "language");
            language = language != null ? language : glossary.language();
            languages.add(language == null ? "" : language);
            String id = cell(cells, at, "id");
            read.add(new Row(i + 1, id, text, language, cells));
        }
        boolean several = languages.size() > 1;
        Map<String, String> glossaryOf = new LinkedHashMap<>();
        for (String language : languages) {
            glossaryOf.put(language, several ? glossary.id() + ":" + (language.isEmpty() ? "und" : language)
                    : glossary.id());
        }
        // ids first: a preferred or broader term may stand in a later row
        Map<String, String> ids = new LinkedHashMap<>();
        Map<String, String> byText = new LinkedHashMap<>();
        List<String> rowIds = new ArrayList<>();
        for (Row row : read) {
            String language = row.language() == null ? "" : row.language();
            String id = row.id() != null ? row.id()
                    : glossaryOf.get(language) + ":" + (language.isEmpty() ? "" : language + ":") + row.text();
            if (ids.put(id, language) != null) {
                throw new IllegalArgumentException("row " + row.line() + ": the id " + id + " is there twice");
            }
            byText.putIfAbsent(language + "\0" + row.text(), id);
            rowIds.add(id);
        }
        Map<String, List<String>> narrower = new LinkedHashMap<>();
        List<String> preferred = new ArrayList<>();
        for (int i = 0; i < read.size(); i++) {
            Row row = read.get(i);
            String language = row.language() == null ? "" : row.language();
            preferred.add(resolve(cell(row.cells(), at, "preferred"), language, ids, byText, row.line(), "preferred"));
            String broader = resolve(cell(row.cells(), at, "broader"), language, ids, byText, row.line(), "broader");
            if (broader != null) {
                narrower.computeIfAbsent(broader, b -> new ArrayList<>()).add(rowIds.get(i));
            }
        }
        Map<String, List<String>> items = new LinkedHashMap<>();
        for (int i = 0; i < read.size(); i++) {
            Row row = read.get(i);
            String id = rowIds.get(i);
            String language = row.language() == null ? "" : row.language();
            String abbreviation = cell(row.cells(), at, "abbreviation");
            boolean abbreviated = abbreviation != null
                    && List.of("yes", "true", "x", "ja").contains(abbreviation.toLowerCase(Locale.ROOT));
            into.term(new Term(id, row.text(), row.language(), glossary.name(), cell(row.cells(), at, "definition"),
                    cell(row.cells(), at, "example"), null, preferred.get(i), abbreviated,
                    narrower.getOrDefault(id, List.of()), List.of(), List.of()), about(row.cells(), at, row.line()));
            items.computeIfAbsent(glossaryOf.get(language), g -> new ArrayList<>()).add(id);
        }
        if (several) {
            into.container(new Container(glossary.id(), ContainerKind.DOMAIN, glossary.name(), null, null, List.of(),
                    glossary.licence(), null, null));
        }
        glossaryOf.forEach((language, id) -> into.container(new Container(id, ContainerKind.GLOSSARY,
                glossary.name(), language.isEmpty() ? null : language, several ? glossary.id() : null,
                items.getOrDefault(id, List.of()), glossary.licence(), null, null)));
        return into;
    }

    private static String resolve(String named, String language, Map<String, String> ids, Map<String, String> byText,
            int line, String what) {
        if (named == null) {
            return null;
        }
        if (ids.containsKey(named)) {
            return named;
        }
        String id = byText.get(language + "\0" + named);
        if (id == null) {
            throw new IllegalArgumentException(
                    "row " + line + ": the " + what + " term " + named + " is not in the file");
        }
        return id;
    }

    private static Target[] about(List<String> cells, Map<String, Integer> at, int line) {
        String cube = cell(cells, at, "cube");
        String element = cell(cells, at, "element");
        String type = cell(cells, at, "type");
        if (element == null) {
            if (type != null && !"cube".equalsIgnoreCase(type)) {
                throw new IllegalArgumentException("row " + line + ": a " + type + " is named by its element");
            }
            return cube == null ? new Target[0] : new Target[] { Target.cube(cube) };
        }
        if (cube == null) {
            throw new IllegalArgumentException("row " + line + ": the element " + element + " lies in a cube; "
                    + "the catalog itself is bound where the glossary is imported");
        }
        ElementType kind;
        if (type != null) {
            try {
                kind = ElementType.valueOf(type.strip().toUpperCase(Locale.ROOT).replace(' ', '_'));
            } catch (IllegalArgumentException unknown) {
                throw new IllegalArgumentException("row " + line + ": " + type + " is not a kind of element");
            }
        } else if (element.toLowerCase(Locale.ROOT).startsWith("[measures].")) {
            kind = ElementType.MEASURE;
        } else {
            throw new IllegalArgumentException("row " + line + ": the element " + element + " needs its type");
        }
        return new Target[] { Target.in(cube, kind, element) };
    }

    private static String cell(List<String> cells, Map<String, Integer> at, String column) {
        Integer i = at.get(column);
        if (i == null || i >= cells.size()) {
            return null;
        }
        String value = cells.get(i).strip();
        return value.isEmpty() ? null : value;
    }

    /** The rows of the file, a quoted value kept whole across separators, quotes and line ends. */
    private static List<List<String>> rows(Reader csv) throws IOException {
        StringBuilder all = new StringBuilder();
        try (BufferedReader in = new BufferedReader(csv)) {
            char[] buffer = new char[8192];
            for (int n; (n = in.read(buffer)) > 0;) {
                all.append(buffer, 0, n);
            }
        }
        String text = all.length() > 0 && all.charAt(0) == '﻿' ? all.substring(1) : all.toString();
        int end = text.indexOf('\n');
        String first = end < 0 ? text : text.substring(0, end);
        char separator = first.indexOf(';') >= 0 && first.indexOf(',') < 0 ? ';' : ',';
        List<List<String>> rows = new ArrayList<>();
        List<String> row = new ArrayList<>();
        StringBuilder value = new StringBuilder();
        boolean quoted = false;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (quoted) {
                if (c == '"' && i + 1 < text.length() && text.charAt(i + 1) == '"') {
                    value.append('"');
                    i++;
                } else if (c == '"') {
                    quoted = false;
                } else {
                    value.append(c);
                }
            } else if (c == '"') {
                quoted = true;
            } else if (c == separator) {
                row.add(value.toString());
                value.setLength(0);
            } else if (c == '\n' || c == '\r') {
                if (c == '\r' && i + 1 < text.length() && text.charAt(i + 1) == '\n') {
                    i++;
                }
                row.add(value.toString());
                value.setLength(0);
                rows.add(row);
                row = new ArrayList<>();
            } else {
                value.append(c);
            }
        }
        if (value.length() > 0 || !row.isEmpty()) {
            row.add(value.toString());
            rows.add(row);
        }
        return rows;
    }
}
