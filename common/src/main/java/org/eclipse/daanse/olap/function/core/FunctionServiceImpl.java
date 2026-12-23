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
package org.eclipse.daanse.olap.function.core;

import static java.util.Collections.synchronizedList;
import static java.util.Collections.synchronizedSet;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import org.eclipse.daanse.mdx.model.api.expression.operation.OperationAtom;
import org.eclipse.daanse.mdx.model.api.expression.operation.PlainPropertyOperationAtom;
import org.eclipse.daanse.olap.api.function.FunctionMetaData;
import org.eclipse.daanse.olap.api.function.FunctionResolver;
import org.eclipse.daanse.olap.api.function.FunctionService;
import org.eclipse.daanse.olap.fun.FunctionAtomCompareKey;
import org.osgi.service.component.annotations.Activate;
import org.osgi.service.component.annotations.Component;
import org.osgi.service.component.annotations.Deactivate;
import org.osgi.service.component.annotations.Reference;
import org.osgi.service.component.annotations.ReferenceCardinality;
import org.osgi.service.component.annotations.ReferencePolicy;
import org.osgi.service.component.annotations.ReferencePolicyOption;
import org.osgi.service.component.annotations.ServiceScope;

@Component(service = FunctionService.class, scope = ServiceScope.SINGLETON)
public class FunctionServiceImpl implements FunctionService {

	private final List<FunctionResolver> resolvers = synchronizedList(new ArrayList<>());
	private Map<FunctionAtomCompareKey, List<FunctionResolver>> mapNameToResolvers = new HashMap<>();

	private List<FunctionMetaData> representativeFunctionMetaDatas = synchronizedList(new ArrayList<>());
	private List<String> reservedWords = synchronizedList(new ArrayList<>());
	private Set<String> propertyWords = synchronizedSet(new HashSet<>());

	public FunctionServiceImpl() {
		this(Map.of());
	}

	@Activate
	public FunctionServiceImpl(Map<String, Object> configuration) {

	}

	@Deactivate
	public void deactivate() {
	}

	@Override
	@Reference(service = FunctionResolver.class, cardinality = ReferenceCardinality.MULTIPLE, policy = ReferencePolicy.DYNAMIC, policyOption = ReferencePolicyOption.GREEDY)
	public void addResolver(FunctionResolver resolver) {

		addResolvers(List.of(resolver));
	}

	// serialized: two concurrent changes each rebuilt the maps from their own snapshot of the list, and the
	// last writer published a stale one, so a registration changed meanwhile was lost
	public synchronized void addResolvers(List<FunctionResolver> resolvers) {
		this.resolvers.addAll(resolvers);
		reInitialize();
	}

	@Override
	public synchronized void removeResolver(FunctionResolver resolver) {
		this.resolvers.remove(resolver);
		reInitialize();
	}

	private void reInitialize() {

		final List<FunctionMetaData> newRepresentativeFunctionMetaDatas = synchronizedList(new ArrayList<>());
		final Set<String> newPropertyWords = synchronizedSet(new HashSet<>());
		final List<String> newReservedWords = synchronizedList(new ArrayList<>());
		final Map<FunctionAtomCompareKey, List<FunctionResolver>> newMapNameToResolvers = new ConcurrentHashMap<>();

		List<FunctionResolver> copy = List.copyOf(resolvers);
		copy.stream().parallel().forEach(resolver -> {

			newRepresentativeFunctionMetaDatas.addAll(resolver.getRepresentativeFunctionMetaDatas());

			OperationAtom functionAtom = resolver.getFunctionAtom();

			if (functionAtom instanceof PlainPropertyOperationAtom) {
				newPropertyWords.add(functionAtom.name().toUpperCase());
			}

			final List<String> reservedWordsInner = resolver.getReservedWords();
			for (String reservedWord : reservedWordsInner) {
				newReservedWords.add(reservedWord.toUpperCase());
			}

			FunctionAtomCompareKey key = new FunctionAtomCompareKey(resolver.getFunctionAtom());

			List<FunctionResolver> resolversToAdd = newMapNameToResolvers.computeIfAbsent(key, k -> Collections.synchronizedList(new ArrayList<>()));
			resolversToAdd.add(resolver);

		});

		representativeFunctionMetaDatas = newRepresentativeFunctionMetaDatas;
		propertyWords = newPropertyWords;
		reservedWords = newReservedWords;
		mapNameToResolvers = newMapNameToResolvers;
	}


	@Override
	public boolean isReservedWord(String word) {
		if (word == null) {
			return false;
		}
		return reservedWords.contains(word.toUpperCase());
	}

//	@Override
//	public boolean isProperty(String name) {
//		if (name == null) {
//			return false;
//		}
//		return propertyWords.contains(name.toUpperCase());
//	}

    @Override
    public Set<String> getPropertyWords() {
        return propertyWords;
    }

    @Override
	public List<FunctionResolver> getResolvers() {

		return List.copyOf(resolvers);
	}

	@Override
	public List<FunctionResolver> getResolvers(OperationAtom operationAtom) {

		FunctionAtomCompareKey key = new FunctionAtomCompareKey(operationAtom);
		List<FunctionResolver> matchingResolvers = mapNameToResolvers.get(key);
		if (matchingResolvers == null) {
			matchingResolvers = List.of();
		}
		return matchingResolvers;
	}

	@Override
	public List<FunctionMetaData> getFunctionMetaDatas() {
		return representativeFunctionMetaDatas;
	}

	
}
