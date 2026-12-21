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
 *   SmartCity Jena - initial
 *   Stefan Bischof (bipolis.org) - initial
 */
package org.eclipse.daanse.olap.xmla.connector.execute;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;

import org.eclipse.daanse.dmv.model.api.DmvLiteral;
import org.eclipse.daanse.dmv.model.api.DmvStatement;
import org.eclipse.daanse.dmv.model.api.NumericLiteral;
import org.eclipse.daanse.dmv.model.api.Restriction;
import org.eclipse.daanse.dmv.model.api.StringLiteral;
import org.eclipse.daanse.lcid.api.LcidService;
import org.eclipse.daanse.mdx.model.api.select.Allocation;
import org.eclipse.daanse.mdx.parser.api.MdxParserException;
import org.eclipse.daanse.olap.api.Command;
import org.eclipse.daanse.olap.api.Context;
import org.eclipse.daanse.olap.api.cache.CacheControl;
import org.eclipse.daanse.olap.api.connection.Connection;
import org.eclipse.daanse.olap.api.connection.ConnectionProps;
import org.eclipse.daanse.olap.api.element.Cube;
import org.eclipse.daanse.olap.api.element.Measure;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.query.StatementLanguage;
import org.eclipse.daanse.olap.api.query.component.CalculatedFormula;
import org.eclipse.daanse.olap.api.query.component.DmvQuery;
import org.eclipse.daanse.olap.api.query.component.DrillThrough;
import org.eclipse.daanse.olap.api.query.component.SqlQuery;
import org.eclipse.daanse.olap.api.query.component.Formula;
import org.eclipse.daanse.olap.api.query.component.Query;
import org.eclipse.daanse.olap.api.query.component.QueryComponent;
import org.eclipse.daanse.olap.api.query.component.Refresh;
import org.eclipse.daanse.olap.api.query.component.TransactionCommand;
import org.eclipse.daanse.olap.api.query.component.Update;
import org.eclipse.daanse.olap.api.query.component.UpdateClause;
import org.eclipse.daanse.olap.api.result.AllocationPolicy;
import org.eclipse.daanse.olap.api.result.Cell;
import org.eclipse.daanse.olap.api.result.CellSet;
import org.eclipse.daanse.olap.api.result.CellSetAxis;
import org.eclipse.daanse.olap.api.result.Scenario;
import org.eclipse.daanse.olap.xmla.connector.session.SessionScenarios;
import org.eclipse.daanse.xmla.api.XmlaCommandFailedException;
import org.eclipse.daanse.xmla.api.XmlaRefusedException;
import org.eclipse.daanse.olap.common.StandardProperty;
import org.eclipse.daanse.olap.core.AbstractBasicContext;
import org.eclipse.daanse.olap.exceptions.CubeNotFoundException;
import org.eclipse.daanse.olap.exceptions.FailedToParseQueryException;
import org.eclipse.daanse.olap.query.component.QueryPrintWriter;
import org.eclipse.daanse.olap.xmla.connector.ContextListSupplyer;
import org.eclipse.daanse.xmla.model.empty.EmptyFactory;
import org.eclipse.daanse.xmla.model.io.RowsetCatalog;
import org.eclipse.daanse.xmla.model.mddataset.MdDataset;
import org.eclipse.daanse.xmla.model.mddataset.MdDatasetFactory;
import org.eclipse.daanse.xmla.model.multipleresults.MultipleResultsFactory;
import org.eclipse.daanse.xmla.model.multipleresults.Results;
import org.eclipse.daanse.xmla.model.xmla.Alter;
import org.eclipse.daanse.xmla.model.xmla.Batch;
import org.eclipse.daanse.xmla.model.xmla.Cancel;
import org.eclipse.daanse.xmla.model.xmla.ClearCache;
import org.eclipse.daanse.xmla.model.xmla.Execute;
import org.eclipse.daanse.xmla.model.io.RowsetResults;
import org.eclipse.daanse.xmla.model.xmla.PropertyList;
import org.eclipse.daanse.xmla.model.xmla.Discover;
import org.eclipse.daanse.xmla.model.xmla.Parameter;
import org.eclipse.daanse.xmla.model.xmla.RequestTypeEnum;
import org.eclipse.daanse.xmla.model.xmla.RestrictionEntry;
import org.eclipse.daanse.xmla.model.xmla.RowsetResult;
import org.eclipse.daanse.xmla.model.xmla.Statement;
import org.eclipse.daanse.xmla.model.xmla.XmlaFactory;
import org.eclipse.emf.ecore.EClass;
import org.eclipse.daanse.xmla.api.XmlaRequest;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.util.EcoreUtil;
import org.eclipse.emf.ecore.util.ExtendedMetaData;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Execute: an MDX statement against a connection, answered as a model
 * {@code MdDataset}.
 * <p>
 * The MDX query path - parse, scenario, run, {@link CellSetToMdDataset} - takes
 * the caller's roles and locale into the connection, applies a writeback
 * session's scenario to the fact before running, and omits the default slicer
 * info under {@code Content=Data} the way Analysis Services does. A client that
 * names no catalog gets the only one where there is only one.
 * <p>
 * Beside it: the writeback family ({@code BEGIN/COMMIT/ROLLBACK},
 * {@code UPDATE CUBE}, {@code REFRESH}, calculated formulas), the commands
 * {@code Alter}, {@code Cancel} and {@code ClearCache}, and the kinds answered
 * with a rowset rather than a dataset - DMV, drill-through, SQL,
 * {@code Format=Tabular}.
 */
