/*
 * Copyright (c) 2026 Contributors to the Eclipse Foundation.
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 * SPDX-License-Identifier: EPL-2.0
 *
 * Contributors:
 *   Stefan Bischof (bipolis.org) - initial
 */
package org.eclipse.daanse.olap.runtime;

import java.util.Locale;
import org.eclipse.daanse.olap.api.element.OlapElement;
import org.eclipse.daanse.olap.api.formatter.MemberPropertyFormatter;
import org.eclipse.daanse.olap.element.PropertyBase;
import org.eclipse.daanse.olap.metadata.model.LocalizedText;

/** A member property a level declares, with the formatter the level gave it, if any. */
public class RuntimeProperty extends PropertyBase {

    private final MemberPropertyFormatter formatter;
    private String caption;

    public RuntimeProperty(String name, Datatype type, String description) {
        this(name, type, description, null);
    }

    /**
     * @param formatter turns the value of this property into the text a client shows; {@code null} when
     *            the level declared none, and then the value speaks for itself
     */
    public RuntimeProperty(String name, Datatype type, String description, MemberPropertyFormatter formatter) {
        super(name, type, false, true, false, description);
        this.formatter = formatter;
    }

    private LocalizedText captions;
    private LocalizedText descriptions;

    /**
     * The caption the catalog gave the property, and its caption and description in other languages; without a
     * caption the name shows.
     */
    RuntimeProperty captioned(LocalizedText caption,
            LocalizedText description) {
        this.caption = caption == null ? null : caption.text();
        this.captions = caption;
        this.descriptions = description;
        return this;
    }

    @Override
    public String getLocalized(OlapElement.LocalizedProperty property,
            Locale locale) {
        LocalizedText text = switch (property) {
        case CAPTION -> captions;
        case DESCRIPTION -> descriptions;
        case DISPLAY_FOLDER -> null;
        };
        String translated = text == null || text.translations().isEmpty() ? null : text.resolve(locale);
        return translated != null ? translated : super.getLocalized(property, locale);
    }

    @Override
    public String getCaption() {
        return caption == null ? super.getCaption() : caption;
    }

    @Override
    public MemberPropertyFormatter getFormatter() {
        return formatter;
    }
}
