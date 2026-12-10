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
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;

import org.eclipse.daanse.olap.knowledge.CatalogKnowledge.Concept;
import org.eclipse.daanse.olap.knowledge.CatalogKnowledge.Container;
import org.eclipse.daanse.olap.knowledge.CatalogKnowledge.ContainerKind;
import org.eclipse.daanse.olap.knowledge.CatalogKnowledge.Term;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.xml.sax.SAXException;

/** The reader of {@link GlossaryImport#skos}. */
final class SkosGlossary {

    private static final String RDF = "http://www.w3.org/1999/02/22-rdf-syntax-ns#";
    private static final String SKOS = "http://www.w3.org/2004/02/skos/core#";
    private static final String DCT = "http://purl.org/dc/terms/";
    private static final String DC = "http://purl.org/dc/elements/1.1/";
    private static final String CC = "http://creativecommons.org/ns#";
    private static final String XML = "http://www.w3.org/XML/1998/namespace";

    /** A concept as the file says it: its labels, notes and relations, each label and note with its language. */
    private record Read(String iri, Map<String, String> preferred, Map<String, List<String>> alternative,
            Map<String, String> definition, Map<String, String> example, Map<String, String> scope,
            List<String> broader, List<String> narrower, List<String> related) {

        Read and(Read more) {
            Map<String, String> preferred = new LinkedHashMap<>(preferred());
            more.preferred().forEach(preferred::putIfAbsent);
            Map<String, List<String>> alternative = new LinkedHashMap<>(alternative());
            more.alternative().forEach((language, labels) -> alternative.merge(language, labels,
                    (one, other) -> java.util.stream.Stream.concat(one.stream(), other.stream()).distinct()
                            .toList()));
            Map<String, String> definition = new LinkedHashMap<>(definition());
            more.definition().forEach(definition::putIfAbsent);
            Map<String, String> example = new LinkedHashMap<>(example());
            more.example().forEach(example::putIfAbsent);
            Map<String, String> scope = new LinkedHashMap<>(scope());
            more.scope().forEach(scope::putIfAbsent);
            return new Read(iri, preferred, alternative, definition, example, scope, both(broader, more.broader()),
                    both(narrower, more.narrower()), both(related, more.related()));
        }

        private static List<String> both(List<String> one, List<String> other) {
            return java.util.stream.Stream.concat(one.stream(), other.stream()).distinct().toList();
        }
    }

    private SkosGlossary() {
    }

