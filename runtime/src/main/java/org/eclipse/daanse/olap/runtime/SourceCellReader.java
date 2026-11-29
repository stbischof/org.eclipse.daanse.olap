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
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.eclipse.daanse.olap.api.DataTypeJdbc;
import org.eclipse.daanse.olap.api.aggregator.Aggregator;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.evaluator.Evaluator;
import org.eclipse.daanse.olap.api.result.CellReader;
import org.eclipse.daanse.olap.api.result.CellValue;
import org.eclipse.daanse.olap.api.result.NotLoaded;
import org.eclipse.daanse.olap.api.result.NullValue;
import org.eclipse.daanse.olap.api.result.ObjectValue;
import org.eclipse.daanse.olap.common.StandardProperty;
import org.eclipse.daanse.olap.metadata.model.CubeDef;
import org.eclipse.daanse.olap.metadata.model.DimensionDef;
import org.eclipse.daanse.olap.metadata.model.DimensionUsageDef;
import org.eclipse.daanse.olap.metadata.model.MeasureUsageDef;
import org.eclipse.daanse.olap.metadata.model.PhysicalCubeDef;
import org.eclipse.daanse.olap.metadata.model.VirtualCubeDef;
import org.eclipse.daanse.olap.provider.api.spi.CellFilter;
import org.eclipse.daanse.olap.provider.api.spi.CellQuery;
import org.eclipse.daanse.olap.provider.api.spi.CellSource;
import org.eclipse.daanse.olap.provider.api.spi.CubeRef;
import org.eclipse.daanse.olap.provider.api.spi.HierarchyRef;
import org.eclipse.daanse.olap.provider.api.spi.LevelRef;
import org.eclipse.daanse.olap.provider.api.spi.MeasureRef;
import org.eclipse.daanse.olap.provider.api.spi.MemberRef;
import org.eclipse.daanse.olap.provider.api.spi.ProviderCapabilities;
import org.eclipse.daanse.olap.provider.api.spi.QueryContext;

/**
 * Answers the engine's cell by cell questions from a {@link CellSource} that is asked block by
 * block.
 *
 * <p>A cell that is not known yet is answered with {@link NotLoaded} and written down. When the
 * engine has asked for all it needs, {@link #loadPending()} fetches what was written down: one
 * call to the source for every combination of levels, with the members asked for as the filter.
 * Then the engine evaluates again and finds its cells. A cell the source did not deliver is
 * empty.
 *
 * <p>One reader serves one execution; what it has read does not outlive the query.
 */
public class SourceCellReader implements CellReader {

    /** A stored measure and one member per hierarchy of the cube, the measures left out. */
    private record CellKey(RuntimeMeasure measure, List<RuntimeMember> coordinate) {
    }

    /**
     * A cell whose context names whole lists of members instead of one: the measure is worked out
     * over the facts of every member in the list at once, which is the only right answer for a
     * measure that does not add up, such as a distinct count.
     */
    private record AggregateKey(RuntimeMeasure measure, List<RuntimeMember> coordinate,
            List<List<List<RuntimeMember>>> lists) {
    }

    private static final Object EMPTY = new Object();

    private final RuntimeCube cube;
    private final CellSource source;
    private final QueryContext queryContext;
    private final KnownCells known;
    /** How many cells a pass books before they are loaded; 0 for no bound. */
    private int batchSize;
    private final Map<CellKey, Object> cells = new HashMap<>();
    private final Set<CellKey> pending = new LinkedHashSet<>();
    private final Map<AggregateKey, Object> aggregates = new HashMap<>();
    private final Set<AggregateKey> pendingAggregates = new LinkedHashSet<>();
    private final RuntimeCellCache shared;
    private ProviderCapabilities capabilities = ProviderCapabilities.DEFAULT;
    private int missCount;
    private int hitCount;
    private int rolledUp;
    private boolean dirty;

    public SourceCellReader(RuntimeCube cube, CellSource source, QueryContext queryContext) {
        this(cube, source, queryContext, null);
    }

    /**
     * @param shared the cells earlier queries of the context fetched, or {@code null} when nothing is
     *               kept beyond the query
     */
    public SourceCellReader(RuntimeCube cube, CellSource source, QueryContext queryContext,
            RuntimeCellCache shared) {
        this.cube = cube;
        this.source = source;
        this.queryContext = queryContext;
        this.shared = shared;
        // a source that can tell cells at once is asked before a cell is booked
        this.known = source instanceof KnownCells cells ? cells : null;
    }

