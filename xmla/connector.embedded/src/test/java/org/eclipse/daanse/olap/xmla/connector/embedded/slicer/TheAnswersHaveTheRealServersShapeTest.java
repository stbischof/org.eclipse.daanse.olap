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
package org.eclipse.daanse.olap.xmla.connector.embedded.slicer;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

import org.eclipse.daanse.xmla.api.XmlaRefusedException;
import org.eclipse.daanse.xmla.client.jdk.httpclient.EmfXmlaClient;
import org.eclipse.daanse.xmla.model.io.NormalisedAxes;
import org.eclipse.daanse.xmla.model.io.XmlaFaultException;
import org.eclipse.daanse.xmla.model.mddataset.Axis;
import org.eclipse.daanse.xmla.model.mddataset.AxisInfo;
import org.eclipse.daanse.xmla.model.mddataset.MdDataset;
import org.eclipse.daanse.xmla.model.mddataset.MemberType;
import org.eclipse.daanse.xmla.model.rowset.multidimensional.MdschemaHierarchiesRow;
import org.eclipse.daanse.xmla.model.xmla.Discover;
import org.eclipse.daanse.xmla.model.xmla.PropertyList;
import org.eclipse.daanse.xmla.model.xmla.RequestTypeEnum;
import org.eclipse.daanse.xmla.model.xmla.RestrictionEntry;
import org.eclipse.daanse.xmla.model.xmla.Statement;
import org.eclipse.daanse.xmla.model.xmla.XmlaFactory;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.util.EcoreUtil;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

/**
 * The answers of the shop and of a real Analysis Services server compared by their shape, case by case: whether
 * there is a slicer, its form, whether it holds every visible hierarchy on no axis, whether its members moved
 * from the defaults, the form of the axes, error cells and their numbers, faults and their numbers. Runs only where
 * a local file of cases is named with {@code -Ddaanse.compare.cases=<file>} and the account with
 * {@code -Ddaanse.compare.account=<file>}; neither the statements of the real server nor its account are part of
 * this repository.
 *
 * <p>The cases file holds one line {@code REAL<TAB>catalog<TAB>cube} and then one line per case:
 * {@code id<TAB>properties<TAB>statement of the real server<TAB>statement of the shop}, the properties written as
 * {@code Name=value;Name=value}. The account file holds {@code SSAS_URL}, {@code SSAS_USER} and {@code SSAS_PASS}
 * as {@code KEY=value} lines; it is read, never written out. Requests to the real server keep 6.5 seconds apart.
 */
@EnabledIfSystemProperty(named = "daanse.compare.cases", matches = ".+")
class TheAnswersHaveTheRealServersShapeTest {

    private static final long GAP_MILLIS = 6500;

    record Case(String id, Map<String, String> properties, String real, String ours) {
    }

    /** The shape of one answer; two answers of the same case agree when their shapes are equal. */
    record Shape(boolean fault, List<Long> faultNumbers, String parts, boolean slicerInfo, boolean slicerAxis,
            String slicerForm, boolean infoIsAxis, boolean full, boolean measuresOnSlicer, String moved,
            List<String> axisForms, boolean errorCells, List<String> cellErrorNumbers) {
    }

    private long lastRequest;

