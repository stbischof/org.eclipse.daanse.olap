/*
* Copyright (c) 2024 Contributors to the Eclipse Foundation.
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
package org.eclipse.daanse.olap.calc.base.type.hierarchy;

import java.util.Map;
import java.util.Set;

import org.eclipse.daanse.olap.api.evaluator.Evaluator;
import org.eclipse.daanse.olap.api.calc.HierarchyCalc;
import org.eclipse.daanse.olap.api.element.Hierarchy;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.exception.OlapRuntimeException;
import org.eclipse.daanse.olap.api.query.component.ResolvedFunCall;
import org.eclipse.daanse.olap.api.type.SetType;
import org.eclipse.daanse.olap.api.type.Type;
import org.eclipse.daanse.olap.calc.base.nested.AbstractNestedMemberCalc;
import org.eclipse.daanse.olap.evaluator.EvaluatorImpl;
import org.eclipse.daanse.olap.exceptions.CurrentMemberWithCompoundSlicerException;
import org.eclipse.daanse.olap.fun.FollowedMembers;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class HierarchyCurrentMemberCalc extends AbstractNestedMemberCalc {
    private static final Logger LOGGER = LoggerFactory.getLogger(HierarchyCurrentMemberCalc.class);
    private final HierarchyCalc hierarchyCalc;

    public HierarchyCurrentMemberCalc(Type type, HierarchyCalc hierarchyCalc) {
        super(type, hierarchyCalc);
        this.hierarchyCalc = hierarchyCalc;
    }

    @Override
    public Member evaluateInternal(Evaluator evaluator) {
        Hierarchy hierarchy = hierarchyCalc.evaluate(evaluator);
        validateSlicerMembers(hierarchy, evaluator);
        return current(hierarchy, evaluator);
    }

    /**
     * The current member of a hierarchy. Inside the formula of a calculated measure, [Measures].CurrentMember
     * is that measure itself, as Analysis Services answers ("Foo" for a measure Foo that asks for its own
     * name), while the context holds the default measure so that the formula reads its cells. So while the
     * context still holds that default measure, the measure being worked out is the current one; reading its
     * value then is the cycle Analysis Services reports too. Other hierarchies answer their context member:
     * formulas such as Aggregate([Geo].CurrentMember.Children) build on it.
     */
    public static Member current(Hierarchy hierarchy, Evaluator evaluator) {
        Member member = evaluator.getContext(hierarchy);
        if (!(evaluator instanceof EvaluatorImpl impl)) {
            return member;
        }
        Member[] defaults = impl.getRoot().defaultMembers;
        int ordinal = hierarchy.getOrdinalInCube();
        if (ordinal < 0 || ordinal >= defaults.length) {
            return member;
        }
        if (hierarchy.getDimension() != null && hierarchy.getDimension().isMeasures()) {
            Member expanding = impl.getExpanding();
            if (expanding != null && expanding.isMeasure() && expanding.isCalculated()
                    && expanding.getHierarchy().equals(hierarchy)
                    && member.equals(defaults[ordinal])) {
                return expanding;
            }
            return member;
        }
        // a hierarchy left at its default follows a sister hierarchy that is set, as far as the rows determine it
        // (auto-exists): under [Subcategory].[Sail Boats] the category is Boats
        return impl.getRoot().followedMembers.follow(hierarchy, member, defaults[ordinal], evaluator,
                other -> other.getOrdinalInCube() < 0 || other.getOrdinalInCube() >= defaults.length ? null
                        : defaults[other.getOrdinalInCube()]);
    }

    @Override
    public boolean dependsOn(Hierarchy hierarchy) {
        Hierarchy own = hierarchyCalc.getType().getHierarchy();
        return hierarchyCalc.getType().usesHierarchy(hierarchy, false)
                || (own != null && FollowedMembers.mayFollow(own, hierarchy));
    }

    public static void validateSlicerMembers(Hierarchy hierarchy, Evaluator evaluator) {
        //if (evaluator instanceof RolapEvaluator rev) {

            String alertValue = evaluator.getCatalogReader().getContext()
                    .getConfig().currentMemberWithCompoundSlicerAlert();

            if (alertValue.equalsIgnoreCase("OFF")) {
                return; // No validation
            }

            Map<Hierarchy, Set<Member>> map = evaluator.getSlicerMembersByHierarchy();
            Set<Member> members = map.get(hierarchy);

            if (members != null && (members.size() > 1 || standsForASet(members, hierarchy, evaluator))) {
                OlapRuntimeException exception = new CurrentMemberWithCompoundSlicerException(hierarchy.getUniqueName());

                if (alertValue.equalsIgnoreCase("WARN")) {
                    LOGGER.warn(exception.getMessage());
                } else if (alertValue.equalsIgnoreCase("ERROR")) {
                    throw new CurrentMemberWithCompoundSlicerException(hierarchy.getUniqueName());
                }
            }
        //}
    }


    /**
     * Whether the one slicer member of the hierarchy stands for a set where CurrentMember reads it: a
     * calculated member whose formula aggregates more than one element, the form a client sends for a choice
     * of several in a filter. Analysis Services refuses CurrentMember there as it does for several members.
     * Inside that formula, where the context holds one element of the set, CurrentMember is that element and
     * nothing is refused.
     */
    private static boolean standsForASet(Set<Member> members, Hierarchy hierarchy, Evaluator evaluator) {
        if (members.size() != 1) {
            return false;
        }
        Member only = members.iterator().next();
        if (!only.isCalculated() || !only.equals(evaluator.getContext(hierarchy))) {
            return false;
        }
        if (!(only.getExpression() instanceof ResolvedFunCall call)
                || !"Aggregate".equalsIgnoreCase(call.getFunDef().getFunctionMetaData().operationAtom().name())
                || call.getArgs().length == 0) {
            return false;
        }
        // a set literal of one element names one member -- unless that element is a set itself, as the range in
        // Aggregate({a: b}), which Analysis Services refuses as a set; any other set may hold several
        return !(call.getArgs()[0] instanceof ResolvedFunCall set
                && "{}".equals(set.getFunDef().getFunctionMetaData().operationAtom().name())
                && set.getArgs().length <= 1
                && (set.getArgs().length == 0
                        || !(set.getArgs()[0].getType() instanceof SetType)));
    }

}