    @Override
    public CellValue get(Evaluator evaluator) {
        return read(evaluator, true);
    }

    /**
     * The settled view of this reader: what it knows, and empty for every cell it does not -- nothing is
     * booked and the reader does not turn dirty. A named set is evaluated against it for the last time, after
     * every load, so that its final evaluation cannot start another round of loading.
     */
    CellReader settled() {
        return new CellReader() {
            @Override
            public CellValue get(Evaluator evaluator) {
                CellValue value = read(evaluator, false);
                return value == NotLoaded.INSTANCE ? NullValue.INSTANCE : value;
            }

            @Override
            public int getMissCount() {
                return 0;
            }

            @Override
            public boolean isDirty() {
                return false;
            }
        };
    }

    /** A read; {@code book} says whether a cell that is not known is booked for the next load. */
    private CellValue read(Evaluator evaluator, boolean book) {
        Member[] members = evaluator.getMembers();
        if (!(members[0] instanceof RuntimeMeasure measure) || measure.isCalculated()) {
            return NullValue.INSTANCE; // the engine expands calculated members before it reads a cell
        }
        List<RuntimeMember> coordinate = new ArrayList<>(members.length - 1);
        for (int i = 1; i < members.length; i++) {
            if (!(members[i] instanceof RuntimeMember member) || member.isNull()) {
                return NullValue.INSTANCE;
            }
            coordinate.add(member);
        }
        List<List<List<RuntimeMember>>> lists = aggregationLists(evaluator, known instanceof LoadsCells);
        if (lists != null) {
            return aggregated(new AggregateKey(measure, coordinate, lists), book);
        }
        CellKey key = new CellKey(measure, coordinate);
        Object value = cells.get(key);
        if (value == null && shared != null) {
            Object known = shared.get(cube, measure, coordinate);
            if (known != null) {
                value = known == RuntimeCellCache.EMPTY ? EMPTY : known;
                cells.put(key, value);
            }
        }
        if (value == null && known != null) {
            value = knownBy(known.known(cube, measure, coordinate, null));
            if (value != null) {
                cells.put(key, value);
            }
        }
        if (value == null) {
            value = rollUp(key);
        }
        if (value == null) {
            if (book) {
                if (pending.add(key)) {
                    missCount++;
                    quantum();
                }
                dirty = true;
            }
            return NotLoaded.INSTANCE;
        }
        if (book) {
            hitCount++;
        }
        return value == EMPTY ? NullValue.INSTANCE
                : value instanceof Throwable error ? new org.eclipse.daanse.olap.api.result.ErrorValue(error)
                : new ObjectValue(value);
    }

    /**
     * The member lists the context aggregates over, or nothing when there are none or one of them
     * holds a member this reader cannot name to its source, such as a member a role limits.
     */
    private static List<List<List<RuntimeMember>>> aggregationLists(Evaluator evaluator, boolean takesLimited) {
        if (!(evaluator instanceof org.eclipse.daanse.olap.evaluator.EvaluatorImpl impl)
                || impl.getAggregationLists() == null || impl.getAggregationLists().isEmpty()) {
            return null;
        }
        List<List<List<RuntimeMember>>> lists = new ArrayList<>();
        for (List<List<Member>> list : impl.getAggregationLists()) {
            List<List<RuntimeMember>> tuples = new ArrayList<>();
            for (List<Member> tuple : list) {
                List<List<Member>> expanded = expandAggregateMembers(tuple, evaluator, 0);
                if (expanded == null) {
                    return null;
                }
                for (List<Member> plain : expanded) {
                    List<RuntimeMember> members = new ArrayList<>(plain.size());
                    for (Member member : plain) {
                        // a member a role limits cannot be named to a source by reference; a source that loads the
                        // members themselves (LoadsCells) reads it by its key
                        if (member instanceof RuntimeLimitedMember && !takesLimited
                                || !(member instanceof RuntimeMember stored) || stored.isCalculated()) {
                            return null;
                        }
                        members.add(stored);
                    }
                    tuples.add(List.copyOf(members));
                }
            }
            lists.add(List.copyOf(tuples));
        }
        return List.copyOf(lists);
    }