    static CatalogKnowledge.Builder read(InputStream rdfXml, GlossaryImport.Glossary glossary,
            CatalogKnowledge.Builder into) throws IOException {
        Element root = parse(rdfXml).getDocumentElement();
        Map<String, Read> concepts = new LinkedHashMap<>();
        String schemeName = null;
        String schemeLicence = null;
        // a concept may stand anywhere: at the top, or inside the property of another that names it
        for (Element node : descendants(root)) {
            if (is(node, "ConceptScheme")) {
                schemeName = first(text(node, DCT, "title"), text(node, DC, "title"), text(node, SKOS, "prefLabel"));
                schemeLicence = first(link(node, DCT, "license"), link(node, CC, "license"), link(node, DCT, "rights"),
                        link(node, DC, "rights"));
            } else if (is(node, "Concept")) {
                String iri = node.getAttributeNS(RDF, "about");
                if (iri.isEmpty()) {
                    throw new IllegalArgumentException("a concept without rdf:about cannot be named");
                }
                // a concept said in several places is one: what each place says is taken together
                concepts.merge(iri, new Read(iri, labels(node, "prefLabel"), alternatives(node),
                        labels(node, "definition"), labels(node, "example"), labels(node, "scopeNote"),
                        links(node, "broader"), links(node, "narrower"), links(node, "related")), Read::and);
            }
        }
        if (concepts.isEmpty()) {
            throw new IllegalArgumentException("the file holds no SKOS concept");
        }
        String name = glossary.name() != null ? glossary.name() : schemeName != null ? schemeName : glossary.id();
        String licence = glossary.licence() != null ? glossary.licence() : schemeLicence;
        Map<String, String> ids = ids(glossary.id(), concepts.keySet());
        // narrower both ways: what a concept names as narrower and what names it as broader
        Map<String, Set<String>> narrower = new LinkedHashMap<>();
        Map<String, Set<String>> related = new LinkedHashMap<>();
        for (Read concept : concepts.values()) {
            concept.narrower().stream().filter(concepts::containsKey)
                    .forEach(n -> narrower.computeIfAbsent(concept.iri(), k -> new LinkedHashSet<>()).add(n));
            concept.broader().stream().filter(concepts::containsKey)
                    .forEach(b -> narrower.computeIfAbsent(b, k -> new LinkedHashSet<>()).add(concept.iri()));
            concept.related().stream().filter(concepts::containsKey).forEach(r -> {
                related.computeIfAbsent(concept.iri(), k -> new LinkedHashSet<>()).add(r);
                related.computeIfAbsent(r, k -> new LinkedHashSet<>()).add(concept.iri());
            });
        }
        String taxonomy = glossary.id() + ":concepts";
        Map<String, List<String>> glossaries = new LinkedHashMap<>();
        for (Read concept : concepts.values()) {
            String id = ids.get(concept.iri());
            String label = first(concept.preferred().get(key(glossary.language())),
                    concept.preferred().values().stream().findFirst().orElse(null), id);
            into.concept(new Concept(id, label, first(concept.definition().get(key(glossary.language())),
                    concept.definition().values().stream().findFirst().orElse(null)), null, null, name,
                    related.getOrDefault(concept.iri(), Set.of()).stream().map(ids::get).toList()));
            for (Map.Entry<String, String> preferred : concept.preferred().entrySet()) {
                String language = preferred.getKey();
                String term = term(id, language);
                into.term(new Term(term, preferred.getValue(), spoken(language), name,
                        concept.definition().get(language), concept.example().get(language),
                        concept.scope().get(language), null, false,
                        sameLanguage(narrower.get(concept.iri()), language, concepts, ids),
                        sameLanguage(related.get(concept.iri()), language, concepts, ids), List.of(id)));
                glossaries.computeIfAbsent(language, l -> new ArrayList<>()).add(term);
            }
            for (Map.Entry<String, List<String>> alternative : concept.alternative().entrySet()) {
                String language = alternative.getKey();
                String preferred = concept.preferred().containsKey(language) ? term(id, language) : null;
                int i = 0;
                for (String text : alternative.getValue()) {
                    String term = term(id, language) + ":" + ++i;
                    into.term(new Term(term, text, spoken(language), name, null, null, null, preferred, false,
                            List.of(), List.of(), List.of(id)));
                    glossaries.computeIfAbsent(language, l -> new ArrayList<>()).add(term);
                }
            }
        }
        into.container(new Container(glossary.id(), ContainerKind.DOMAIN, name, null, null, List.of(), licence, null,
                null));
        into.container(new Container(taxonomy, ContainerKind.TAXONOMY, name, null, glossary.id(),
                concepts.keySet().stream().map(ids::get).toList(), licence, null, null));
        glossaries.forEach((language, terms) -> into.container(new Container(
                glossary.id() + ":" + (language.isEmpty() ? "und" : language), ContainerKind.GLOSSARY, name,
                spoken(language), glossary.id(), terms, licence, null, null)));
        return into;
    }

    private static Document parse(InputStream rdfXml) throws IOException {
        try {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setNamespaceAware(true);
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            // a vocabulary needs no document type: none is read, nothing outside the file is fetched
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
            factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
            factory.setXIncludeAware(false);
            factory.setExpandEntityReferences(false);
            DocumentBuilder builder = factory.newDocumentBuilder();
            return builder.parse(rdfXml);
        } catch (ParserConfigurationException | SAXException notRead) {
            throw new IllegalArgumentException("the file is not RDF/XML: " + notRead.getMessage(), notRead);
        }
    }

    /** The ids of the concepts: the vocabulary's id and the last part of the IRI, the IRI where that is not unique. */
    private static Map<String, String> ids(String vocabulary, Set<String> iris) {
        Map<String, Integer> seen = new LinkedHashMap<>();
        iris.forEach(iri -> seen.merge(local(iri), 1, Integer::sum));
        Map<String, String> ids = new LinkedHashMap<>();
        iris.forEach(iri -> ids.put(iri, vocabulary + ":" + (seen.get(local(iri)) == 1 ? local(iri) : iri)));
        return ids;
    }

