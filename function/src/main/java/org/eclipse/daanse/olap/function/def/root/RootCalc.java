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
package org.eclipse.daanse.olap.function.def.root;

import java.util.List;

import org.eclipse.daanse.olap.api.element.Hierarchy;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.evaluator.Evaluator;
import org.eclipse.daanse.olap.api.type.Type;
import org.eclipse.daanse.olap.calc.base.nested.AbstractNestedTupleCalc;

/** The root member of each hierarchy: its All member, the default member the role sees where it has none. */
public class RootCalc extends AbstractNestedTupleCalc {

    private final List<Hierarchy> hierarchies;

    public RootCalc(Type type, List<Hierarchy> hierarchies) {
        super(type);
        this.hierarchies = List.copyOf(hierarchies);
    }

    @Override
    public Member[] evaluateInternal(Evaluator evaluator) {
        Member[] members = new Member[hierarchies.size()];
        for (int i = 0; i < members.length; i++) {
            Hierarchy hierarchy = hierarchies.get(i);
            members[i] = hierarchy.hasAll() ? hierarchy.getAllMember()
                    : evaluator.getCatalogReader().getHierarchyDefaultMember(hierarchy);
        }
        return members;
    }

    @Override
    public boolean dependsOn(Hierarchy hierarchy) {
        return false;
    }
}