public class OlapExecute {

    private static final Logger LOGGER = LoggerFactory.getLogger(OlapExecute.class);

    /** What a client is told failed, in the place MSOLAP names its own engine. */
    private static final String SOURCE = "Eclipse Daanse OLAP";

    /**
     * How a DMV query reaches the discover implementations without knowing them.
     */
    public interface Discoverer {
        List<EObject> discover(String requestType, Discover request, XmlaRequest context);
    }

    private final ContextListSupplyer contexts;
    private final SessionScenarios scenarios;
    private final LcidService lcidService;
    private final Discoverer discoverer;
    private final List<StatementLanguage> languages;
    /** What runs now, so that a cancel on another request can reach it. */
    private final RunningStatements running = new RunningStatements();

    public OlapExecute(ContextListSupplyer contexts, SessionScenarios scenarios, LcidService lcidService,
            Discoverer discoverer) {
        this(contexts, scenarios, lcidService, discoverer, List.of());
    }

    /**
     * @param languages the further statement languages; read on every statement,
     *                  so a live list keeps up with languages that come and go
     */
    public OlapExecute(ContextListSupplyer contexts, SessionScenarios scenarios, LcidService lcidService,
            Discoverer discoverer, List<StatementLanguage> languages) {
        this.contexts = contexts;
        this.scenarios = scenarios;
        this.lcidService = lcidService;
        this.discoverer = discoverer;
        this.languages = languages;
    }

    /**
     * Runs one command. Returns the result, or {@code null} for a command that has
     * none.
     */
    public EObject execute(Execute request, XmlaRequest context) {
        checkContent(request.getProperties() == null ? null : request.getProperties().getPropertyList());
        if (request.getCommand() instanceof Statement statement) {
            return statement(statement, request, context);
        }
        if (request.getCommand() instanceof Cancel command) {
            return cancel(command, context);
        }
        if (request.getCommand() instanceof Batch batch) {
            return batch(batch, request, context);
        }
        if (request.getCommand() instanceof Alter
                || request.getCommand() instanceof ClearCache) {
            // The bridge answered both with an empty result: Alter because the schema comes
            // from a provider it cannot change, ClearCache because old mondrian never had
            // it.
            return null;
        }
        throw new UnsupportedOperationException(
                "the command " + ExtendedMetaData.INSTANCE.getName(request.getCommand().eClass())
                        + " is not run by this connector yet");
    }

    /**
     * Cancels the statements of the caller's own session, or of the connection it names. [MS-SSAS]: a Cancel that
     * names no ConnectionID, SessionID or SPID cancels the current session, and its answer is the empty result.
     * <p>
     * It opens no connection: a connection opened for the cancel runs nothing, and opening one per catalog fails for
     * a catalog that grants the caller no role. Power BI sends a Cancel after each query, so that failure ended its
     * session and its next connection came without credentials.
     */
    private EObject cancel(Cancel command, XmlaRequest context) {
        running.cancel(command, context == null ? null : context.sessionId());
        return null;
    }