    private static String local(String iri) {
        int cut = Math.max(iri.lastIndexOf('#'), iri.lastIndexOf('/'));
        return cut >= 0 && cut < iri.length() - 1 ? iri.substring(cut + 1) : iri;
    }

    private static String term(String concept, String language) {
        return concept + "@" + (language.isEmpty() ? "und" : language);
    }

    private static List<String> sameLanguage(Set<String> iris, String language, Map<String, Read> concepts,
            Map<String, String> ids) {
        if (iris == null) {
            return List.of();
        }
        return iris.stream().filter(iri -> concepts.get(iri).preferred().containsKey(language))
                .map(iri -> term(ids.get(iri), language)).toList();
    }

    private static boolean is(Element node, String skosClass) {
        if (SKOS.equals(node.getNamespaceURI()) && skosClass.equals(node.getLocalName())) {
            return true;
        }
        for (Element type : children(node)) {
            if (RDF.equals(type.getNamespaceURI()) && "type".equals(type.getLocalName())
                    && (SKOS + skosClass).equals(type.getAttributeNS(RDF, "resource"))) {
                return true;
            }
        }
        return false;
    }

    private static Map<String, String> labels(Element concept, String property) {
        Map<String, String> labels = new LinkedHashMap<>();
        for (Element child : children(concept)) {
            if (SKOS.equals(child.getNamespaceURI()) && property.equals(child.getLocalName())) {
                labels.putIfAbsent(language(child), child.getTextContent().strip());
            }
        }
        return labels;
    }

    private static Map<String, List<String>> alternatives(Element concept) {
        Map<String, List<String>> labels = new LinkedHashMap<>();
        for (Element child : children(concept)) {
            if (SKOS.equals(child.getNamespaceURI()) && "altLabel".equals(child.getLocalName())) {
                labels.computeIfAbsent(language(child), l -> new ArrayList<>()).add(child.getTextContent().strip());
            }
        }
        return labels;
    }

    private static List<String> links(Element concept, String property) {
        List<String> links = new ArrayList<>();
        for (Element child : children(concept)) {
            if (SKOS.equals(child.getNamespaceURI()) && property.equals(child.getLocalName())) {
                String resource = child.getAttributeNS(RDF, "resource");
                if (!resource.isEmpty()) {
                    links.add(resource);
                }
                children(child).stream().map(object -> object.getAttributeNS(RDF, "about"))
                        .filter(about -> !about.isEmpty()).forEach(links::add);
            }
        }
        return links;
    }

    private static String text(Element node, String namespace, String property) {
        for (Element child : children(node)) {
            if (namespace.equals(child.getNamespaceURI()) && property.equals(child.getLocalName())) {
                return child.getTextContent().strip();
            }
        }
        return null;
    }

    /** A property given as a resource or as text. */
    private static String link(Element node, String namespace, String property) {
        for (Element child : children(node)) {
            if (namespace.equals(child.getNamespaceURI()) && property.equals(child.getLocalName())) {
                String resource = child.getAttributeNS(RDF, "resource");
                return resource.isEmpty() ? child.getTextContent().strip() : resource;
            }
        }
        return null;
    }

    /** The language of a literal, as {@code xml:lang} gives it here or on an element around it; empty for none. */
    private static String language(Element literal) {
        for (Node node = literal; node instanceof Element element; node = node.getParentNode()) {
            if (element.hasAttributeNS(XML, "lang")) {
                return element.getAttributeNS(XML, "lang");
            }
        }
        return "";
    }

    private static String spoken(String language) {
        return language.isEmpty() ? null : language;
    }

    private static String key(String language) {
        return language == null ? "" : language;
    }

    private static List<Element> descendants(Element root) {
        List<Element> all = new ArrayList<>();
        List<Element> next = new ArrayList<>(children(root));
        while (!next.isEmpty()) {
            Element element = next.removeFirst();
            all.add(element);
            next.addAll(children(element));
        }
        return all;
    }

    private static List<Element> children(Element parent) {
        List<Element> children = new ArrayList<>();
        for (Node node = parent.getFirstChild(); node != null; node = node.getNextSibling()) {
            if (node instanceof Element element) {
                children.add(element);
            }
        }
        return children;
    }

    @SafeVarargs
    private static <T> T first(T... values) {
        for (T value : values) {
            if (value != null && !(value instanceof String text && text.isEmpty())) {
                return value;
            }
        }
        return null;
    }
}
