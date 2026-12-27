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

import org.eclipse.daanse.olap.api.action.Action;
import org.eclipse.daanse.olap.testkit.assertions.CompiledExpression;

import java.time.Clock;
import java.util.*;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.UnaryOperator;

import org.eclipse.daanse.dmv.parser.api.DmvParserProvider;
import org.eclipse.daanse.mdx.parser.api.MdxParserProvider;
import org.eclipse.daanse.olap.api.DataType;
import org.eclipse.daanse.olap.api.Parameter;
import org.eclipse.daanse.olap.api.aggregator.Aggregator;
import org.eclipse.daanse.olap.api.catalog.CatalogReader;
import org.eclipse.daanse.olap.api.connection.Connection;
import org.eclipse.daanse.olap.api.connection.ConnectionProps;
import org.eclipse.daanse.olap.api.element.Cube;
import org.eclipse.daanse.olap.api.element.Dimension;
import org.eclipse.daanse.olap.api.element.Hierarchy;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.element.OlapElement;
import org.eclipse.daanse.olap.api.function.FunctionService;
import org.eclipse.daanse.olap.common.Util;
import org.eclipse.daanse.olap.evaluator.NativeEvaluatorFactory;
import org.eclipse.daanse.olap.function.services.standard.StandardFunctions;
import org.eclipse.daanse.olap.metadata.model.CatalogDef;
import org.eclipse.daanse.olap.provider.api.spi.AccessSource;
import org.eclipse.daanse.olap.provider.api.spi.CellSource;
import org.eclipse.daanse.olap.provider.api.spi.DrillThroughSource;
import org.eclipse.daanse.olap.provider.api.spi.MemberSource;
import org.eclipse.daanse.olap.provider.api.spi.ProviderCapabilities;
import org.eclipse.daanse.olap.provider.api.spi.WritebackSink;
import org.eclipse.daanse.olap.provider.core.OlapProvider;
import org.eclipse.daanse.olap.provider.core.ProviderContext;
import org.eclipse.daanse.olap.provider.store.MemoryStore;
import org.eclipse.daanse.olap.testkit.result.CellView;
import org.eclipse.daanse.olap.testkit.result.MdxRun;
import org.eclipse.daanse.olap.testkit.result.QueryOutcome;
import org.eclipse.daanse.olap.testkit.result.ResultView;

/**
 * A catalog with its data, started on first use and answering connections, with or without roles.
 *
 * <pre>{@code
 * World world = World.of(catalog, store -> store
 *         .fact("Sales").at("Store", "DE", "Berlin").value("Amount", 10).add())
 *     .config("executeDuration", 500);
 * assertThatMdx(world.run("SELECT FROM [Sales]")).values(10);
 * }</pre>
 *
 * <p>The store declares the members its facts name. Options are taken until the world starts; {@link #fresh()}
 * gives an unstarted world with the same description and an empty store, for a test that writes or needs
 * options of its own. Actions of a cube are part of the catalog, see {@code CubeBuilder.drillThrough}.
 */
public final class World implements AutoCloseable {

    /** The art a provider world answers in, as the ledger names it. */
    private static final String ART = "PROVIDER";

    private final CatalogDef catalog;
    private final Consumer<MemoryStore> filling;
    private final Map<String, Object> config = new LinkedHashMap<>();
    private final Map<String, Aggregator> aggregators = new LinkedHashMap<>();
    private FunctionService functions;
    private ProviderCapabilities capabilities;
    private AccessSource access;
    private DrillThroughSource drillThrough;
    private WritebackSink writeback;
    private NativeEvaluatorFactory nativeEvaluator;
    private MdxParserProvider parser;
    private boolean parserSaid;
    private DmvParserProvider dmvParser;
    private boolean dmvParserSaid;
    private long maxCachedCells;
    private UnaryOperator<CellSource> cellsThrough = UnaryOperator.identity();
    private UnaryOperator<MemberSource> membersThrough = UnaryOperator.identity();
    private boolean tracing;
    private boolean recordingEvents;
    /** Whether a wrapper sees what the sources give; such a world writes its catalog only when it closes. */
    private boolean wrapped;
    /** Whether the ledger has this world's catalog. */
    private boolean described;
    private Clock clock;
    private EventTrace events;
    private boolean describesAnExtension;
    private LoadTrace trace;
    private MemberTrace memberTrace;
    private CellSource cellsMade;
    private MemberSource membersMade;
    private MemoryStore store;
    private ProviderContext context;

