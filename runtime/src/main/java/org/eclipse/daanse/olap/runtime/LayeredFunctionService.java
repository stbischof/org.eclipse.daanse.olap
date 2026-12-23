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

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;

import org.eclipse.daanse.olap.api.function.FunctionMetaData;
import org.eclipse.daanse.olap.api.function.FunctionResolver;
import org.eclipse.daanse.olap.api.function.FunctionService;
import org.eclipse.daanse.mdx.model.api.expression.operation.OperationAtom;
import org.eclipse.daanse.olap.fun.FunctionAtomCompareKey;

/**
 * The functions of one catalog on top of the functions everybody shares. What is added here stays
 * here: the service below is somebody else's and is never changed.
 */
public class LayeredFunctionService implements FunctionService {

    private final FunctionService base;
    private final List<FunctionResolver> own = new CopyOnWriteArrayList<>();

    public LayeredFunctionService(FunctionService base) {
        this.base = base;
    }

    @Override
    public void addResolver(FunctionResolver resolver) {
        own.add(resolver);
    }

    @Override
    public void removeResolver(FunctionResolver resolver) {
        own.remove(resolver);
    }

    @Override
    public Set<String> getPropertyWords() {
        return base.getPropertyWords();
    }

    @Override
    public List<FunctionMetaData> getFunctionMetaDatas() {
        List<FunctionMetaData> all = new ArrayList<>(base.getFunctionMetaDatas());
        own.forEach(r -> all.addAll(r.getRepresentativeFunctionMetaDatas()));
        return all;
    }

    @Override
    public boolean isReservedWord(String word) {
        return base.isReservedWord(word);
    }

    @Override
    public List<FunctionResolver> getResolvers() {
        List<FunctionResolver> all = new ArrayList<>(own);
        all.addAll(base.getResolvers());
        return all;
    }

    @Override
    public List<FunctionResolver> getResolvers(OperationAtom operationAtom) {
        Set<FunctionResolver> found = new LinkedHashSet<>();
        for (FunctionResolver resolver : own) {
            if (new FunctionAtomCompareKey(resolver.getFunctionAtom()).equals(new FunctionAtomCompareKey(operationAtom))) {
                found.add(resolver);
            }
        }
        for (FunctionResolver shared : base.getResolvers(operationAtom)) {
            if (!shadowed(shared, found)) {
                found.add(shared);
            }
        }
        return new ArrayList<>(found);
    }

    /**
     * Whether the catalog's own resolvers offer every signature a shared one of the same name offers: the catalog's
     * function then stands in for it, as a catalog's Abs of one number does for the built-in Abs, where
     * both matched alike and the call was ambiguous. A built-in with signatures of its own keeps them.
     */
    private static boolean shadowed(FunctionResolver shared, Set<FunctionResolver> own) {
        List<FunctionMetaData> offered = shared.getRepresentativeFunctionMetaDatas();
        if (offered == null || offered.isEmpty() || own.isEmpty()) {
            return false;
        }
        for (FunctionMetaData signature : offered) {
            boolean covered = false;
            for (FunctionResolver mine : own) {
                List<FunctionMetaData> its = mine.getRepresentativeFunctionMetaDatas();
                if (its != null && its.stream().anyMatch(
                        other -> Arrays.equals(other.parameterDataTypes(), signature.parameterDataTypes()))) {
                    covered = true;
                    break;
                }
            }
            if (!covered) {
                return false;
            }
        }
        return true;
    }
}
