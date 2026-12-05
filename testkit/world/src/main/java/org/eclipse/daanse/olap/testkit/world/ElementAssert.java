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
package org.eclipse.daanse.olap.testkit.world;

import java.util.List;
import java.util.Objects;

import org.eclipse.daanse.olap.api.catalog.CatalogReader;
import org.eclipse.daanse.olap.api.element.OlapElement;
import org.opentest4j.AssertionFailedError;

/**
 * What every element of a catalog has: name, unique name, caption, description, visibility, as in
 * {@code MetadataAssert.thatCube(world, "Sales").hasCaption("Sales").isVisible()}.
 *
 * @param <S> the assert itself, so that the checks chain
 * @param <E> the kind of element
 */
public abstract class ElementAssert<S extends ElementAssert<S, E>, E extends OlapElement> {

    protected final CatalogReader reader;
    protected final E element;

    protected ElementAssert(CatalogReader reader, E element) {
        this.reader = reader;
        this.element = Objects.requireNonNull(element, "element");
    }

    @SuppressWarnings("unchecked")
    private S self() {
        return (S) this;
    }

    public E element() {
        return element;
    }

    protected S check(String what, Object expected, Object actual) {
        if (!Objects.equals(expected, actual)) {
            throw new AssertionFailedError(what + " of " + element.getUniqueName() + "\nexpected: " + expected
                    + "\nactual:   " + actual, expected, actual);
        }
        return self();
    }

    /** Fails unless the value is one of the expected ones, for what the engine may leave unset. */
    protected S checkIn(String what, List<Object> expected, Object actual) {
        if (!expected.contains(actual)) {
            throw new AssertionFailedError(what + " of " + element.getUniqueName() + "\nexpected one of: " + expected
                    + "\nactual:          " + actual, expected, actual);
        }
        return self();
    }

    protected S checkNames(String what, List<String> expected, List<String> actual) {
        if (!expected.equals(actual)) {
            throw Texts.mismatch(what + " of " + element.getUniqueName(), expected, actual);
        }
        return self();
    }

    public S hasName(String name) {
        return check("name", name, element.getName());
    }

    public S hasUniqueName(String uniqueName) {
        return check("unique name", uniqueName, element.getUniqueName());
    }

    public S hasCaption(String caption) {
        return check("caption", caption, element.getCaption());
    }

    public S hasDescription(String description) {
        return check("description", description, element.getDescription());
    }

    public S isVisible() {
        return check("visible", true, element.isVisible());
    }

    public S isNotVisible() {
        return check("visible", false, element.isVisible());
    }
}