    @Test
    void everyCaseHasTheRealServersShape() throws Exception {
        List<String> lines = Files.readAllLines(Path.of(System.getProperty("daanse.compare.cases")));
        String[] real = lines.stream().filter(line -> line.startsWith("REAL\t")).findFirst()
                .orElseThrow(() -> new AssertionError("the cases file names no real catalog")).split("\t");
        List<Case> cases = new ArrayList<>();
        for (String line : lines) {
            if (line.isBlank() || line.startsWith("#") || line.startsWith("REAL\t")) {
                continue;
            }
            String[] parts = line.split("\t");
            Map<String, String> properties = new LinkedHashMap<>();
            for (String pair : parts[1].split(";")) {
                if (pair.contains("=")) {
                    properties.put(pair.substring(0, pair.indexOf('=')).trim(), pair.substring(pair.indexOf('=') + 1));
                }
            }
            cases.add(new Case(parts[0], properties, parts[2], parts[3]));
        }
        Map<String, String> account = account(Path.of(System.getProperty("daanse.compare.account")));
        EmfXmlaClient server = EmfXmlaClient.basic(URI.create(account.get("SSAS_URL")), account.get("SSAS_USER"),
                account.get("SSAS_PASS"));

        List<String> differences = new ArrayList<>();
        try (ShopWorld shop = ShopWorld.open()) {
            Map<String, String> realDefaults = defaults(rows(server, real[1], real[2]));
            Map<String, String> shopDefaults = defaults(shop.discover("MDSCHEMA_HIERARCHIES",
                    Map.of("CATALOG_NAME", ShopWorld.CATALOG, "CUBE_NAME", ShopWorld.CUBE)));
            for (Case each : cases) {
                Shape theirs = shapeOf(() -> realAnswer(server, real[1], each), realDefaults);
                Shape ours = shapeOf(() -> shop.answer(each.ours(), properties(each.properties())), shopDefaults);
                System.out.println(each.id() + (theirs.equals(ours) ? " same" : " DIFFERENT") + "\n  real " + theirs
                        + "\n  ours " + ours);
                if (!theirs.equals(ours)) {
                    differences.add(each.id() + ": real " + theirs + " / ours " + ours);
                }
            }
        }
        assertThat(differences).as("cases whose answer has another shape than the real server's").isEmpty();
    }

    private interface Answer {
        EObject get() throws Exception;
    }

    private static Shape shapeOf(Answer answer, Map<String, String> defaults) {
        EObject payload;
        try {
            payload = answer.get();
        } catch (Exception | AssertionError failed) {
            return new Shape(true, numbersOf(failed), "", false, false, "", false, false, false, "", List.of(), false,
                    List.of());
        }
        if (!(payload instanceof MdDataset original)) {
            return new Shape(false, List.of(), "empty", false, false, "", false, false, false, "", List.of(), false,
                    List.of());
        }
        List<String> axisForms = new ArrayList<>();
        String slicerForm = "none";
        if (original.getAxes() != null) {
            for (Axis axis : original.getAxes().getAxis()) {
                String form = axis.getSetType().isEmpty() ? "nothing" : axis.getSetType().getFirst().eClass().getName();
                if ("SlicerAxis".equals(axis.getName())) {
                    slicerForm = form;
                } else {
                    axisForms.add(form);
                }
            }
        }
        MdDataset dataset = NormalisedAxes.withTuples(EcoreUtil.copy(original));
        String parts = (dataset.getOlapInfo() != null ? "O" : "") + (dataset.getAxes() != null ? "A" : "")
                + (dataset.getCellData() != null ? "C" : "");
        SlicerView slicer = SlicerView.of(dataset);
        Set<String> onAxes = new LinkedHashSet<>();
        List<String> infoOfSlicer = List.of();
        if (dataset.getOlapInfo() != null && dataset.getOlapInfo().getAxesInfo() != null) {
            for (AxisInfo info : dataset.getOlapInfo().getAxesInfo().getAxisInfo()) {
                List<String> names = info.getHierarchyInfo().stream().map(h -> h.getName()).toList();
                if ("SlicerAxis".equals(info.getName())) {
                    infoOfSlicer = names;
                } else {
                    onAxes.addAll(names);
                }
            }
        }
        List<MemberType> members = slicer.hasAxis() && slicer.sets().size() == 1
                && slicer.sets().getFirst().size() == 1 ? slicer.members() : List.of();
        List<String> slicerHierarchies = members.stream().map(MemberType::getHierarchy).toList();
        Set<String> expected = new LinkedHashSet<>(defaults.keySet());
        expected.removeAll(onAxes);
        boolean full = slicer.hasAxis() && new LinkedHashSet<>(slicerHierarchies).containsAll(expected);
        long moved = members.stream()
                .filter(member -> !SlicerView.property(member, "UName").equals(defaults.get(member.getHierarchy())))
                .count();
        boolean errorCells = dataset.getCellData() != null && dataset.getCellData().getCell().stream()
                .anyMatch(cell -> cell.getValue() != null && !cell.getValue().getError().isEmpty());
        List<String> cellErrorNumbers = dataset.getCellData() == null ? List.of()
                : dataset.getCellData().getCell().stream().filter(cell -> cell.getValue() != null)
                        .flatMap(cell -> cell.getValue().getError().stream())
                        .map(error -> String.valueOf(error.getErrorCode())).distinct().sorted().toList();
        return new Shape(false, List.of(), parts, slicer.hasInfo(), slicer.hasAxis(), slicerForm,
                infoOfSlicer.equals(slicerHierarchies), full, slicerHierarchies.contains("[Measures]"),
                moved == 0 ? "none" : moved == 1 ? "one" : "several", axisForms, errorCells, cellErrorNumbers);
    }