    private World(CatalogDef catalog, Consumer<MemoryStore> filling) {
        this.catalog = Objects.requireNonNull(catalog, "catalog");
        this.filling = Objects.requireNonNull(filling, "filling");
    }

    /** A world whose store is filled by {@code filling} when the world starts. */
    public static World of(CatalogDef catalog, Consumer<MemoryStore> filling) {
        return new World(catalog, filling);
    }

    /** A world without data: every cell is empty, every hierarchy has only what the catalog declares. */
    public static World of(CatalogDef catalog) {
        return new World(catalog, store -> {
        });
    }

    /** The same description, options included, not started and with a store filled anew. */
    public World fresh() {
        World copy = new World(catalog, filling);
        copy.config.putAll(config);
        copy.aggregators.putAll(aggregators);
        copy.functions = functions;
        copy.capabilities = capabilities;
        copy.access = access;
        copy.drillThrough = drillThrough;
        copy.writeback = writeback;
        copy.maxCachedCells = maxCachedCells;
        copy.cellsThrough = cellsThrough;
        copy.membersThrough = membersThrough;
        copy.wrapped = wrapped;
        copy.tracing = tracing;
        copy.recordingEvents = recordingEvents;
        copy.clock = clock;
        copy.actions.addAll(actions);
        return copy;
    }

    /** Marks this world as the description an {@link OlapExtension} starts its own worlds from. */
    World describesAnExtension() {
        describesAnExtension = true;
        return this;
    }

    // ---- options, before the start -------------------------------------------------------------

    /** A setting of the engine under the key its configuration reads, such as {@code "resultLimit"}. */

    /** Whether a fact on a key nobody declared makes a member of it, as most worlds want. */
    private boolean declareMembersFromFacts = true;

    /**
     * Only the members the filling declares exist: a fact on a key without a member counts in the all member and in
     * no member below it, as a relational fact whose key finds no dimension row.
     */
    public World membersAsDeclared() {
        beforeStart();
        this.declareMembersFromFacts = false;
        return this;
    }
    private final List<Action> actions = new ArrayList<>();

    public World config(String key, Object value) {
        beforeStart().config.put(key, value);
        return this;
    }

    /** What the sources do themselves, instead of what the store says. */
    public World capabilities(ProviderCapabilities value) {
        beforeStart().capabilities = value;
        return this;
    }

    /** A URL or report action the context offers its clients. */
    public World action(Action action) {
        beforeStart().actions.add(action);
        return this;
    }

    /** An aggregator for the measures that name it. */
    public World aggregator(String name, Aggregator aggregator) {
        beforeStart().aggregators.put(name, aggregator);
        return this;
    }

    /** Roles the catalog does not describe, such as one per tenant. */
    public World access(AccessSource source) {
        beforeStart().access = source;
        return this;
    }

    /** Where the rows behind a cell come from, instead of the store. */
    public World drillThrough(DrillThroughSource source) {
        beforeStart().drillThrough = source;
        return this;
    }

    /** Where written values go, instead of the store. */
    public World writeback(WritebackSink sink) {
        beforeStart().writeback = sink;
        return this;
    }

    /**
     * Who computes a set natively here, instead of the engine. A test puts a seam in front of the engine
     * this way: the set functions ask the reader of the running query, and the reader asks this factory.
     */
    public World nativeEvaluator(NativeEvaluatorFactory factory) {
        beforeStart().nativeEvaluator = Objects.requireNonNull(factory, "factory");
        return this;
    }

    /**
     * The parser this context uses, instead of the one the class path offers. Passing null leaves the context
     * without a parser: it then serves metadata only, which is what a context that answers no MDX is.
     */
    public World parser(MdxParserProvider provider) {
        beforeStart();
        this.parser = provider;
        this.parserSaid = true;
        return this;
    }

    /**
     * The DMV parser this context uses, instead of the one the class path offers. Passing null leaves the context
     * without one: it then answers no DMV statement.
     */
    public World dmvParser(DmvParserProvider provider) {
        beforeStart();
        this.dmvParser = provider;
        this.dmvParserSaid = true;
        return this;
    }

    /** The upper bound of cells kept across queries. */
    public World maxCachedCells(long cells) {
        beforeStart().maxCachedCells = cells;
        return this;
    }

    /**
     * The cells come through this wrapper of the store, such as a source that holds every fetch back; what the
     * store offers besides cells stays with the store.
     */
    public World cellsThrough(UnaryOperator<CellSource> wrapper) {
        beforeStart().cellsThrough = Objects.requireNonNull(wrapper, "wrapper");
        wrapped = true;
        return this;
    }

