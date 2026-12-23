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
package org.eclipse.daanse.olap.function.def.udf.currentdatemember;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Date;
import java.util.List;
import java.util.Locale;

import org.eclipse.daanse.olap.api.query.Segment;
import org.eclipse.daanse.olap.api.calc.HierarchyCalc;
import org.eclipse.daanse.olap.api.calc.StringCalc;
import org.eclipse.daanse.olap.api.element.Dimension;
import org.eclipse.daanse.olap.api.element.Hierarchy;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.element.MatchType;
import org.eclipse.daanse.olap.api.evaluator.Evaluator;
import org.eclipse.daanse.olap.api.type.Type;
import org.eclipse.daanse.olap.calc.base.AbstractNestedCalc;
import org.eclipse.daanse.olap.common.Util;
import org.eclipse.daanse.olap.fun.DaanseEvaluationException;
import org.eclipse.daanse.olap.util.format.Format;

public class CurrentDateMemberCalc extends AbstractNestedCalc<Object> {

    private MatchType matchType;
    private HierarchyCalc hierarchyCalc;
    private StringCalc formatCalc;
    private Object resultDateMember;
    
    protected CurrentDateMemberCalc(Type type, final HierarchyCalc hierarchyCalc, final StringCalc formatCalc, MatchType matchType) {
        super(type);
        this.hierarchyCalc = hierarchyCalc;
        this.formatCalc = formatCalc;
        this.matchType = matchType;
    }

    /**
     * The start time of the query, written with the format in the locale of the connection, is the
     * unique name looked up -- in the hierarchy given only: a name that exists in another hierarchy is no
     * hit here. Looked up once per query. A format whose text is no member name fails naming the format.
     */
    @Override
    public Object evaluateInternal(Evaluator evaluator) {
        if (resultDateMember != null) {
            return resultDateMember;
        }
        Object arg0 = hierarchyCalc.evaluate(evaluator);
        final Hierarchy hierarchy = arg0 instanceof Hierarchy hier ? hier
                : arg0 instanceof Dimension dim ? dim.getHierarchy() : null;
        String formatArg = formatCalc.evaluate(evaluator);
        final Locale locale = evaluator.getConnectionLocale();
        final Format format = new Format((String) formatArg, locale);
        String currDateStr = format.format(getDate(evaluator));
        List<Segment> uniqueNames;
        try {
            uniqueNames = Util.parseIdentifier(currDateStr);
        } catch (RuntimeException e) {
            throw new DaanseEvaluationException("CurrentDateMember: the format '" + formatArg + "' gives '" + currDateStr
                    + "', which is no member name");
        }
        Member found = evaluator.getCatalogReader().getMemberByUniqueName(uniqueNames, false, matchType);
        if (found != null && hierarchy != null && found.getHierarchy() != hierarchy) {
            found = null;
        }
        resultDateMember = found != null ? found : hierarchy != null ? hierarchy.getNullMember() : null;
        return resultDateMember;
    }

    Date getDate(Evaluator evaluator) {
        LocalDateTime ldt = evaluator.getQueryStartTime();
        return Date.from(ldt.atZone(ZoneId.systemDefault()).toInstant());
    }

}