    /** The numbers a refusal carries, as the client reads them from a fault or this server raises them. */
    private static List<Long> numbersOf(Throwable failed) {
        if (failed instanceof XmlaFaultException fault) {
            return fault.errorCodes();
        }
        if (failed instanceof XmlaRefusedException refused) {
            return refused.errors().stream().map(XmlaRefusedException.Error::code).toList();
        }
        return List.of();
    }

    /** The default member of every visible hierarchy of the cube, the measures included. */
    private static Map<String, String> defaults(List<EObject> rows) {
        Map<String, String> defaults = new LinkedHashMap<>();
        for (EObject row : rows) {
            if (row instanceof MdschemaHierarchiesRow hierarchy
                    && !Boolean.FALSE.equals(hierarchy.getHierarchyIsVisible())) {
                defaults.put(hierarchy.getHierarchyUniqueName(), hierarchy.getDefaultMember());
            }
        }
        return defaults;
    }

    private List<EObject> rows(EmfXmlaClient server, String catalog, String cube) throws Exception {
        XmlaFactory factory = XmlaFactory.eINSTANCE;
        Discover request = factory.createDiscover();
        request.setRequestType(RequestTypeEnum.MDSCHEMA_HIERARCHIES);
        request.setRestrictions(factory.createRestrictions());
        for (String[] pair : new String[][] { { "CATALOG_NAME", catalog }, { "CUBE_NAME", cube } }) {
            RestrictionEntry entry = factory.createRestrictionEntry();
            entry.setName(pair[0]);
            entry.setValue(pair[1]);
            request.getRestrictions().getRestrictionList().add(entry);
        }
        request.setProperties(factory.createProperties());
        PropertyList list = factory.createPropertyList();
        list.setCatalog(catalog);
        request.getProperties().setPropertyList(list);
        pace();
        return server.discover(request);
    }

    private EObject realAnswer(EmfXmlaClient server, String catalog, Case each) throws Exception {
        Statement statement = XmlaFactory.eINSTANCE.createStatement();
        statement.setStatement(each.real());
        PropertyList list = XmlaFactory.eINSTANCE.createPropertyList();
        list.setCatalog(catalog);
        list.setFormat("Multidimensional");
        list.setAxisFormat("TupleFormat");
        list.setContent("SchemaData");
        properties(each.properties()).accept(list);
        pace();
        var result = server.execute(statement, list);
        if (result.hasMessages() && !(result.payload() instanceof MdDataset dataset && dataset.getCellData() != null)) {
            throw new IllegalStateException("the server reported an error");
        }
        return result.payload();
    }

    private static Consumer<PropertyList> properties(Map<String, String> properties) {
        return list -> properties.forEach((name, value) -> {
            switch (name) {
            case "Catalog" -> list.setCatalog(value);
            case "Content" -> list.setContent(value);
            case "DbpropMsmdOptimizeResponse" -> list.setDbpropMsmdOptimizeResponse(Long.valueOf(value));
            default -> throw new IllegalArgumentException("no property " + name + " in the cases");
            }
        });
    }

    private void pace() throws InterruptedException {
        long wait = lastRequest + GAP_MILLIS - System.currentTimeMillis();
        if (wait > 0) {
            Thread.sleep(wait);
        }
        lastRequest = System.currentTimeMillis();
    }

    private static Map<String, String> account(Path file) throws Exception {
        Map<String, String> account = new HashMap<>();
        for (String line : Files.readAllLines(file)) {
            String entry = line.strip().startsWith("export ") ? line.strip().substring(7) : line.strip();
            int at = entry.indexOf('=');
            if (at > 0 && !entry.startsWith("#")) {
                String value = entry.substring(at + 1).strip();
                if (value.length() > 1 && (value.startsWith("\"") && value.endsWith("\"")
                        || value.startsWith("'") && value.endsWith("'"))) {
                    value = value.substring(1, value.length() - 1);
                }
                account.put(entry.substring(0, at).strip(), value);
            }
        }
        return account;
    }
}