    private EObject statement(Statement statement, Execute request, XmlaRequest context) {
        String mdx = statement.getStatement();
        if (mdx == null || mdx.isBlank()) {
            // Excel sends an empty statement when it connects and when it disconnects;
            // nothing is wrong, so nothing to warn about.
            LOGGER.debug("Empty statement received");
            return null;
        }

        PropertyList properties = request.getProperties() == null ? null : request.getProperties().getPropertyList();

        Optional<String> catalogName = Optional.empty();
        if (properties != null && properties.getCatalog() != null && !properties.getCatalog().isEmpty()) {
            catalogName = Optional.of(properties.getCatalog());
        }
        // Some clients send an empty catalog when there is only one.
        List<Context<?>> available = contexts.getContexts() == null ? List.of() : contexts.getContexts();
        if (catalogName.isEmpty() && available.size() == 1) {
            catalogName = Optional.of(available.get(0).getName());
        }
        Optional<Context<?>> named = catalogName.flatMap(contexts::getContext);
        if (named.isEmpty() && catalogName.isPresent()) {
            // as Analysis Services answers: a catalog the caller may not use reads the same as one that is not there
            throw XmlaRefusedException.noDatabase(context == null ? "" : context.userName(),
                    catalogName.get());
        }

        // Parsing needs a connection, but a DMV does not need *this* one: it asks about
        // metadata rather than about a cube, and its rows come from the discover
        // implementations, which answer for the current catalog when no Catalog
        // property names one. So where none is named, borrow the first reachable
        // catalog to parse with, and insist on a real one only for the statement kinds
        // that genuinely need it - refusing here would answer a client that names no
        // catalog with the empty root, which it reads as "not a rowset".
        Optional<Context<?>> olapContext = named.isPresent() ? named : available.stream().findFirst();
        if (olapContext.isEmpty()) {
            LOGGER.warn("this server has no catalog to run a statement against; nothing is run");
            return null;
        }

        Connection connection = olapContext.get()
                .getConnection(new ConnectionProps(contexts.rolesOf(context, olapContext.get()), locale(properties)));
        // close in EVERY arm, not just drill-through: the context registry
        // holds every connection strongly, so a leaked one pinned its
        // session cache overlay (and the overlay's local store of
        // uncommitted writeback segments) for the process lifetime.
        // close() is idempotent and reaps the overlay itself
        // (removeSegmentCacheManager) - so the transaction-boundary reap
        // no longer depends on matching the connection object either.
        try {
            // A further language comes first: its statements are not MDX, and the MDX
            // parser would only fail on them.
            Optional<StatementLanguage> language = languageOf(mdx);
            if (language.isPresent()) {
                if (named.isEmpty()) {
                    LOGGER.warn("no catalog named and more than one available; nothing is run");
                    return null;
                }
                Map<String, String> languageProperties = languageProperties(properties);
                if (!languageProperties.containsKey("Cube")) {
                    // SSMS names the cube only in the DISCOVER_CSDL_METADATA before.
                    contexts.rememberedCube(context, named.get().getName())
                            .ifPresent(cube -> languageProperties.put("Cube", cube));
                }
                return statementLanguage(language.get(), connection, mdx, languageProperties, properties,
                        context.sessionId());
            }
            QueryComponent queryComponent;
            try {
                queryComponent = connection.parseStatement(mdx);
            } catch (CubeNotFoundException missing) {
                throw XmlaRefusedException.noCube(missing.cubeName());
            } catch (FailedToParseQueryException unparsable) {
                throw refusalOf(unparsable, mdx);
            }

            String sessionId = context.sessionId();
            if (queryComponent instanceof DmvQuery dmvQuery) {
                return dmv(dmvQuery, request, context);
            }
            if (named.isEmpty()) {
                LOGGER.warn("no catalog named and more than one available; nothing is run");
                return null;
            }
            if (queryComponent instanceof Query query) {
                return runQuery(query, properties, sessionId);
            }
            if (queryComponent instanceof DrillThrough drillThrough) {
                return drillThrough(drillThrough, properties, sessionId);
            }
            if (queryComponent instanceof SqlQuery sqlQuery) {
                return sql(sqlQuery, properties);
            }
            if (queryComponent instanceof TransactionCommand transaction) {
                return transaction(connection, transaction, sessionId, context.userName());
            }
            if (queryComponent instanceof Update update) {
                return update(connection, update, sessionId);
            }
            if (queryComponent instanceof Refresh refresh) {
                return refresh(connection, refresh);
            }
            if (queryComponent instanceof CalculatedFormula calculatedFormula) {
                return calculatedFormula(connection, calculatedFormula);
            }
            throw new UnsupportedOperationException("the statement kind " + queryComponent.getClass().getSimpleName()
                    + " is not run by this connector yet");
        } finally {
            connection.close();
        }
    }

    /**
     * A statement the MDX parser stopped in, refused as Analysis Services refuses it: where the parse stopped, the
     * token there and the statement. Where the parser names no place, or the place holds no token - the statement
     * ended too soon - the failure stays as it is: no answer of Analysis Services to that was seen.
     */
    static RuntimeException refusalOf(FailedToParseQueryException unparsable,
            String statement) {
        if (unparsable.getCause() instanceof MdxParserException where
                && where.line() > 0 && where.column() > 0) {
            Optional<String> token = tokenAt(statement, where.line(), where.column());
            if (token.isPresent()) {
                return XmlaRefusedException.syntaxError(where.line(), where.column(),
                        token.get(), statement);
            }
        }
        return unparsable;
    }