    /**
     * The members come through this wrapper of the store, such as a source that answers the neighbour of a
     * member itself; what the store offers besides members stays with the store.
     */
    public World membersThrough(UnaryOperator<MemberSource> wrapper) {
        beforeStart().membersThrough = Objects.requireNonNull(wrapper, "wrapper");
        wrapped = true;
        return this;
    }

    /**
     * Every fetch of cells is written down in {@link #trace()} and every call for members in
     * {@link #memberTrace()}, with the hits and misses of the cell cache.
     */
    public World tracing() {
        beforeStart().tracing = true;
        return this;
    }

    /**
     * Every event the context sends is written down in {@link #events()}: connections that open,
     * queries that start and end, statements that close.
     */
    public World recordingEvents() {
        beforeStart().recordingEvents = true;
        return this;
    }

    /**
     * The clock the context reads the moment off when it tells a source how long the running query still
     * has; a {@link MovingClock} lets a deadline pass without anybody waiting.
     */
    public World clock(Clock value) {
        beforeStart().clock = Objects.requireNonNull(value, "clock");
        return this;
    }

    /** The MDX functions, instead of the standard ones. */
    public World functions(FunctionService service) {
        beforeStart().functions = service;
        return this;
    }

    private World beforeStart() {
        if (context != null) {
            throw new IllegalStateException("The world has started; take world.fresh() for other options");
        }
        return this;
    }

    /**
     * The MDX parser the class path offers through {@link java.util.ServiceLoader}, the parser api's way outside OSGi;
     * a world without one fails at once, naming what is missing.
     */
    private static MdxParserProvider mdxParser() {
        return ServiceLoader.load(MdxParserProvider.class).findFirst()
                .orElseThrow(() -> new IllegalStateException("no MDX parser on the class path: add an implementation"
                        + " of the parser api (org.eclipse.daanse.mdx.parser.ccc) to the test's class path, or give"
                        + " one with World.parser(...)"));
    }

    /** The DMV parser the class path offers through {@link java.util.ServiceLoader}; none where it offers none. */
    private static DmvParserProvider dmvParser() {
        return ServiceLoader.load(DmvParserProvider.class).findFirst()
                .orElse(null);
    }

    // ---- the started world ---------------------------------------------------------------------

    public CatalogDef catalog() {
        return catalog;
    }

    public synchronized MemoryStore store() {
        if (store == null) {
            store = declareMembersFromFacts ? MemoryStore.of(catalog).declareMembersFromFacts() : MemoryStore.of(catalog);
            filling.accept(store);
        }
        return store;
    }

    public synchronized ProviderContext context() {
        if (context == null) {
            if (describesAnExtension) {
                throw new IllegalStateException("This world describes an OlapExtension, which starts a world of"
                        + " its own from it; take that world as a parameter of the test (void test(World world))"
                        + " or from olap.world()");
            }
            MemoryStore data = store();
            CellSource cells = cellsMade = cellsThrough.apply(data);
            MemberSource members = membersMade = membersThrough.apply(data);
            if (tracing) {
                trace = LoadTrace.around(cells);
                cells = trace;
                memberTrace = MemberTrace.around(members);
                members = memberTrace;
            }
            OlapProvider.Starter starter = OlapProvider.context(catalog).members(members).cells(cells)
                    .functions(functions != null ? functions : StandardFunctions.standard())
                    .parser(parserSaid ? parser : mdxParser())
                    .dmvParser(dmvParserSaid ? dmvParser : dmvParser()).maxCachedCells(maxCachedCells)
                    .capabilities(capabilities != null ? capabilities : data)
                    .drillThrough(drillThrough != null ? drillThrough : data)
                    .writeback(writeback != null ? writeback : data);
            if (nativeEvaluator != null) {
                starter.nativeEvaluator(nativeEvaluator);
            }
            config.forEach(starter::config);
            actions.forEach(starter::action);
            aggregators.forEach(starter::aggregator);
            if (access != null) {
                starter.access(access);
            }
            if (recordingEvents) {
                events = EventTrace.recording();
                starter.events(events);
            }
            if (clock != null) {
                starter.clock(clock);
            }
            context = starter.start();
            if (trace != null) {
                trace.watching(context.cellCache());
            }
        }
        return context;
    }