    /**
     * The tuple with every Aggregate member in it replaced by the tuples of its set, as many tuples as the
     * set has: a slicer set may hold an Aggregate member beside ordinary ones, and the facts it covers are
     * those of its set's members. {@code null} when a member can be neither read nor expanded, or the
     * expansion nests too deep.
     */
    private static List<List<Member>> expandAggregateMembers(List<Member> tuple, Evaluator evaluator, int depth) {
        for (int i = 0; i < tuple.size(); i++) {
            Member member = tuple.get(i);
            if (!member.isCalculated() || member.isMeasure()) {
                continue;
            }
            if (depth > 8 || !(member.getExpression() instanceof org.eclipse.daanse.olap.api.query.component.ResolvedFunCall call)
                    || !"Aggregate".equalsIgnoreCase(call.getFunDef().getFunctionMetaData().operationAtom().name())
                    || call.getArgCount() < 1) {
                return null;
            }
            List<List<Member>> result = new ArrayList<>();
            for (List<Member> covered : evaluator.getSetEvaluator(call.getArg(0), true).evaluateTupleIterable()) {
                List<Member> replaced = new ArrayList<>(tuple.size() - 1 + covered.size());
                replaced.addAll(tuple.subList(0, i));
                replaced.addAll(covered);
                replaced.addAll(tuple.subList(i + 1, tuple.size()));
                List<List<Member>> further = expandAggregateMembers(replaced, evaluator, depth + 1);
                if (further == null) {
                    return null;
                }
                result.addAll(further);
            }
            return result;
        }
        return List.of(tuple);
    }

    /** The cell over the member lists of the context, fetched in its own pass like any other. */
    private CellValue aggregated(AggregateKey key, boolean book) {
        Object value = aggregates.get(key);
        if (value == null && known != null) {
            value = knownBy(known.known(cube, key.measure(), key.coordinate(), key.lists()));
            if (value != null) {
                aggregates.put(key, value);
            }
        }
        if (value == null) {
            if (book) {
                if (pendingAggregates.add(key)) {
                    missCount++;
                    quantum();
                }
                dirty = true;
            }
            return NotLoaded.INSTANCE;
        }
        if (book) {
            hitCount++;
        }
        return value == EMPTY ? NullValue.INSTANCE
                : value instanceof Throwable error ? new org.eclipse.daanse.olap.api.result.ErrorValue(error)
                : new ObjectValue(value);
    }

    /**
     * Bounds how many cells a pass books before they are loaded ({@code cellBatchSize}); 0 or less for no bound.
     */
    public void batchSize(int value) {
        this.batchSize = Math.max(value, 0);
    }

    /**
     * Ends the pass when it has booked as many cells as one round loads: the result loads them and starts the
     * pass again. Not an error.
     */
    private void quantum() {
        if (batchSize > 0 && (pending.size() + pendingAggregates.size()) % batchSize == 0) {
            dirty = true;
            throw org.eclipse.daanse.olap.api.exception.CellRequestQuantumExceededException.INSTANCE;
        }
    }

    /** What a source that knows cells said, in this reader's terms. */
    private static Object knownBy(Object answer) {
        return answer == KnownCells.EMPTY ? EMPTY : answer;
    }

    /** What the source says it can do: which levels add up from their children. */
    public void capabilities(ProviderCapabilities value) {
        this.capabilities = value;
    }

    /** How many cells were worked out from cells already known instead of being fetched. */
    int rolledUpCount() {
        return rolledUp;
    }

    /**
     * The cell from the cells of the children of one of its members, when all of them are known, the
     * measure rolls up from values (a sum does, an average and a distinct count never do) and the
     * source says that the level adds up. The source owns the aggregation; this only saves a fetch.
     */
    private Object rollUp(CellKey key) {
        Aggregator aggregator = (Aggregator) key.measure().getPropertyValue(StandardProperty.AGGREGATION_TYPE.getName());
        if (aggregator == null || aggregator.isDistinct() || aggregator.getRollup() == null
                || !aggregator.getRollup().supportsFastAggregates(DataTypeJdbc.NUMERIC)) {
            return null;
        }
        for (int i = 0; i < key.coordinate().size(); i++) {
            RuntimeMember member = key.coordinate().get(i);
            if (!member.childrenLoaded() || member.isCalculated()) {
                continue;
            }
            // a hierarchy the measure's own cube does not have is no roll-up path: below its All member each
            // child cell is empty (or, ignoring unrelated dimensions, the whole value again), so summing the
            // children made the total of a virtual cube's measure empty once a foreign level was loaded
            if (member.getHierarchy() instanceof RuntimeHierarchy foreign && foreign.loader() != null
                    && inOrigin(foreign, origin(key.measure())) == null) {
                continue;
            }
            List<RuntimeMember> children = member.ownChildren();
            if (children.isEmpty() || !(member.getHierarchy() instanceof RuntimeHierarchy h) || h.loader() == null
                    || !capabilities.rollupSafe(h.loader().ref((RuntimeLevel) children.get(0).getLevel()))) {
                continue;
            }
            List<Object> values = new ArrayList<>(children.size());
            List<Object> asDelivered = new ArrayList<>(children.size());
            boolean allKnown = true;
            for (RuntimeMember child : children) {
                List<RuntimeMember> coordinate = new ArrayList<>(key.coordinate());
                coordinate.set(i, child);
                Object value = cells.get(new CellKey(key.measure(), coordinate));
                if (value == null && shared != null) {
                    Object known = shared.get(cube, key.measure(), coordinate);
                    value = known == RuntimeCellCache.EMPTY ? EMPTY : known;
                }
                if (value == null) {
                    allKnown = false;
                    break;
                }
                if (value != EMPTY) {
                    if (!(value instanceof Number number)) {
                        // a cell of text is no number to roll up: the parent is asked of the source, which
                        // aggregates it as the measure says
                        return null;
                    }
                    values.add(number.doubleValue());
                    asDelivered.add(value);
                }
            }
            if (allKnown) {
                Object rolled = values.isEmpty() ? EMPTY : aggregator.getRollup().aggregate(values, DataTypeJdbc.NUMERIC);
                rolled = asTheSourceGaveIt(aggregator, rolled, asDelivered);
                cells.put(key, rolled);
                rolledUp++;
                return rolled;
            }
        }
        return null;
    }