    /** The token that begins at a line and column of a statement, both counted from 1. */
    static Optional<String> tokenAt(String statement, int line, int column) {
        String[] lines = statement.split("\r\n|\r|\n", -1);
        if (line > lines.length || column > lines[line - 1].length()) {
            return Optional.empty();
        }
        String text = lines[line - 1];
        int from = column - 1;
        char first = text.charAt(from);
        int to = from + 1;
        if (first == '[') {
            // a bracketed name ends at the first ] that is not doubled
            while (to < text.length()) {
                boolean doubled = text.charAt(to) == ']' && to + 1 < text.length() && text.charAt(to + 1) == ']';
                if (text.charAt(to) == ']' && !doubled) {
                    to++;
                    break;
                }
                to += doubled ? 2 : 1;
            }
        } else if (first == '"' || first == '\'') {
            while (to < text.length() && text.charAt(to) != first) {
                to++;
            }
            to = Math.min(to + 1, text.length());
        } else if (Character.isLetterOrDigit(first) || first == '_') {
            while (to < text.length() && (Character.isLetterOrDigit(text.charAt(to)) || text.charAt(to) == '_'
                    || Character.isDigit(first) && text.charAt(to) == '.')) {
                to++;
            }
        } else if (Character.isWhitespace(first)) {
            return Optional.empty();
        } else if (to < text.length() && List.of("<=", ">=", "<>").contains(text.substring(from, to + 1))) {
            to++;
        }
        return Optional.of(text.substring(from, to));
    }

    private Optional<StatementLanguage> languageOf(String statement) {
        for (StatementLanguage language : languages) {
            if (language.accepts(statement)) {
                return Optional.of(language);
            }
        }
        return Optional.empty();
    }

    /**
     * A statement of a further language: each of its result sets becomes a rowset,
     * several of them an {@code xmla-m:results} as a Batch answers. A failure is the
     * command's, not the session's, so the client reads it as an error in the
     * result.
     */
    private EObject statementLanguage(StatementLanguage language, Connection connection, String statement,
            Map<String, String> languageProperties, PropertyList properties, String sessionId) {
        // A writeback session's pending values take part here too, as in an MDX query.
        Scenario scenario = scenarios.of(sessionId);
        connection.setScenario(scenario != null ? scenario : connection.createScenario());

        List<ResultSet> resultSets;
        try {
            resultSets = language.execute(connection, statement, languageProperties);
        } catch (SQLException e) {
            if (e.getErrorCode() != 0) {
                // the language gives Analysis Services' number: a fault with it, XMLAnalysisError.0x..., as a
                // refused DAX query is answered; the place in the text stands in front of the message
                throw new XmlaRefusedException(XmlaRefusedException.Side.CLIENT,
                        Integer.toUnsignedLong(e.getErrorCode()), e.getMessage());
            }
            throw new XmlaCommandFailedException(null, e.getMessage(), SOURCE, null, e);
        }
        try {
            List<EObject> rowsets = new ArrayList<>(resultSets.size());
            for (ResultSet resultSet : resultSets) {
                rowsets.add(applyContent(RowsetResults.fromResultSet(resultSet, -1, schemaIncluded(properties)),
                        properties));
            }
            if (rowsets.isEmpty()) {
                return null;
            }
            if (rowsets.size() == 1) {
                return rowsets.get(0);
            }
            Results results = MultipleResultsFactory.eINSTANCE
                    .createResults();
            results.getResults().addAll(rowsets);
            return results;
        } catch (SQLException e) {
            throw new XmlaCommandFailedException(null, e.getMessage(), SOURCE, null, e);
        } finally {
            for (ResultSet resultSet : resultSets) {
                try {
                    resultSet.close();
                } catch (SQLException ignored) {
                    // closing is best effort
                }
            }
        }
    }

    /** The request properties a further language may need, by their XMLA names. */
    static Map<String, String> languageProperties(PropertyList properties) {
        Map<String, String> result = new LinkedHashMap<>();
        if (properties != null) {
            if (properties.getCatalog() != null && !properties.getCatalog().isEmpty()) {
                result.put("Catalog", properties.getCatalog());
            }
            if (properties.getCube() != null && !properties.getCube().isEmpty()) {
                result.put("Cube", properties.getCube());
            }
        }
        return result;
    }

