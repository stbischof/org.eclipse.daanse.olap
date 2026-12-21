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

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;

import org.eclipse.daanse.olap.api.calc.ResultStyle;
import org.eclipse.daanse.olap.api.calc.tuple.TupleCursor;
import org.eclipse.daanse.olap.api.calc.tuple.TupleIterable;
import org.eclipse.daanse.olap.api.calc.tuple.TupleIterator;
import org.eclipse.daanse.olap.api.calc.tuple.TupleList;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.evaluator.NativeEvaluator;
import org.eclipse.daanse.olap.calc.base.type.tuplebase.ArrayTupleList;
import org.eclipse.daanse.olap.calc.base.type.tuplebase.UnaryTupleList;

/**
 * A stand-in for the evaluator a provider hands back through its native seam: it answers a set that was named
 * beforehand instead of computing one, as in
 * {@code FakeNativeEvaluator.returning(world, "[Store].[Store].[DE].[Berlin]")}.
 *
 * <p>It writes down every style it was asked for, so a test can tell what the calling function wanted. A seam
 * that hands back a set which is no list, {@link #asAnIterableOnly()}, is how a provider answers that streams
 * its rows.
 */
public final class FakeNativeEvaluator implements NativeEvaluator {

    private final TupleList tuples;
    private final boolean iterableOnly;
    private final boolean declines;
    private final List<ResultStyle> askedFor = new CopyOnWriteArrayList<>();

    private FakeNativeEvaluator(TupleList tuples, boolean iterableOnly, boolean declines) {
        this.tuples = Objects.requireNonNull(tuples, "tuples");
        this.iterableOnly = iterableOnly;
        this.declines = declines;
    }

    /** An evaluator that answers exactly these tuples. */
    public static FakeNativeEvaluator returning(TupleList tuples) {
        return new FakeNativeEvaluator(tuples, false, false);
    }

    /**
     * An evaluator that declines when asked: it answers {@code null}, as a source does that finds only while building
     * its query that it cannot express the read. The calling function then computes the set itself.
     */
    public static FakeNativeEvaluator declining() {
        return new FakeNativeEvaluator(new UnaryTupleList(List.of()), false, true);
    }

    /** An evaluator that answers these members of one hierarchy, each as a tuple of its own. */
    public static FakeNativeEvaluator returning(World world, String... memberUniqueNames) {
        List<Member> members = new ArrayList<>();
        for (String name : memberUniqueNames) {
            members.add(world.member(name));
        }
        return returning(new UnaryTupleList(members));
    }

    /** An evaluator that answers nothing, the way a provider answers a set without rows. */
    public static FakeNativeEvaluator returningNothing(int arity) {
        return returning(arity == 1 ? new UnaryTupleList(List.of()) : new ArrayTupleList(arity));
    }

    /** The same answer, but as a set that can only be walked, not indexed. */
    public FakeNativeEvaluator asAnIterableOnly() {
        return new FakeNativeEvaluator(tuples, true, declines);
    }

    /** The tuples this evaluator answers, as unique names, one line per tuple. */
    public List<String> tupleNames() {
        return tuples.stream().map(tuple -> tuple.stream().map(Member::getUniqueName).toList().toString()).toList();
    }

    /** The styles the calling functions asked for, in the order they asked. */
    public List<ResultStyle> askedFor() {
        return List.copyOf(askedFor);
    }

    /** How often a function let this evaluator compute the set. */
    public int executions() {
        return askedFor.size();
    }

    @Override
    public Object execute(ResultStyle resultStyle) {
        askedFor.add(resultStyle);
        if (declines) {
            return null;
        }
        if (iterableOnly) {
            return new IterableOnly(tuples);
        }
        return tuples;
    }

    @Override
    public String toString() {
        return "native answer " + tupleNames();
    }

    /** A set that only hands out an iterator, so a caller that wants a list has to build one. */
    private record IterableOnly(TupleList tuples) implements TupleIterable {

        @Override
        public TupleCursor tupleCursor() {
            return tuples.tupleCursor();
        }

        @Override
        public TupleIterator tupleIterator() {
            return tuples.tupleIterator();
        }

        @Override
        public int getArity() {
            return tuples.getArity();
        }

        @Override
        public Iterable<Member> slice(int column) {
            return tuples.slice(column);
        }

        @Override
        public Iterator<List<Member>> iterator() {
            return tuples.iterator();
        }
    }
}