    @Override
    public int getMissCount() {
        return missCount;
    }

    /** How many asks this reader answered with a value it already knew, rolled up or fetched earlier. */
    int hitCount() {
        return hitCount;
    }

    @Override
    public boolean isDirty() {
        return dirty;
    }

    void markDirty() {
        dirty = true;
    }

    int pendingCount() {
        return pending.size();
    }

    /**
     * Fetches the cells asked for since the last call. A cell the source answered and did not
     * deliver is empty; a cell of a fetch that gave up because the query was cancelled or ran out of
     * time was never answered, so it stays unknown and nothing of it reaches the cells kept across
     * queries. The query after a cancelled one reads its values anew.
     *
     * @return whether anything was fetched, that is, whether the engine has to evaluate again
     */
    public boolean loadPending() {
        // Dirty with nothing booked is a pass that read a cell an evaluation in between loaded (a named set, a
        // parameter in a format string: ResultImpl.evaluateExp loads and marks the reader dirty again). The pass has to
        // run once more, or the cell it booked stays unknown.
        boolean evaluateAgain = dirty;
        dirty = false;
        if (pending.isEmpty() && pendingAggregates.isEmpty()) {
            return evaluateAgain;
        }
        if (known instanceof LoadsCells family) {
            loadThrough(family);
            return true;
        }
        // Aggregated cells of one measure group whose members sit on the same levels under the same member lists
        // make one block, as plain cells do: the lists narrow the facts, the levels group them. A compound slicer
        // is part of the segment a relational source loads; one fetch per cell made a slicer over a level as many
        // fetches as the level has members.
        Map<List<Object>, List<AggregateKey>> aggregateBlocks = new LinkedHashMap<>();
        for (AggregateKey key : pendingAggregates) {
            Origin from = origin(key.measure());
            List<Object> signature = new ArrayList<>(key.coordinate().size() + 2);
            signature.add(new FetchFrom(from.cube(), from.group()));
            signature.add(key.lists());
            for (RuntimeMember member : key.coordinate()) {
                signature.add(member.isAll() ? null
                        : member instanceof RuntimeDataMember data ? List.of("data", data.owner().getLevel())
                                : member.getLevel());
            }
            aggregateBlocks.computeIfAbsent(signature, s -> new ArrayList<>()).add(key);
        }
        for (List<AggregateKey> block : aggregateBlocks.values()) {
            if (queryContext.isCancelled()) {
                break;
            }
            fetchAggregates(block);
            block.forEach(key -> aggregates.putIfAbsent(key, EMPTY));
        }
        pendingAggregates.clear();
        if (pending.isEmpty()) {
            return true;
        }
        // cells whose members sit on the same levels make one block
        Map<List<Object>, List<CellKey>> blocks = new LinkedHashMap<>();
        for (CellKey key : pending) {
            List<Object> levels = new ArrayList<>(key.coordinate().size());
            for (RuntimeMember member : key.coordinate()) {
                // a data member reads its parent's own facts: a block of its own, grouped on the parent's level
                levels.add(member.isAll() ? null
                        : member instanceof RuntimeDataMember data ? List.of("data", data.owner().getLevel())
                                : member.getLevel());
            }
            blocks.computeIfAbsent(levels, l -> new ArrayList<>()).add(key);
        }
        // Taken before the reading begins: anything forgotten while it runs moves it, and what was read
        // then belongs to a world that no longer stands.
        long since = shared == null ? 0 : shared.generation();
        List<CellKey> answered = new ArrayList<>(pending.size());
        for (List<CellKey> block : blocks.values()) {
            fetch(block);
            if (queryContext.isCancelled()) {
                break;
            }
            answered.addAll(block);
        }
        for (CellKey key : answered) {
            cells.putIfAbsent(key, EMPTY);
            if (shared != null) {
                Object value = cells.get(key);
                shared.put(cube, key.measure(), key.coordinate(),
                        value == EMPTY ? RuntimeCellCache.EMPTY : value, since);
            }
        }
        pending.clear();
        return true;
    }