    private EObject runQuery(Query query, PropertyList properties, String sessionId) {
        boolean tabular = properties != null && properties.getFormat() != null
                && "Tabular".equalsIgnoreCase(properties.getFormat());
        String content = properties == null ? null : properties.getContent();
        // Content says which parts of a dataset travel, as Analysis Services answers it. None and Schema need no
        // cell: the statement was parsed against the cube above, which is all the checking None asks for. None is
        // the empty result, which the transport writes for a command that answers nothing.
        if (!tabular && "None".equalsIgnoreCase(content)) {
            return null;
        }
        if (!tabular && "Schema".equalsIgnoreCase(content)) {
            return MdDatasetFactory.eINSTANCE.createMdDataset();
        }
        Cube cube = query.getCube();
        // A writeback session's pending values take part in every query of that
        // session. Without one, the query gets a scenario of its own that nothing
        // outlives - which is what the previous code did too, except that it also
        // registered an entry it never put the scenario into.
        Scenario scenario = scenarios.of(sessionId);
        if (scenario == null) {
            scenario = query.getConnection().createScenario();
        }
        query.getConnection().setScenario(scenario);
        // This cube's own pending values take part in the query; another cube's
        // would describe columns it does not have. The bracket holds the cube for
        // the whole query, so a second session cannot rewrite the fact underneath
        // this one.
        return cube.withPendingRows(scenario.pendingRows(cube), () -> {
            org.eclipse.daanse.olap.api.execution.Statement statement = query.getConnection().createStatement();
            RunningStatements.Running entry = running.add(sessionId, query.getConnection().getId(), statement);
            CellSet cellSet;
            try {
                cellSet = statement.executeQuery(query);
            } finally {
                running.remove(entry);
            }

            // Format=Native/Multidimensional answers a dataset; Tabular flattens to a
            // rowset.
            if (tabular) {
                return applyContent(TabularResults.fromCellSet(cellSet, schemaIncluded(properties)), properties);
            }
            Long optimizeResponse = properties == null ? null : properties.getDbpropMsmdOptimizeResponse();
            MdDataset dataset = CellSetToMdDataset.toMdDataset(cellSet,
                    optimizeResponse == null ? 0L : optimizeResponse);
            if ("Metadata".equalsIgnoreCase(content)) {
                // the OlapInfo, the slicer's included, without the axes and the cells
                dataset.setAxes(null);
                dataset.setCellData(null);
            }
            return dataset;
        });
    }

    // --- the writeback family, ported from the bridge clause by clause ---

    private EObject transaction(Connection connection, TransactionCommand transaction, String sessionId,
            String userId) {
        LOGGER.info("Writeback[xmla] TransactionCommand {} sessionId='{}' userId='{}'", transaction.getCommand(),
                sessionId, userId);
        if (transaction.getCommand() == Command.BEGIN) {
            scenarios.begin(sessionId, connection.createScenario());
        } else if (transaction.getCommand() == Command.ROLLBACK) {
            scenarios.clear(sessionId);
            releaseSessionCacheOverlay(connection);
        } else if (transaction.getCommand() == Command.COMMIT) {
            try {
                commit(scenarios.require(sessionId), sessionId, userId);
            } finally {
                // even a failed commit drops the overlay: it holds
                // PRE-commit derived segments, and the next read rebuilds
                // one from whatever is still pending
                releaseSessionCacheOverlay(connection);
            }
        }
        return null;
    }

    /**
     * Drops the connection's private cache overlay at the transaction
     * boundary. The overlay isolates uncommitted writeback values from the
     * shared caches; reaping it here (instead of as a side effect of the
     * manager getter) means a concurrently running statement on the same
     * connection never loses its caches mid-query. Connection close reaps
     * as well.
     */
    private static void releaseSessionCacheOverlay(Connection connection) {
        if (connection.getContext() instanceof AbstractBasicContext<?> basicContext) {
            basicContext.getAggregationManager().removeSegmentCacheManager(connection);
        }
    }

    /**
     * Makes a session's pending values permanent, or says why it could not.
     * <p>
     * A commit that fails is reported in band rather than as a fault, the way a
     * Microsoft server reports a writeback it cannot honour: the request was
     * understood and answered, and the session is still there for a rollback or a
     * second attempt. That is also why the scenario is only cleared once every cube
     * has been written - a caller told "not committed" must still be holding what
     * did not commit.
     */
    void commit(Scenario scenario, String sessionId, String userId) {
        // Silence here was the worst answer available: without a writeback table
        // WritebackUtil.commit writes nothing and returns, and the client is told the
        // values are safe.
        List<String> notWritable = scenario.pendingCubes().stream().filter(cube -> !cube.isWriteEnabled())
                .map(Cube::getName).toList();
        if (!notWritable.isEmpty()) {
            LOGGER.warn("Writeback[commit] refused: no writeback table on {}", notWritable);
            throw new XmlaCommandFailedException(null,
                    "Cell writeback errors: the cube \"" + String.join("\", \"", notWritable)
                            + "\" has no writeback table, so there is nowhere to make these values permanent.",
                    SOURCE, null);
        }
        try {
            // Only the cubes this scenario produced rows for, and each only its own.
            // Handing every cube the whole list wrote the same values into every
            // writeback table in the catalog.
            for (Cube cube : List.copyOf(scenario.pendingCubes())) {
                cube.commit(scenario.pendingRows(cube), userId);
                // this cube's rows are permanent NOW: a retry after a later
                // cube's failure must not insert them a second time
                scenario.clearPendingRows(cube);
            }
        } catch (RuntimeException e) {
            LOGGER.error("Writeback[commit] failed", e);
            throw new XmlaCommandFailedException(null, "Cell writeback errors: " + e.getMessage(), SOURCE, null, e);
        }
        scenario.clear();
        scenarios.clear(sessionId);
    }

