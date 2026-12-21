/*
 * Copyright (c) 2022 Contributors to the Eclipse Foundation.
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
package org.eclipse.daanse.olap.exceptions;

import java.text.MessageFormat;

import org.eclipse.daanse.olap.api.exception.OlapRuntimeException;

@SuppressWarnings("serial")
public class MemberNotFoundException extends OlapRuntimeException {

	private final static String memberNotFound = "Member ''{0}'' not found";

	public MemberNotFoundException(String o) {
		super(MessageFormat.format(memberNotFound, o));
	}

	/** Not found in that cube; without a cube the message is the one above. */
	public MemberNotFoundException(String o, String cube) {
		super(MessageFormat.format(memberNotFound, o) + (cube == null ? "" : " in cube '" + cube + "'"));
	}
}