    /** Hands every booked cell to a source that loads by itself, then reads them back as it tells them. */
    private void loadThrough(LoadsCells family) {
        List<LoadsCells.CellAsk> asks = new ArrayList<>(pending.size() + pendingAggregates.size());
        for (CellKey key : pending) {
            asks.add(new LoadsCells.CellAsk(key.measure(), key.coordinate(), null));
        }
        for (AggregateKey key : pendingAggregates) {
            asks.add(new LoadsCells.CellAsk(key.measure(), key.coordinate(), key.lists()));
        }
        family.load(asks, queryContext);
        if (!queryContext.isCancelled()) {
            // A cell the source still does not tell stays unknown: the next pass books it again. A relational source
            // may answer a load by a rollup whose segments are gone by then, and loads the cell on the next round; the
            // result's depth bound ends a cell that never loads.
            for (CellKey key : pending) {
                Object value = knownBy(family.known(cube, key.measure(), key.coordinate(), null));
                if (value != null) {
                    cells.put(key, value);
                }
            }
            for (AggregateKey key : pendingAggregates) {
                Object value = knownBy(family.known(cube, key.measure(), key.coordinate(), key.lists()));
                if (value != null) {
                    aggregates.put(key, value);
                }
            }
        }
        pending.clear();
        pendingAggregates.clear();
    }