    private EObject update(Connection connection, Update update, String sessionId) {
        int clauseCount = update.getUpdateClauses() == null ? 0 : update.getUpdateClauses().size();
        LOGGER.info("Writeback[xmla] UPDATE cube='{}' clauses={} sessionId='{}'", update.getCubeName(), clauseCount,
                sessionId);

        Scenario scenario = scenarios.require(sessionId);
        connection.setScenario(scenario);
        String cubeName = update.getCubeName();
        Cube cube = connection.getCatalog().lookupCube(cubeName)
                .orElseThrow(() -> new RuntimeException("cube " + cubeName + " not found"));
        // modifyFact because the data can already be in the writeback table. Only this
        // cube's own pending rows: another cube's rows describe columns this one does
        // not have, and would answer the caller with values never meant for it.
        // One bracket PER clause: the snapshot is taken eagerly, so a shared
        // bracket around the loop meant clause N read cell values that ignored
        // clause N-1's freshly pending rows - deltas against a stale base.
        for (UpdateClause clause : update.getUpdateClauses()) {
            cube.withPendingRows(scenario.pendingRows(cube), () -> {
                applyUpdateClause(connection, scenario, cube, update.getCubeName(), clause);
                return null;
            });
        }
        // once, after the loop, outside any bracket: flushing the catalog
        // pool per clause tore down the very catalog the loop's cube
        // belongs to while its bracket was still active
        connection.getCacheControl(null).flushSchemaCache();
        return null;
    }

    private void applyUpdateClause(Connection connection, Scenario scenario, Cube cube, String cubeName,
            UpdateClause clause) {
        String tuple = unparse(writer -> clause.getTupleExp().unparse(writer));
        CellSet tupleSet = connection.createStatement().executeQuery("SELECT " + tuple + " ON 0 FROM " + cubeName);
        CellSetAxis axis = tupleSet.getAxes().getFirst();

        String valueExpression = unparse(writer -> clause.getValueExp().unparse(writer));
        CellSet valueSet = connection.createStatement().executeQuery("WITH MEMBER [Measures].[m1] AS " + valueExpression
                + " SELECT [Measures].[m1] ON 0 FROM " + cubeName + " CELL PROPERTIES VALUE");
        Cell cell = valueSet.getCell(Arrays.asList(0));
        Object resolvedValue = cell.getValue();
        AllocationPolicy allocationPolicy = allocationPolicy(clause.getAllocation());

        // The measure goes first for setCellValue; a text-typed measure takes the text
        // short-path there, because the numeric allocation path drops text writebacks.
        List<Member> resolvedMembers = axis.getPositions().isEmpty() ? List.of()
                : axis.getPositions().get(0).getMembers();
        Member measureMember = null;
        List<Member> reordered = new ArrayList<>(resolvedMembers.size());
        for (Member member : resolvedMembers) {
            if (measureMember == null && member instanceof Measure) {
                measureMember = member;
            } else {
                reordered.add(member);
            }
        }
        if (measureMember != null) {
            reordered.add(0, measureMember);
        }
        boolean isText = measureMember != null
                && "String".equals(measureMember.getPropertyValue(StandardProperty.DATATYPE.getName()));

        LOGGER.info(
                "Writeback[xmla] UPDATE tuple='{}' valueExp='{}' resolvedValue={}"
                        + " allocation={} targetMeasure='{}' isTextMeasure={}",
                tuple, valueExpression, resolvedValue, allocationPolicy,
                measureMember == null ? "<unresolved>" : measureMember.getUniqueName(), isText);

        if (isText) {
            scenario.setCellValue(connection, reordered, resolvedValue, null, allocationPolicy, new Object[0]);
        } else {
            scenario.addPendingRows(cube,
                    cube.getAllocationValues(tuple, resolvedValue, allocationPolicy, connection.getRole()));
        }
    }

    private interface Unparsed {
        void unparse(PrintWriter writer);
    }

    private static String unparse(Unparsed expression) {
        StringWriter buffer = new StringWriter();
        expression.unparse(new QueryPrintWriter(buffer));
        return buffer.toString();
    }

    private static AllocationPolicy allocationPolicy(Allocation allocation) {
        if (allocation == Allocation.USE_EQUAL_INCREMENT) {
            return AllocationPolicy.EQUAL_INCREMENT;
        }
        if (allocation == Allocation.USE_WEIGHTED_ALLOCATION) {
            return AllocationPolicy.WEIGHTED_ALLOCATION;
        }
        if (allocation == Allocation.USE_WEIGHTED_INCREMENT) {
            return AllocationPolicy.WEIGHTED_INCREMENT;
        }
        return AllocationPolicy.EQUAL_ALLOCATION;
    }