    /** The fetches of cells since the start, in a world that is {@link #tracing() traced}. */
    public LoadTrace trace() {
        if (!tracing) {
            throw new IllegalStateException("The world is not traced; take World.of(..).tracing()");
        }
        context();
        return trace;
    }

    /** The calls for members since the start, in a world that is {@link #tracing() traced}. */
    public MemberTrace memberTrace() {
        if (!tracing) {
            throw new IllegalStateException("The world is not traced; take World.of(..).tracing()");
        }
        context();
        return memberTrace;
    }

    /** The events the context sent since the start, in a world that is {@link #recordingEvents() recording}. */
    public EventTrace events() {
        if (!recordingEvents) {
            throw new IllegalStateException("The world does not record events; take World.of(..).recordingEvents()");
        }
        context();
        return events;
    }

    /** The cell source {@link #cellsThrough} made, started world and all, as the type the wrapper returns. */
    public <T extends CellSource> T cellSource(Class<T> type) {
        context();
        return asked(type, cellsMade, "cellsThrough");
    }

    /** The member source {@link #membersThrough} made, started world and all, as the type the wrapper returns. */
    public <T extends MemberSource> T memberSource(Class<T> type) {
        context();
        return asked(type, membersMade, "membersThrough");
    }

    private static <T> T asked(Class<T> type, Object made, String wrapper) {
        if (!type.isInstance(made)) {
            throw new IllegalStateException("The wrapper of " + wrapper + " made a "
                    + made.getClass().getName() + ", not a " + type.getName());
        }
        return type.cast(made);
    }

    /**
     * The expression resolved and compiled in the default context of the only cube of the catalog, not evaluated:
     * checks on the function it binds to, the calc it compiles to and the hierarchies it depends on.
     */
    public CompiledExpression compile(String expression) {
        List<String> cubes = catalog.cubes().stream().map(c -> c.name()).toList();
        if (cubes.size() != 1) {
            throw new IllegalStateException("the catalog has the cubes " + cubes + "; name one: compile(cube, mdx)");
        }
        return compile(cubes.get(0), expression);
    }

    /** The expression resolved and compiled in the default context of the cube {@code cubeName}, not evaluated. */
    public CompiledExpression compile(String cubeName, String expression) {
        return CompiledExpression.of(connection(), cubeName, expression);
    }

    /** A connection with the default role of the catalog. */
    public Connection connection() {
        return context().getConnectionWithDefaultRole();
    }

    /**
     * Runs the query on a fresh statement of a connection with the default role, measured; a timeout set with
     * {@code config("executeDuration", ms)} applies.
     */
    public QueryOutcome run(String mdx) {
        return run(Ask.plain(mdx));
    }

    /**
     * Runs the query with the question it answers ({@link Ask#of}) or the reason it answers none ({@link Ask#skip}),
     * measured; with {@code -Ddaanse.worldledger=<dir>} the question, the query and its answer go into the
     * {@link WorldLedger}.
     */
    public QueryOutcome run(Ask ask) {
        Connection connection = connection();
        return ledgered(ask, List.of(), null, mdx -> MdxRun.on(connection).mdx(mdx).execute());
    }

    /** Runs the query with its question as a connection with these roles, measured. */
    public QueryOutcome run(Ask ask, String... roles) {
        Connection connection = connection(roles);
        return ledgered(ask, List.of(roles), null, mdx -> MdxRun.on(connection).mdx(mdx).execute());
    }

    /** Runs the query with its question as a connection that formats in this locale, measured. */
    public QueryOutcome run(Ask ask, Locale locale) {
        Connection connection = connection(locale);
        return ledgered(ask, List.of(), locale, mdx -> MdxRun.on(connection).mdx(mdx).execute());
    }

    /**
     * Writes the run to the ledger, and the catalog after the first run -- at once in a world nobody watches, at
     * {@link #close()} in a traced or wrapped one, so the reading of the catalog changes nothing its test counts. A
     * question's quiz ({@link Ask#wrong}) runs on the same connection when the world closes.
     */
    private QueryOutcome ledgered(Ask ask, List<String> roles, Locale locale,
            Function<String, QueryOutcome> again) {
        String tag = locale == null ? null : locale.toLanguageTag();
        QueryOutcome outcome = WorldLedger.outcome(ART, ask, roles, tag, () -> again.apply(ask.mdx()));
        if (ask.quiz().declared() && !outcome.succeeded()) {
            throw new AssertionError("a question with a quiz answers; this one fails: " + outcome.describeFailure()
                    + "\n" + ask.mdx(), outcome.failure().orElse(null));
        }
        Quizzes.asked(this, ART, ask, roles, tag, outcome, again);
        if (WorldLedger.active() && !watched()) {
            describe();
        }
        return outcome;
    }

