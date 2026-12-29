/*
* Copyright (c) 2025 Contributors to the Eclipse Foundation.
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
package org.eclipse.daanse.olap.element;

import java.util.Locale;
import java.util.Map;
import java.util.Optional;

import org.eclipse.daanse.olap.api.element.MetaData;
import org.eclipse.daanse.olap.api.element.OlapElement.LocalizedProperty;

public class OlapMetaDataBase implements MetaData {

	private static final OlapMetaDataBase empty = new OlapMetaDataBase();

	protected Map<String, Object> innerMap;

	private OlapMetaDataBase() {
		this(Map.of());
	}

	public OlapMetaDataBase(Map<String, Object> map) {
	    if (map == null || map.isEmpty()) {
	        this.innerMap = Map.of();
	    } else {
	        this.innerMap = map;
	    }
	}

	@Override
	public Optional<String> getLocalized(LocalizedProperty prop, Locale locale) {

		final String seek = prop.name().toLowerCase() + "." + locale.toString();

		Optional<String> optional = getLocalized(seek);

		if (optional.isPresent()) {
			return optional;
		}

		// if 'caption.en_US' not match, look for 'caption.en'.
		final String language = prop.name().toLowerCase() + "." + locale.getLanguage();
		if (!language.equals(seek)) {
			optional = getLocalized(language);
			if (optional.isPresent()) {
				return optional;
			}
		}
		// then the language in another region, as Analysis Services picks a translation (fr-CA finds fr-FR); of
		// several the first by key, so that the pick does not depend on the order of the map
		final String region = language + "_";
		return innerMap.keySet().stream().filter(key -> key.startsWith(region)).sorted().findFirst()
				.flatMap(this::getLocalized);
	}

	/**
	 * The entry under exactly this key. A prefix match let the order of the map decide between the regions of a
	 * language; the regions are tried in the order of their keys instead.
	 */
	private Optional<String> getLocalized(String seek) {
		return Optional.ofNullable(innerMap.get(seek)).map(Object::toString);
	}

	public static MetaData empty() {
		return empty;
	}

	@Override
	public Object get(String key) {
		return innerMap.get(key);
	}

	@Override
	public Integer size() {
		return innerMap.size();
	}

}