    private EObject refresh(Connection connection, Refresh refresh) {
        String cubeName = refresh.getCubeName();
        Cube cube = connection.getCatalog().lookupCube(cubeName)
                .orElseThrow(() -> new RuntimeException("cube " + cubeName + " not found"));
        CacheControl cacheControl = connection.getCacheControl(null);
        cacheControl.flush(cacheControl.createMeasuresRegion(cube));
        return null;
    }

    private EObject calculatedFormula(Connection connection, CalculatedFormula calculatedFormula) {
        Formula formula = calculatedFormula.getFormula();
        String cubeName = calculatedFormula.getCubeName();
        Cube cube = connection.getCatalog().lookupCube(cubeName)
                .orElseThrow(() -> new RuntimeException("cube " + cubeName + " not found"));
        if (formula.isMember()) {
            cube.createCalculatedMember(formula);
        } else {
            cube.createNamedSet(formula);
        }
        return null;
    }

    // --- the rowset-answering kinds
    // -----------------------------------------------------

    /** The values of the Content property ([MS-SSAS] 3.1.4.2.2.1.2.1), taken in any case. */
    private static final Set<String> CONTENT_VALUES = Set.of("none", "schema", "data",
            "schemadata", "metadata");

    /**
     * Refuses a Content value the specification does not name, the empty one included, as the parser of Analysis
     * Services refuses it. {@code DataIncludeDefaultSlicer} and {@code DataOmitDefaultSlicer} are no values of it.
     */
    static void checkContent(PropertyList properties) {
        String content = properties == null ? null : properties.getContent();
        if (content != null && !CONTENT_VALUES.contains(content.toLowerCase(Locale.ROOT))) {
            throw XmlaRefusedException.invalidPropertyValue("Content", content);
        }
    }

    /**
     * The Content property decides whether the inline schema travels with the rows.
     */
    static boolean schemaIncluded(PropertyList properties) {
        if (properties == null || properties.getContent() == null) {
            return true;
        }
        String content = properties.getContent();
        return !"Data".equalsIgnoreCase(content) && !"None".equalsIgnoreCase(content);
    }

    /**
     * And the other half of the same switch: whether the rows travel at all.
     * <p>
     * {@code Schema} means the shape without the data, and clients ask for it - for
     * a schema lookup and for {@code CommandBehavior.SchemaOnly}. Answering it with
     * every row is the expensive answer to a request for the cheap one.
     */
    static boolean dataIncluded(PropertyList properties) {
        if (properties == null || properties.getContent() == null) {
            return true;
        }
        String content = properties.getContent();
        return !"Schema".equalsIgnoreCase(content) && !"Metadata".equalsIgnoreCase(content)
                && !"None".equalsIgnoreCase(content);
    }

    /**
     * The single place the data half of Content is applied. Dropping the rows after
     * they were built wastes the work but keeps one rule in one place; the four
     * builders differ too much to each carry the flag.
     */
    private static RowsetResult applyContent(
            RowsetResult result, PropertyList properties) {
        if (!dataIncluded(properties)) {
            result.getRows().clear();
        }
        return result;
    }

    /**
     * A DMV query: SELECT against a {@code $SYSTEM} table. The table name is the
     * request type, the rows come from the same discover implementations a Discover
     * would reach, and the SELECT's column projection and WHERE are applied on top
     * - the bridge held a twenty-case copy of its discover wiring here, which one
     * dispatch replaces.
     */
    private EObject dmv(DmvQuery dmvQuery, Execute request, XmlaRequest context) {
        DmvStatement statement = dmvQuery.statement();
        String tableName = statement.table().toUpperCase(Locale.ROOT);
        RequestTypeEnum requestType = RequestTypeEnum.getByName(tableName);
        Optional<EClass> rowClass = RowsetCatalog.forRequestType(tableName);
        if (requestType == null || rowClass.isEmpty()) {
            throw new UnsupportedOperationException("the DMV table " + statement.table() + " is not served");
        }

        Discover discover = XmlaFactory.eINSTANCE.createDiscover();
        discover.setRequestType(requestType);
        if (request.getProperties() != null) {
            discover.setProperties(EcoreUtil.copy(request.getProperties()));
        }
        // SYSTEMRESTRICTSCHEMA restrictions become the Discover's restriction list -
        // the
        // same wire shape a real Discover carries, so the transport's restriction rules
        // apply to a DMV exactly as they do to a Discover.
        if (!statement.restrictions().isEmpty()) {
            discover.setRestrictions(XmlaFactory.eINSTANCE.createRestrictions());
            for (Restriction restriction : statement.restrictions()) {
                RestrictionEntry entry = XmlaFactory.eINSTANCE
                        .createRestrictionEntry();
                entry.setName(restriction.name());
                entry.setValue(literalText(restriction.value()));
                discover.getRestrictions().getRestrictionList().add(entry);
            }
        }
        List<EObject> rows = discoverer.discover(tableName, discover, context);

        List<Parameter> parameters = request.getParameters() == null ? List.of()
                : request.getParameters().getParameter();
        PropertyList properties = request.getProperties() == null ? null : request.getProperties().getPropertyList();
        return applyContent(RowsetResults.fromRows(rowClass.get(), rows, statement, parameters, schemaIncluded(properties)),
                properties);
    }

