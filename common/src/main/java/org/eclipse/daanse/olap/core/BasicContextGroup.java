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
package org.eclipse.daanse.olap.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.stream.Collectors;

import org.eclipse.daanse.olap.api.Context;
import org.eclipse.daanse.olap.api.ContextGroup;
import org.eclipse.daanse.olap.core.api.Constants;
import org.osgi.namespace.unresolvable.UnresolvableNamespace;
import org.osgi.service.component.annotations.Activate;
import org.osgi.service.component.annotations.Component;
import org.osgi.service.component.annotations.Reference;
import org.osgi.service.component.annotations.ReferenceCardinality;
import org.osgi.service.component.annotations.ReferencePolicy;
import org.osgi.service.component.annotations.ServiceScope;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import aQute.bnd.metatype.annotations.Designate;

@Designate(ocd = BasicContextGroupConfig.class, factory = true)
@Component(service = ContextGroup.class, scope = ServiceScope.SINGLETON, configurationPid = Constants.BASIC_CONTEXT_GROUP_PID)
public class BasicContextGroup implements ContextGroup {

	private static final Logger LOGGER = LoggerFactory.getLogger(BasicContextGroup.class);



	private List<Context<?>> contexts = new CopyOnWriteArrayList<>();
	private List<Context<?>> contextsValid = List.of();
	private List<Context<?>> contextsFailing = List.of();

	private BasicContextGroupConfig config;

	@Activate
	public void activate(BasicContextGroupConfig config, Map<String, Object> configuration) throws Exception {
		this.config = config;
	}

//	
	@Reference(name = Constants.BASIC_CONTEXT_GROUP_REF_NAME_CONTEXTS,cardinality = ReferenceCardinality.MULTIPLE, target = UnresolvableNamespace.UNRESOLVABLE_FILTER, policy = ReferencePolicy.DYNAMIC)
	// bind, unbind and the recount are one step: two binds at once each recounted from their own view of the
	// list, and the later writer could publish a list without the other's context
	public synchronized void bindContext(Context context) {
		contexts.add(context);
		createUniqueCheckedLists();

	}

	public synchronized void unbindContext(Context context) {
		contexts.remove(context);
		createUniqueCheckedLists();

	}

	/**
	 * Sorts the bound contexts into valid and failing ones. A context whose name
	 * cannot be read fails alone: it once made every later rebuild throw, which
	 * froze the valid list and hid every catalog bound after it.
	 */
	private void createUniqueCheckedLists() {
		// TODO: NICE: Quality check! (description) NONE;INFO;WARN;IGNORE,UNIQUE
		Map<Context<?>, String> names = new LinkedHashMap<>();
		List<Context<?>> tmpFailing = new ArrayList<>();
		for (Context<?> context : contexts) {
			try {
				String name = context.getName();
				if (name == null) {
					LOGGER.warn("A context has no name and is not served: {}", context);
					tmpFailing.add(context);
				} else {
					names.put(context, name);
				}
			} catch (RuntimeException e) {
				LOGGER.warn("The name of a context cannot be read, so it is not served: {}", context, e);
				tmpFailing.add(context);
			}
		}

		Set<String> duplicates = names.values().stream()
				.collect(Collectors.groupingBy(name -> name, Collectors.counting())).entrySet().stream()
				.filter(m -> m.getValue() > 1).map(Map.Entry::getKey).collect(Collectors.toSet());

		List<Context<?>> tmpValid = new ArrayList<>();
		names.forEach((context, name) -> {
			if (duplicates.contains(name)) {
				tmpFailing.add(context);
			} else {
				tmpValid.add(context);
			}
		});
		contextsValid = List.copyOf(tmpValid);
		contextsFailing = tmpFailing;
	}

	public List<Context<?>> getValidContexts() {
		return contextsValid;
	}

}
