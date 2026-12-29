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
package org.eclipse.daanse.olap.runtime;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

import org.eclipse.daanse.olap.api.element.Cube;
import org.eclipse.daanse.olap.api.element.Dimension;
import org.eclipse.daanse.olap.api.element.Hierarchy;
import org.eclipse.daanse.olap.api.element.KPI;
import org.eclipse.daanse.olap.api.element.MeasureGroup;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.element.NamedSet;
import org.eclipse.daanse.olap.api.element.OlapElement;
import org.eclipse.daanse.olap.api.element.Perspective;
import org.eclipse.daanse.olap.common.Util;
import org.eclipse.daanse.olap.metadata.model.PerspectiveDef;
import org.eclipse.daanse.olap.metadata.model.PerspectiveDimensionDef;

/**
 * A perspective of the runtime tree: its description over its cube.
 * <p>
 * The mask compares by name -- the names the description gives, which are the names of the cube's elements -- rather
 * than by the elements themselves, so it holds however the cube loads them. An empty list in the description shows all
 * of its kind.
 */
final class RuntimePerspective implements Perspective {

    private final PerspectiveDef def;
    private final Cube cube;
    /** The names of the stored measures it shows; {@code null} for all. */
    private final Set<String> storedMeasures;
    private volatile Optional<Member> defaultMeasure;

    /**
     * @param storedMeasures the names of the stored measures the perspective shows, worked out from its measure groups
     *                       and the cube's description; {@code null} when it shows them all
     */
    RuntimePerspective(PerspectiveDef def, Cube cube, Set<String> storedMeasures) {
        this.def = def;
        this.cube = cube;
        this.storedMeasures = storedMeasures == null ? null : Set.copyOf(storedMeasures);
    }

    @Override
    public String getName() {
        return def.name();
    }

    @Override
    public String getCaption() {
        return def.info().caption() == null ? def.name() : def.info().caption().text();
    }

    @Override
    public String getDescription() {
        return def.info().description() == null ? null : def.info().description().text();
    }

    @Override
    public String getLocalized(OlapElement.LocalizedProperty property,
            Locale locale) {
        return RuntimeTexts.in(property == OlapElement.LocalizedProperty.CAPTION
                ? def.info().caption()
                : property == OlapElement.LocalizedProperty.DESCRIPTION
                        ? def.info().description() : null,
                locale, () -> Perspective.super.getLocalized(property, locale));
    }

    @Override
    public boolean isVisible() {
        return def.info().visible();
    }

    @Override
    public Cube getCube() {
        return cube;
    }

    /** Looked up once, by its unique name in the cube, so a calculated measure of the cube answers too. */
    @Override
    public Member getDefaultMeasure() {
        Optional<Member> known = defaultMeasure;
        if (known == null) {
            known = def.defaultMeasure() == null ? Optional.empty()
                    : Optional.ofNullable(cube.getCatalogReader(null).getMemberByUniqueName(
                            Util.parseIdentifier("[Measures].[" + def.defaultMeasure().replace("]", "]]") + "]"),
                            false));
            defaultMeasure = known;
        }
        return known.orElse(null);
    }

    @Override
    public Optional<String> getDefaultMemberName(Hierarchy hierarchy) {
        return usage(hierarchy.getDimension()).map(shown -> shown.defaultMembers().get(hierarchy.getName()));
    }

    private Optional<PerspectiveDimensionDef> usage(Dimension dimension) {
        return def.dimensions().stream().filter(shown -> shown.usage().equals(dimension.getName())).findFirst();
    }

    @Override
    public boolean shows(Dimension dimension) {
        return dimension.isMeasures() || def.dimensions().isEmpty() || usage(dimension).isPresent();
    }

    @Override
    public boolean shows(Hierarchy hierarchy) {
        Dimension dimension = hierarchy.getDimension();
        if (dimension.isMeasures() || def.dimensions().isEmpty()) {
            return true;
        }
        return usage(dimension).map(shown -> shown.hierarchies().isEmpty()
                || shown.hierarchies().contains(hierarchy.getName())).orElse(false);
    }

    @Override
    public boolean shows(Member member) {
        if (member.isCalculated()) {
            return listed(def.calculatedMembers(), member.getName());
        }
        if (member.isMeasure()) {
            return storedMeasures == null || storedMeasures.contains(member.getName());
        }
        // a member of a hidden dimension stays usable, and its own lookup finds it (SSAS)
        return true;
    }

    @Override
    public boolean shows(MeasureGroup group) {
        return def.measureGroups().isEmpty()
                || def.measureGroups().stream().anyMatch(shown -> shown.group().equals(group.getName()));
    }

    @Override
    public boolean shows(NamedSet set) {
        return listed(def.namedSets(), set.getName());
    }

    @Override
    public boolean shows(KPI kpi) {
        return listed(def.kpis(), kpi.getName());
    }

    @Override
    public boolean showsAction(String actionName) {
        return listed(def.actions(), actionName);
    }

    /** Whether the perspective names the calculation, set, KPI or action: these it shows only where it names them. */
    private static boolean listed(List<String> names, String name) {
        return names.contains(name);
    }

    @Override
    public String toString() {
        return "perspective " + def.name() + " of " + cube.getName();
    }
}
