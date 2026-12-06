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

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.eclipse.daanse.xmla.model.mddataset.Axis;
import org.eclipse.daanse.xmla.model.mddataset.AxisInfo;
import org.eclipse.daanse.xmla.model.mddataset.CellProperty;
import org.eclipse.daanse.xmla.model.mddataset.HierarchyInfo;
import org.eclipse.daanse.xmla.model.mddataset.MdDataset;
import org.eclipse.daanse.xmla.model.mddataset.MemberType;
import org.eclipse.daanse.xmla.model.mddataset.SetType;
import org.eclipse.daanse.xmla.model.mddataset.TupleType;
import org.eclipse.daanse.xmla.model.mddataset.TuplesType;

/**
 * The slicer of an answer as a client reads it: the {@code AxisInfo} and the {@code Axis} named SlicerAxis, the
 * members matched to their hierarchy by the {@code Hierarchy} attribute.
 *
 * @param info    the hierarchies the {@code AxisInfo} names, in its order; empty when there is no such
 *                {@code AxisInfo}
 * @param hasInfo whether the answer has an {@code AxisInfo} named SlicerAxis
 * @param hasAxis whether the answer has an {@code Axis} named SlicerAxis
 * @param sets    the sets of the slicer {@code Axis}, each a list of tuples, each tuple its members
 */
record SlicerView(boolean hasInfo, List<String> info, boolean hasAxis, List<List<List<MemberType>>> sets) {

    static final String SLICER = "SlicerAxis";

    static SlicerView of(MdDataset dataset) {
        Optional<AxisInfo> axisInfo = dataset.getOlapInfo() == null ? Optional.empty()
                : dataset.getOlapInfo().getAxesInfo().getAxisInfo().stream()
                        .filter(candidate -> SLICER.equals(candidate.getName())).findFirst();
        List<String> info = axisInfo.map(found -> found.getHierarchyInfo().stream().map(HierarchyInfo::getName)
                .toList()).orElse(List.of());
        Optional<Axis> axis = dataset.getAxes() == null ? Optional.empty()
                : dataset.getAxes().getAxis().stream().filter(candidate -> SLICER.equals(candidate.getName()))
                        .findFirst();
        List<List<List<MemberType>>> sets = new ArrayList<>();
        axis.ifPresent(found -> {
            for (SetType set : found.getSetType()) {
                List<List<MemberType>> tuples = new ArrayList<>();
                if (set instanceof TuplesType tuplesType) {
                    for (TupleType tuple : tuplesType.getTuple()) {
                        tuples.add(List.copyOf(tuple.getMember()));
                    }
                }
                sets.add(tuples);
            }
        });
        return new SlicerView(axisInfo.isPresent(), info, axis.isPresent(), sets);
    }

    /** The members of the one tuple of the slicer axis; fails when the axis holds anything else. */
    List<MemberType> members() {
        if (sets.size() != 1 || sets.get(0).size() != 1) {
            throw new AssertionError("the slicer axis was expected to hold one set of one tuple, it holds " + sets);
        }
        return sets.get(0).get(0);
    }

    /** The hierarchies of the one tuple, in its order, by the {@code Hierarchy} attribute. */
    List<String> axis() {
        return members().stream().map(MemberType::getHierarchy).toList();
    }

    /** The unique name of the member the slicer names for that hierarchy, empty when it names none. */
    Optional<String> memberOf(String hierarchy) {
        return members().stream().filter(member -> hierarchy.equals(member.getHierarchy())).findFirst()
                .map(member -> property(member, "UName"));
    }

    /** One property of a member, by the tag it is written with; empty text when the member has none. */
    static String property(MemberType member, String tag) {
        return member.getAny().stream().filter(CellProperty.class::isInstance).map(CellProperty.class::cast)
                .filter(property -> tag.equals(property.getTagName())).map(CellProperty::getValue).findFirst()
                .orElse("");
    }
}