    private boolean watched() {
        return wrapped || tracing || recordingEvents;
    }

    private synchronized void describe() {
        if (!described && context != null) {
            described = true;
            WorldLedger.described(ART, context);
        }
    }

    /**
     * Starts the query in a thread of its own, to cancel it while it runs; in a traced world the query knows
     * when it begins a fetch.
     */
    public RunningQuery start(String mdx) {
        return RunningQuery.start(connection(), mdx, tracing ? trace()::fetchesStarted : null);
    }

    /** Runs the query as a connection with these roles, measured. */
    public QueryOutcome run(String mdx, String... roles) {
        return run(Ask.plain(mdx), roles);
    }

    /** A connection that sees what these roles see together. */
    public Connection connection(String... roles) {
        return context().getConnection(new ConnectionProps(List.of(roles)));
    }

    /** A connection with the default role that formats its cells in this locale, not in the machine's. */
    public Connection connection(Locale locale) {
        return context().getConnection(new ConnectionProps(List.of(), Objects.requireNonNull(locale, "locale")));
    }

    /** Runs the query as a connection that formats in this locale, measured. */
    public QueryOutcome run(String mdx, Locale locale) {
        return run(Ask.plain(mdx), locale);
    }

    /** The parameters the catalog declares, in the order it declares them. */
    public List<Parameter> parameters() {
        return List.of(connection().getCatalog().getParameters());
    }

    /** The parameter of this name, to read its value or to unset it again. */
    public Parameter parameter(String name) {
        return parameters().stream().filter(p -> p.getName().equals(name)).findFirst().orElseThrow(
                () -> new IllegalArgumentException("No parameter " + name + " among "
                        + parameters().stream().map(Parameter::getName).toList()));
    }

    /** Gives the parameter this value, the way a client sets it; a parameter that is fixed refuses. */
    public World parameter(String name, Object value) {
        parameter(name).setValue(value);
        return this;
    }

    /** The metadata as a connection with the default role sees it. */
    public CatalogReader reader() {
        return context().getCatalogReader();
    }

    /** The metadata as a connection with these roles sees it. */
    public CatalogReader reader(String... roles) {
        return connection(roles).getCatalogReader();
    }

    /** The cube of this name, or the only cube of the catalog when the name is {@code null}. */
    public Cube cube(String name) {
        return cube(reader(), name);
    }

    static Cube cube(CatalogReader reader, String name) {
        List<Cube> cubes = reader.getCubes();
        if (name == null) {
            if (cubes.size() != 1) {
                throw new IllegalArgumentException("Name the cube, there are " + cubes.stream().map(Cube::getName)
                        .toList());
            }
            return cubes.get(0);
        }
        return cubes.stream().filter(c -> c.getName().equals(name)).findFirst().orElseThrow(
                () -> new IllegalArgumentException("No cube " + name + " among " + cubes.stream().map(Cube::getName)
                        .toList()));
    }

    /** The member of this MDX name in the only cube, resolved like a query resolves it. */
    public Member member(String mdxName) {
        return member(reader(), cube(null), mdxName);
    }

    /** The member of this MDX name in the named cube, resolved like a query resolves it. */
    public Member member(String cubeName, String mdxName) {
        return member(reader(), cube(cubeName), mdxName);
    }

    static Member member(CatalogReader reader, Cube cube, String mdxName) {
        OlapElement element = reader.lookupCompound(cube, Util.parseIdentifier(mdxName), true, DataType.MEMBER);
        if (!(element instanceof Member member)) {
            throw new IllegalArgumentException(mdxName + " is no member of " + cube.getName() + " but " + element);
        }
        return member;
    }

    @Override
    public synchronized void close() {
        try {
            Quizzes.closing(this, ART);
            if (WorldLedger.active()) {
                describe();
            }
        } finally {
            if (context != null) {
                context.close();
            }
        }
    }

    // ---- the world as a tree -------------------------------------------------------------------

