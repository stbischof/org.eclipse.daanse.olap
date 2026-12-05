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
package org.eclipse.daanse.olap.testkit.world;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * The queries of this test method, or of every test of this class, ask nothing a user would: they check the engine's
 * insides (caches, rights, nativization, error texts) or fail on purpose. The value says why in a few words
 * ({@code cache behaviour}, {@code access rights}, {@code error text}). A query asked with a question or a reason of
 * its own ({@link Ask}) keeps it.
 */
@Documented
@Retention(RetentionPolicy.RUNTIME)
@Target({ ElementType.TYPE, ElementType.METHOD })
public @interface NoQuestion {

    /** Why the queries ask nothing a user would, in a few words. */
    String value();
}