    private static String literalText(DmvLiteral literal) {
        if (literal instanceof StringLiteral text) {
            return text.value();
        }
        return ((NumericLiteral) literal).value().toPlainString();
    }

    private EObject drillThrough(DrillThrough drillThrough, PropertyList properties, String sessionId) {
        Connection connection = drillThrough.getQuery().getConnection();
        boolean enableRowCount = connection.getContext().getConfig().enableTotalCount();
        int[] rowCountSlot = enableRowCount ? new int[] { 0 } : null;
        Cube cube = drillThrough.getQuery().getCube();
        try {
            Scenario scenario = scenarios.of(sessionId);
            if (scenario == null) {
                scenario = connection.createScenario();
            }
            connection.setScenario(scenario);
            Supplier<EObject> run = () -> {
                ResultSet resultSet = null;
                org.eclipse.daanse.olap.api.execution.Statement statement = connection.createStatement();
                RunningStatements.Running entry = running.add(sessionId, connection.getId(), statement);
                try {
                    // The model carries no TableFields property (the api had one); nothing is
                    // passed.
                    resultSet = statement.executeQuery(drillThrough, Optional.empty(), rowCountSlot);
                    int rowCount = enableRowCount ? rowCountSlot[0] : -1;
                    return applyContent(RowsetResults.fromResultSet(resultSet, rowCount, schemaIncluded(properties)),
                            properties);
                } catch (SQLException e) {
                    throw new RuntimeException("Drill through SQL failed", e);
                } finally {
                    running.remove(entry);
                    if (resultSet != null) {
                        try {
                            resultSet.close();
                        } catch (SQLException ignored) {
                            // closing is best effort, as it was in the bridge
                        }
                    }
                }
            };
            // Read inside the bracket: the rows are the ones this session's fact
            // describes, and the fact goes back the moment they have been read.
            return cube == null ? run.get() : cube.withPendingRows(scenario.pendingRows(cube), run);
        } finally {
            connection.close();
        }
    }

    /**
     * A raw SQL statement, answered as a rowset.
     * <p>
     * The result set is drained here and everything behind it closed.
     * {@code SqlQuery.execute()} hands back a live result set and cannot close the
     * connection without closing the rows it just returned, so the obligation lands
     * on this side - one leaked pooled connection per statement otherwise.
     */
    private EObject sql(SqlQuery sqlQuery, PropertyList properties) {
        try (ResultSet rows = sqlQuery.execute()) {
            java.sql.Statement statement = rows.getStatement();
            try (java.sql.Connection connection = statement == null ? null : statement.getConnection()) {
                return applyContent(RowsetResults.fromResultSet(rows, -1, schemaIncluded(properties)), properties);
            }
        } catch (SQLException e) {
            throw new RuntimeException(e);
        }
    }

    /**
     * A Batch: every command in order, one entry per command in the
     * {@code xmla-m:results} answer. A command with nothing to say contributes an
     * {@code Emptyresult}, because a list cannot carry null.
     */
    private EObject batch(Batch batch, Execute request, XmlaRequest context) {
        Results results = MultipleResultsFactory.eINSTANCE
                .createResults();
        List<org.eclipse.daanse.xmla.model.xmla.Command> commands = batch.getCommand();
        for (org.eclipse.daanse.xmla.model.xmla.Command command : commands) {
            Execute single = XmlaFactory.eINSTANCE.createExecute();
            single.setCommand(EcoreUtil.copy(command));
            if (request.getProperties() != null) {
                single.setProperties(EcoreUtil.copy(request.getProperties()));
            }
            EObject result = execute(single, context);
            results.getResults().add(result != null ? result
                    : EmptyFactory.eINSTANCE.createEmptyresult());
        }
        return results;
    }

    private Locale locale(PropertyList properties) {
        if (lcidService != null) {
            Optional<Integer> lcid = properties == null ? Optional.empty()
                    : Optional.ofNullable(properties.getLocaleIdentifier());
            Optional<Locale> locale = lcidService.lcidToLocale(lcid);
            if (locale.isPresent()) {
                return locale.get();
            }
        }
        return Locale.getDefault();
    }
}
