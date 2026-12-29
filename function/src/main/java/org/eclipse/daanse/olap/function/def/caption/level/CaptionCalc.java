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
package org.eclipse.daanse.olap.function.def.caption.level;

import java.util.Locale;
import org.eclipse.daanse.olap.api.element.MetaElement;
import org.eclipse.daanse.olap.api.element.OlapElement;
import org.eclipse.daanse.olap.api.evaluator.Evaluator;
import org.eclipse.daanse.olap.api.calc.LevelCalc;
import org.eclipse.daanse.olap.api.element.Level;
import org.eclipse.daanse.olap.api.type.Type;
import org.eclipse.daanse.olap.calc.base.nested.AbstractNestedStringCalc;

public class CaptionCalc extends AbstractNestedStringCalc {

    protected CaptionCalc(Type type, final LevelCalc levelCalc) {
        super(type, levelCalc);
    }

    @Override
    public String evaluateInternal(Evaluator evaluator) {
        final Level level = getChildCalc(0, LevelCalc.class).evaluate(evaluator);
        return caption(level, evaluator);
    }


    /** The caption in the language of the connection where the catalog gives one, else the plain one. */
    private static <T extends MetaElement
            & OlapElement> String caption(T element, Evaluator evaluator) {
        Locale locale = evaluator.getQuery().getConnection().getLocale();
        return element.getMetaData()
                .getLocalized(OlapElement.LocalizedProperty.CAPTION, locale)
                .orElseGet(element::getCaption);
    }

}