    /**
     * Asks the source for the cells of one block over the member lists of the context: grouped by the levels the
     * block's members sit on, filtered to those members and to the facts of every member the lists name. The
     * source aggregates, so a measure that does not add up is right by construction.
     */
    private void fetchAggregates(List<AggregateKey> block) {
        AggregateKey first = block.get(0);
        Origin origin = origin(first.measure());
        String originCube = origin.cube() == null ? cube.getName() : origin.cube().name();
        // the lists are the same for the whole block
        List<CellFilter> parts = new ArrayList<>();
        for (List<List<RuntimeMember>> list : first.lists()) {
            List<List<MemberRef>> tuples = new ArrayList<>();
            for (List<RuntimeMember> tuple : list) {
                List<MemberRef> refs = new ArrayList<>(tuple.size());
                boolean asks = true;
                for (RuntimeMember member : tuple) {
                    HierarchyRef ref = inOrigin((RuntimeHierarchy) member.getHierarchy(), origin);
                    if (ref == null) {
                        // A hierarchy the origin cube does not have, judged as for a single member: at the
                        // member the hierarchy stands at, or where unrelated dimensions stay, it asks for
                        // nothing and the rest of the tuple still counts; anywhere else the tuple is empty.
                        if (origin.ignoreUnrelatedDimensions()
                                || atDefault(member)) {
                            continue;
                        }
                        asks = false;
                        break;
                    }
                    refs.add(ref(member, ref));
                }
                // A tuple that asks for nothing leaves the measure whole, and two of them leave it whole
                // once: the same total twice over is still the total.
                if (asks && !tuples.contains(List.copyOf(refs))) {
                    tuples.add(List.copyOf(refs));
                }
            }
            if (tuples.isEmpty()) {
                return; // every tuple lay off this measure: the cells are empty
            }
            if (tuples.size() == 1 && tuples.get(0).isEmpty()) {
                continue; // nothing to narrow by, so the measure stands as it is
            }
            parts.add(new CellFilter.AnyTuple(List.copyOf(tuples)));
        }

        // the positions that become a grouped level of the fetch, with the hierarchy of the origin cube
        List<RuntimeMember> at = first.coordinate();
        List<Integer> grouped = new ArrayList<>();
        List<HierarchyRef> hierarchies = new ArrayList<>();
        List<Integer> unrelated = new ArrayList<>();
        for (int i = 0; i < at.size(); i++) {
            if (at.get(i).isAll()) {
                continue;
            }
            HierarchyRef ref = inOrigin((RuntimeHierarchy) at.get(i).getHierarchy(), origin);
            if (ref != null) {
                grouped.add(i);
                hierarchies.add(ref);
            } else if (!origin.ignoreUnrelatedDimensions()) {
                unrelated.add(i);
            }
        }
        // the measure does not vary by an unrelated dimension: off its default member there is nothing
        List<AggregateKey> asked = block.stream()
                .filter(key -> unrelated.stream().allMatch(i -> atDefault(key.coordinate().get(i))))
                .toList();
        if (asked.isEmpty()) {
            return;
        }

        Map<MeasureRef, RuntimeMeasure> measureByRef = new LinkedHashMap<>();
        List<Map<MemberRef, RuntimeMember>> membersByRef = new ArrayList<>();
        grouped.forEach(i -> membersByRef.add(new LinkedHashMap<>()));
        for (AggregateKey key : asked) {
            measureByRef.put(new MeasureRef(originCube, origin(key.measure()).measure()), key.measure());
            for (int g = 0; g < grouped.size(); g++) {
                RuntimeMember member = key.coordinate().get(grouped.get(g));
                MemberRef ref = ref(member, hierarchies.get(g));
                membersByRef.get(g).put(new MemberRef(ref.level(), ref.keyPath()), member);
            }
        }
        List<LevelRef> groupBy = new ArrayList<>();
        List<CellFilter> filters = new ArrayList<>();
        for (int g = 0; g < grouped.size(); g++) {
            RuntimeMember member = at.get(grouped.get(g));
            RuntimeMember grouping = member instanceof RuntimeDataMember data ? data.owner() : member;
            HierarchyRef hierarchy = hierarchies.get(g);
            groupBy.add(hierarchy.level(grouping.getLevel().getName()));
            filters.add(new CellFilter.In(hierarchy, membersByRef.get(g).values().stream()
                    .map(m -> ref(m, hierarchy)).toList()));
        }
        filters.addAll(parts);
        CellFilter filter = filters.isEmpty() ? new CellFilter.All()
                : filters.size() == 1 ? filters.get(0) : new CellFilter.And(List.copyOf(filters));
        CellQuery query = new CellQuery(new CubeRef(originCube), List.copyOf(measureByRef.keySet()), groupBy,
                filter);

        Map<List<Object>, Object> fetched = new HashMap<>();
        source.fetch(query, queryContext, (coordinate, measureRef, value) -> {
            RuntimeMeasure measure = measureByRef.get(measureRef);
            if (measure == null || value == null || coordinate.size() != grouped.size()) {
                return; // more than was asked, or an empty cell
            }
            List<Object> projection = new ArrayList<>(grouped.size() + 1);
            projection.add(measure);
            for (int g = 0; g < grouped.size(); g++) {
                MemberRef answered = coordinate.get(g);
                RuntimeMember member = membersByRef.get(g).get(new MemberRef(answered.level(), answered.keyPath()));
                if (member == null) {
                    return; // a member nobody asked for
                }
                projection.add(member);
            }
            fetched.put(projection, value);
        });
        for (AggregateKey key : asked) {
            List<Object> projection = new ArrayList<>(grouped.size() + 1);
            projection.add(key.measure());
            grouped.forEach(i -> projection.add(key.coordinate().get(i)));
            Object value = fetched.get(projection);
            if (value != null) {
                aggregates.put(key, value);
            }
        }
    }

    /** Where the cells of a measure come from: its own cube, or the cube a virtual cube takes it from. */
    private record Origin(PhysicalCubeDef cube, String measure, boolean ignoreUnrelatedDimensions,
            org.eclipse.daanse.olap.metadata.model.MeasureGroupDef group) {
    }

    /** The group of the cube that holds this measure, for a measure a virtual cube takes over. */
    private static org.eclipse.daanse.olap.metadata.model.MeasureGroupDef groupOf(PhysicalCubeDef cube,
            org.eclipse.daanse.olap.metadata.model.MeasureDef measure) {
        return cube.measureGroups().stream().filter(g -> g.measures().contains(measure)).findFirst().orElse(null);
    }