    /**
     * Cubes, hierarchies and members as a connection with the default role sees them, each member with the
     * values of the stored measures when it is the only restriction; empty values are left out.
     */
    public String tree() {
        CatalogReader reader = reader();
        Connection connection = connection();
        StringBuilder out = new StringBuilder(catalog.name()).append('\n');
        List<Cube> cubes = reader.getCubes();
        for (int c = 0; c < cubes.size(); c++) {
            Cube cube = cubes.get(c);
            boolean lastCube = c == cubes.size() - 1;
            out.append(lastCube ? "└── " : "├── ").append(cube.getName()).append('\n');
            String indent = lastCube ? "    " : "│   ";
            List<Hierarchy> hierarchies = new ArrayList<>();
            Hierarchy measures = null;
            for (Dimension dimension : reader.getCubeDimensions(cube)) {
                for (Hierarchy hierarchy : reader.getDimensionHierarchies(dimension)) {
                    if (dimension.isMeasures()) {
                        measures = hierarchy;
                    } else {
                        hierarchies.add(hierarchy);
                    }
                }
            }
            List<Member> measureMembers = measures == null ? List.of() : storedRoots(reader, measures);
            for (int h = 0; h < hierarchies.size(); h++) {
                Hierarchy hierarchy = hierarchies.get(h);
                boolean last = h == hierarchies.size() - 1 && measures == null;
                out.append(indent).append(last ? "└── " : "├── ").append(hierarchy.getUniqueName()).append('\n');
                Map<String, String> values = values(connection, cube, hierarchy, measureMembers, reader);
                members(out, indent + (last ? "    " : "│   "), reader.getHierarchyRootMembers(hierarchy), reader,
                        values);
            }
            if (measures != null) {
                out.append(indent).append("└── ").append(measures.getUniqueName()).append('\n');
                List<Member> all = new ArrayList<>(measureMembers);
                all.addAll(reader.getCalculatedMembers(measures));
                members(out, indent + "    ", all, reader, Map.of());
            }
        }
        return out.toString();
    }

    private static void members(StringBuilder out, String indent, List<Member> members, CatalogReader reader,
            Map<String, String> values) {
        for (int i = 0; i < members.size(); i++) {
            Member member = members.get(i);
            boolean last = i == members.size() - 1;
            String value = values.getOrDefault(member.getUniqueName(), "");
            out.append(indent).append(last ? "└── " : "├── ").append(member.getName())
                    .append(member.isCalculated() ? " = " + member.getExpression() : "")
                    .append(value.isEmpty() ? "" : "  " + value).append('\n');
            if (!member.isCalculated()) {
                members(out, indent + (last ? "    " : "│   "), reader.getMemberChildren(member), reader, values);
            }
        }
    }

    /**
     * The members of the top level the reader hands out as stored ones, without the calculated members.
     *
     * <p>The roots of a hierarchy include its calculated members, which is why a calculated measure is found
     * by its name alone; a view of the stored measures, such as the columns of this tree, asks for the stored
     * ones explicitly.
     */
    static List<Member> storedRoots(CatalogReader reader, Hierarchy hierarchy) {
        return reader.getLevelMembers(hierarchy.getLevels().get(0), false);
    }

    private static Map<String, String> values(Connection connection, Cube cube, Hierarchy hierarchy,
            List<Member> measures, CatalogReader reader) {
        List<String> names = new ArrayList<>();
        collect(reader.getHierarchyRootMembers(hierarchy), reader, names);
        Map<String, String> values = new LinkedHashMap<>();
        if (names.isEmpty() || measures.isEmpty()) {
            return values;
        }
        QueryOutcome outcome = MdxRun.on(connection).mdx("SELECT {"
                + String.join(", ", measures.stream().map(Member::getUniqueName).toList()) + "} ON 0, {"
                + String.join(", ", names) + "} ON 1 FROM " + Util.quoteMdxIdentifier(cube.getName())).execute();
        ResultView grid = outcome.view().orElseThrow(() -> new IllegalStateException(outcome.describeFailure()));
        List<String> rows = Texts.uniqueNames(grid.axis(1).orElseThrow());
        for (int r = 0; r < rows.size(); r++) {
            List<String> parts = new ArrayList<>();
            for (int m = 0; m < measures.size(); m++) {
                CellView cell = grid.cells().get(r * measures.size() + m);
                String value = cell.isError() ? "#ERR" : Texts.value(cell.value());
                if (!value.isEmpty()) {
                    parts.add(measures.get(m).getName() + "=" + value);
                }
            }
            values.put(rows.get(r), String.join(", ", parts));
        }
        return values;
    }

    private static void collect(List<Member> members, CatalogReader reader, List<String> names) {
        for (Member member : members) {
            names.add(member.getUniqueName());
            collect(reader.getMemberChildren(member), reader, names);
        }
    }
}