    private Origin origin(RuntimeMeasure measure) {
        Object binding = measure.binding();
        if (binding instanceof MeasureUsageDef usage) {
            boolean ignore = cube.binding() instanceof VirtualCubeDef virtual && virtual.cubes().stream()
                    .anyMatch(c -> c.cube() == usage.cube() && c.ignoreUnrelatedDimensions());
            return new Origin(usage.cube(), usage.measure().name(), ignore, groupOf(usage.cube(), usage.measure()));
        }
        return new Origin(cube.binding() instanceof PhysicalCubeDef physical ? physical : null, measure.getName(),
                measure.groupDef() != null && measure.groupDef().ignoreUnrelatedDimensions(), measure.groupDef());
    }

    /**
     * The hierarchy of the origin cube that a hierarchy of this cube stands for: the usage of the same
     * dimension under the same name. A Time dimension used as "Order Date" in one cube is not the
     * "Ship Date" of another. {@code null} when the origin has none.
     */
    private HierarchyRef inOrigin(RuntimeHierarchy hierarchy, Origin origin) {
        HierarchyRef own = hierarchy.loader().ref();
        if (origin.cube() == null || origin.cube() == cube.binding()) {
            // its own cube has every hierarchy; what its group varies by is another question
            return origin.group() == null || origin.group().varies(own.dimension()) ? own : null;
        }
        DimensionDef dimension = null;
        if (cube.binding() instanceof CubeDef def) {
            for (DimensionUsageDef usage : def.dimensions()) {
                if (usage.name().equals(own.dimension())) {
                    dimension = usage.dimension();
                }
            }
        }
        for (DimensionUsageDef usage : origin.cube().dimensions()) {
            if (usage.dimension() == dimension && usage.name().equals(own.dimension())) {
                return new HierarchyRef(origin.cube().name(), usage.name(), own.hierarchy());
            }
        }
        // A cube that draws from others shows their dimensions without naming any of its own, so a
        // usage of the origin cube under the same name is the one meant.
        if (dimension == null) {
            for (DimensionUsageDef usage : origin.cube().dimensions()) {
                if (usage.name().equals(own.dimension())) {
                    return new HierarchyRef(origin.cube().name(), usage.name(), own.hierarchy());
                }
            }
        }
        return null;
    }

    /** What one fetch may cover: the facts of one measure group of one cube. */
    private record FetchFrom(PhysicalCubeDef cube,
            org.eclipse.daanse.olap.metadata.model.MeasureGroupDef group) {
    }

    private void fetch(List<CellKey> block) {
        // Within a block of equal levels, the measures of one measure group of one cube go into one
        // fetch: they share the facts, and with them the dimensions they vary by. Two groups vary by
        // different dimensions, so one fetch cannot answer for both.
        Map<FetchFrom, List<CellKey>> byOrigin = new LinkedHashMap<>();
        for (CellKey key : block) {
            Origin from = origin(key.measure());
            byOrigin.computeIfAbsent(new FetchFrom(from.cube(), from.group()), c -> new ArrayList<>()).add(key);
        }
        byOrigin.values().forEach(this::fetchFromOneCube);
    }

    private void fetchFromOneCube(List<CellKey> block) {
        List<RuntimeMember> first = block.get(0).coordinate();
        Origin origin = origin(block.get(0).measure());
        String originCube = origin.cube() == null ? cube.getName() : origin.cube().name();

        // the positions that become a grouped level of the fetch, with the hierarchy of the origin cube
        List<Integer> grouped = new ArrayList<>();
        List<HierarchyRef> hierarchies = new ArrayList<>();
        List<Integer> unrelated = new ArrayList<>();
        for (int i = 0; i < first.size(); i++) {
            if (first.get(i).isAll()) {
                continue;
            }
            HierarchyRef ref = inOrigin((RuntimeHierarchy) first.get(i).getHierarchy(), origin);
            if (ref != null) {
                grouped.add(i);
                hierarchies.add(ref);
            } else if (!origin.ignoreUnrelatedDimensions()) {
                unrelated.add(i);
            }
        }
        // The measure does not vary by an unrelated dimension. At the default member that means
        // nothing, also when a hierarchy without an All member has a plain member there; anywhere
        // else the cell is empty.
        if (!unrelated.isEmpty()) {
            List<CellKey> visible = new ArrayList<>();
            for (CellKey key : block) {
                boolean atDefaults = unrelated.stream().allMatch(
                        i -> atDefault(key.coordinate().get(i)));
                if (atDefaults) {
                    visible.add(key);
                }
            }
            block = visible;
            if (block.isEmpty()) {
                return;
            }
        }

        Map<MeasureRef, RuntimeMeasure> measureByRef = new LinkedHashMap<>();
        List<Map<MemberRef, RuntimeMember>> membersByRef = new ArrayList<>();
        grouped.forEach(i -> membersByRef.add(new LinkedHashMap<>()));
        for (CellKey key : block) {
            measureByRef.put(new MeasureRef(originCube, origin(key.measure()).measure()), key.measure());
            for (int g = 0; g < grouped.size(); g++) {
                RuntimeMember member = key.coordinate().get(grouped.get(g));
                // keyed as the source answers: by the plain reference, a data member's own-only one included
                MemberRef ref = ref(member, hierarchies.get(g));
                membersByRef.get(g).put(new MemberRef(ref.level(), ref.keyPath()), member);
            }
        }
        List<LevelRef> groupBy = new ArrayList<>();
        List<CellFilter> filters = new ArrayList<>();
        for (int g = 0; g < grouped.size(); g++) {
            RuntimeMember at = first.get(grouped.get(g));
            RuntimeMember grouping = at instanceof RuntimeDataMember data ? data.owner() : at;
            groupBy.add(hierarchies.get(g).level(grouping.getLevel().getName()));
            HierarchyRef hierarchy = hierarchies.get(g);
            filters.add(new CellFilter.In(hierarchy, membersByRef.get(g).values().stream()
                    .map(member -> ref(member, hierarchy)).toList()));
        }
        CellFilter filter = filters.isEmpty() ? new CellFilter.All()
                : filters.size() == 1 ? filters.get(0) : new CellFilter.And(filters);
        CellQuery query = new CellQuery(new CubeRef(originCube), List.copyOf(measureByRef.keySet()), groupBy,
                filter);

        // what came back, by measure and by the members of the grouped positions
        Map<List<Object>, Object> fetched = new HashMap<>();
        source.fetch(query, queryContext, (coordinate, measureRef, value) -> {
            RuntimeMeasure measure = measureByRef.get(measureRef);
            if (measure == null || value == null || coordinate.size() != grouped.size()) {
                return; // more than was asked, or an empty cell
            }
            List<Object> projection = new ArrayList<>(grouped.size() + 1);
            projection.add(measure);
            for (int g = 0; g < grouped.size(); g++) {
                MemberRef answered = coordinate.get(g);
                RuntimeMember member = membersByRef.get(g).get(new MemberRef(answered.level(), answered.keyPath()));
                if (member == null) {
                    return; // a member nobody asked for
                }
                projection.add(member);
            }
            fetched.put(projection, value);
        });
        for (CellKey key : block) {
            List<Object> projection = new ArrayList<>(grouped.size() + 1);
            projection.add(key.measure());
            grouped.forEach(i -> projection.add(key.coordinate().get(i)));
            Object value = fetched.get(projection);
            if (value != null) {
                cells.put(key, value);
            }
        }
    }

    /**
     * Whether the member is the default member of its hierarchy. Compared by unique name: the default is
     * resolved while the catalog is bound, a member on an axis comes from the loaded level, and the two can
     * be different objects for the same member; by identity a measure of the other base cube would lose its
     * value at a default member without All named on an axis.
     */
    private static boolean atDefault(org.eclipse.daanse.olap.api.element.Member member) {
        org.eclipse.daanse.olap.api.element.Member fallback = member.getHierarchy().getDefaultMember();
        return member == fallback || fallback != null && member.getUniqueName().equals(fallback.getUniqueName());
    }

    /**
     * The minimum or maximum of children is one of them: handed back as the source delivered it, so a warm
     * cache answers an Integer where a cold one does, not the Double the roll-up computes. A sum or a count
     * is a new number and stays as computed.
     */
    private static Object asTheSourceGaveIt(Aggregator aggregator, Object rolled, List<Object> delivered) {
        String name = aggregator.getName();
        if (!(rolled instanceof Number number) || !("min".equalsIgnoreCase(name) || "max".equalsIgnoreCase(name))) {
            return rolled;
        }
        for (Object value : delivered) {
            if (value instanceof Number child && child.doubleValue() == number.doubleValue()) {
                return value;
            }
        }
        return rolled;
    }

    /** The member as the origin cube addresses it. */
    private static MemberRef ref(RuntimeMember member, HierarchyRef hierarchy) {
        if (member instanceof RuntimeDataMember data) {
            // the parent's own facts: named by the parent's level and path, compared exactly
            RuntimeMember owner = data.owner();
            return new MemberRef(hierarchy.level(owner.getLevel().getName()), owner.keyPath()).ownOnly();
        }
        return new MemberRef(hierarchy.level(member.getLevel().getName()), member.keyPath());
    }

}
