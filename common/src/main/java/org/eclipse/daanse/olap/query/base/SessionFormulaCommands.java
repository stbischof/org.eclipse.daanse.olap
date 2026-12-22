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
package org.eclipse.daanse.olap.query.base;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import org.eclipse.daanse.mdx.model.api.expression.CompoundId;
import org.eclipse.daanse.mdx.model.api.expression.MdxExpression;
import org.eclipse.daanse.mdx.model.api.expression.NameObjectIdentifier;
import org.eclipse.daanse.mdx.model.api.select.CreateMemberBodyClause;
import org.eclipse.daanse.mdx.model.api.select.CreateSetBodyClause;
import org.eclipse.daanse.mdx.model.api.select.MemberPropertyDefinition;
import org.eclipse.daanse.mdx.model.api.select.SelectWithClause;
import org.eclipse.daanse.olap.api.connection.Connection;
import org.eclipse.daanse.olap.api.connection.SessionFormulas;
import org.eclipse.daanse.olap.api.connection.SessionFormulas.Entry;
import org.eclipse.daanse.olap.api.connection.SessionFormulas.Kind;
import org.eclipse.daanse.olap.api.element.Catalog;
import org.eclipse.daanse.olap.api.element.Cube;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.exception.OlapRuntimeException;
import org.eclipse.daanse.olap.api.execution.Statement;
import org.eclipse.daanse.olap.api.query.Validator;
import org.eclipse.daanse.olap.api.query.component.AxisOrdinal;
import org.eclipse.daanse.olap.api.query.component.CellProperty;
import org.eclipse.daanse.olap.api.query.component.CreateFormula;
import org.eclipse.daanse.olap.api.query.component.DropFormula;
import org.eclipse.daanse.olap.api.query.component.Expression;
import org.eclipse.daanse.olap.api.query.component.Formula;
import org.eclipse.daanse.olap.api.query.component.Query;
import org.eclipse.daanse.olap.api.query.component.QueryAxis;
import org.eclipse.daanse.olap.api.query.component.Subcube;
import org.eclipse.daanse.olap.api.result.Position;
import org.eclipse.daanse.olap.api.result.Result;
import org.eclipse.daanse.olap.api.result.SubtotalVisibility;
import org.eclipse.daanse.olap.common.Util;
import org.eclipse.daanse.olap.query.component.IdImpl;
import org.eclipse.daanse.olap.query.component.QueryAxisImpl;
import org.eclipse.daanse.olap.query.component.SubcubeImpl;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Runs CREATE MEMBER, CREATE SET, DROP MEMBER and DROP SET against the session formulas of a connection, as
 * Analysis Services runs them: a name the session already has is refused; a new object is checked against the
 * cube together with what the session already holds; a static set (the default) is evaluated once, in the
 * cube's default context, and kept as the set of members it held then, a dynamic one is evaluated in the
 * context of each query; an object another one still reads cannot be dropped. The wording of the refusals is
 * Analysis Services'.
 */
public final class SessionFormulaCommands {

    private static final Logger LOGGER = LoggerFactory.getLogger(SessionFormulaCommands.class);

    private SessionFormulaCommands() {
    }

    /** A session object as a query of its cube reads it: the member or set it stands for. */
    public record Resolved(Entry entry, Formula formula) {
    }

    /**
     * The objects the connection's session created for that cube, resolved as a query of the cube resolves them, in
     * the order they were created; the schema rowsets read them from here. A catalog read anew may no longer hold what
     * an object names: then none of the session's objects is listed, rather than the rowset failing.
     */
    public static List<Resolved> resolved(Connection connection, Cube cube) {
        if (sessionOf(connection, cube.getName()).isEmpty()) {
            return List.of();
        }
        List<Entry> entries = current(connection, cube, connection.getSessionFormulas());
        Formula[] formulas;
        try {
            Query query = query(connection, cube, bodiesOf(entries), null);
            formulas = query.getFormulas();
            // a set is resolved where a query names it; this query names none, so each is resolved here, for the
            // hierarchies its row lists
            Validator validator = query.createValidator();
            for (Formula formula : formulas) {
                if (!formula.isMember()) {
                    formula.getNamedSet().validate(validator);
                }
            }
        } catch (RuntimeException noLongerResolves) {
            return List.of();
        }
        List<Resolved> resolved = new ArrayList<>(entries.size());
        for (int i = 0; i < entries.size() && i < formulas.length; i++) {
            resolved.add(new Resolved(entries.get(i), formulas[i]));
        }
        return resolved;
    }

    /**
     * Keeps a member or set for the later statements of the connection's session.
     *
     * @param requestCube the cube the request names (its Cube property), for CURRENTCUBE; may be {@code null}
     */
    public static void create(Connection connection, CreateFormula command, String requestCube) {
        Cube cube = cubeOf(connection, command.getCubeName(), requestCube);
        SessionFormulas store = connection.getSessionFormulas();
        List<SelectWithClause> clauses = bodiesOf(current(connection, cube, store));
        SelectWithClause body = command.getBody();
        Kind kind = kindOf(body);
        IdImpl id = MdxToQueryConverter.getId(compoundIdOf(body));
        String name = id.toString();
        String shortName = lastName(id);
        if (store.find(cube.getName(), kind, name) != null) {
            throw new OlapRuntimeException(kind == Kind.MEMBER
                    ? "The '" + shortName + "' calculated member cannot be created because a calculated member with"
                            + " the same name already exists."
                    : "The '" + shortName + "' named set cannot be created because a set with the same name already"
                            + " exists.");
        }
        clauses.add(body);
        boolean evaluateOnce = kind == Kind.SET && !command.isDynamic();
        // resolved together with what the session holds: a name nobody has fails here, as it fails in SSAS
        Query query = query(connection, cube, clauses,
                evaluateOnce ? MdxToQueryConverter.getExpression(((CreateSetBodyClause) body).expression()) : null);
        String expression = Util.unparse(MdxToQueryConverter.getExpression(expressionOf(body)));
        SelectWithClause kept = body;
        if (evaluateOnce) {
            kept = new KeptSet(((CreateSetBodyClause) body).compoundId(),
                    literalOf(connection, connection.execute(query)),
                    ((CreateSetBodyClause) body).memberPropertyDefinitions());
        }
        boolean hidden = kind == Kind.SET ? command.isHidden() : !visible(body);
        store.put(new Entry(cube.getName(), kind, name, kept, hidden, kind == Kind.SET && command.isDynamic(),
                expression));
        // the new object was resolved together with all the others, against this catalog
        store.checkedAgainst(cube.getName(), connection.getCatalog());
    }

    /**
     * Forgets members or sets of the connection's session, one name after the other, as Analysis Services
     * drops them: a name the session does not have, or one another object still reads, ends the statement,
     * and the names before it are gone.
     *
     * @param requestCube the cube the request names (its Cube property), for CURRENTCUBE; may be {@code null}
     */
    public static void drop(Connection connection, DropFormula command, String requestCube) {
        SessionFormulas store = connection.getSessionFormulas();
        for (DropFormula.Name named : command.getNames()) {
            Cube cube = cubeOf(connection, named.cube(), requestCube);
            current(connection, cube, store);
            String written = named.name();
            IdImpl id = new IdImpl(Util.parseIdentifier(written));
            Entry entry = store.find(cube.getName(), command.getKind(), id.toString());
            if (entry == null) {
                throw new OlapRuntimeException(command.getKind() == Kind.SET
                        ? "The " + lastName(id) + " named set does not exist."
                        : "The '[" + lastName(id) + "]' member was not found in the cube when the string, " + written
                                + ", was parsed.");
            }
            List<Entry> staying = new ArrayList<>(store.of(cube.getName()));
            staying.remove(entry);
            if (!staying.isEmpty()) {
                try {
                    query(connection, cube, bodiesOf(staying), null);
                } catch (RuntimeException readsIt) {
                    throw new OlapRuntimeException("Unable to drop the object '"
                            + lastName(MdxToQueryConverter.getId(compoundIdOf(entry.body())))
                            + "', because it is referenced by at least one another object.");
                }
            }
            store.remove(entry);
        }
    }

    /**
     * The WITH clauses of a query of that cube: the session's objects first, then the query's own. A member the query
     * defines itself takes the place of the session's of the same name; a set the query names like one of the
     * session's is refused (Analysis Services: "cannot be created because a set with the same name already exists").
     */
    static List<? extends SelectWithClause> withSessionFormulas(Statement statement, Subcube subcube,
            List<? extends SelectWithClause> own) {
        Connection connection = statement == null ? null : statement.getDaanseConnection();
        String cube = subcube == null ? null : subcube.getCubeName();
        if (connection == null || cube == null) {
            return own;
        }
        if (sessionOf(connection, cube).isEmpty()) {
            return own;
        }
        Cube sessionCube = connection.getCatalog().lookupCube(cube).orElse(null);
        if (sessionCube == null) {
            return own;
        }
        List<Entry> session = current(connection, sessionCube, connection.getSessionFormulas());
        Set<String> ownMembers = new HashSet<>();
        Set<String> ownSets = new HashSet<>();
        if (own != null) {
            for (SelectWithClause clause : own) {
                if (clause instanceof CreateMemberBodyClause || clause instanceof CreateSetBodyClause) {
                    String name = MdxToQueryConverter.getId(compoundIdOf(clause)).toString().toLowerCase(Locale.ROOT);
                    (clause instanceof CreateMemberBodyClause ? ownMembers : ownSets).add(name);
                }
            }
        }
        List<SelectWithClause> clauses = new ArrayList<>();
        for (Entry entry : session) {
            String name = entry.name().toLowerCase(Locale.ROOT);
            if (entry.kind() == Kind.SET && ownSets.contains(name)) {
                throw new OlapRuntimeException("The '" + lastName(MdxToQueryConverter.getId(compoundIdOf(entry.body())))
                        + "' named set cannot be created because a set with the same name already exists.");
            }
            if (entry.kind() == Kind.MEMBER && ownMembers.contains(name)) {
                continue;
            }
            clauses.add(entry.body());
        }
        if (own != null) {
            clauses.addAll(own);
        }
        return clauses;
    }

    /**
     * What the session holds for that cube, checked against the connection's catalog. A catalog read anew (the mapping
     * changed, the cache was cleared) may no longer hold what an object names; the objects are then resolved again in
     * the order they were created, and one that no longer resolves is dropped, and with it the objects that read it.
     * Each drop is logged as a warning: the session lives on, but not silently smaller.
     */
    private static List<Entry> current(Connection connection, Cube cube, SessionFormulas store) {
        List<Entry> entries = store.of(cube.getName());
        Catalog catalog = connection.getCatalog();
        if (entries.isEmpty() || store.checkedAgainst(cube.getName()) == catalog) {
            return entries;
        }
        try {
            query(connection, cube, bodiesOf(entries), null);
        } catch (RuntimeException someNoLongerResolve) {
            List<Entry> kept = new ArrayList<>();
            for (Entry entry : entries) {
                List<SelectWithClause> clauses = bodiesOf(kept);
                clauses.add(entry.body());
                try {
                    query(connection, cube, clauses, null);
                    kept.add(entry);
                } catch (RuntimeException noLongerResolves) {
                    // the client learns of it only at the next name it sends; the log says when and why it went
                    LOGGER.warn("The session's {} '{}' of cube '{}' no longer resolves against the catalog read anew"
                            + " and is dropped: {}", entry.kind() == Kind.SET ? "set" : "member", entry.name(),
                            cube.getName(), noLongerResolves.getMessage());
                    store.remove(entry);
                }
            }
            entries = kept;
        }
        store.checkedAgainst(cube.getName(), catalog);
        return entries;
    }

    /** What the connection's session holds for that cube; a connection that keeps no session formulas holds none. */
    private static List<Entry> sessionOf(Connection connection, String cube) {
        SessionFormulas store = connection.getSessionFormulas();
        return store == null ? List.of() : store.of(cube);
    }

    private static Cube cubeOf(Connection connection, String named, String requestCube) {
        String cubeName = named != null ? named : requestCube;
        if (cubeName == null) {
            throw new OlapRuntimeException("No cube specified. A cube must be specified for this command to work.");
        }
        return connection.getCatalog().lookupCube(cubeName).orElseThrow(() -> new OlapRuntimeException(
                "The " + cubeName + " cube either does not exist or has not been processed."));
    }

    /** A query of the cube with these WITH clauses and, when given, one axis over the expression. */
    private static Query query(Connection connection, Cube cube, List<SelectWithClause> clauses,
            Expression axis) {
        Formula[] formulas = MdxToQueryConverter.convertFormulaList(clauses).toArray(Formula[]::new);
        QueryAxis[] axes = axis == null ? new QueryAxis[0]
                : new QueryAxis[] { new QueryAxisImpl(false, axis, AxisOrdinal.StandardAxisOrdinal.COLUMNS,
                        SubtotalVisibility.Undefined) };
        Subcube subcube = new SubcubeImpl(cube.getName(), null, null, null);
        return new QueryProviderImpl().createQuery(connection.getInternalStatement(), formulas, axes, subcube, null,
                new CellProperty[0], false);
    }

    /** The set of the members a result's first axis held, as an MDX set literal. */
    private static MdxExpression literalOf(Connection connection, Result result) {
        StringBuilder text = new StringBuilder("{");
        boolean first = true;
        for (Position position : result.getAxes()[0].getPositions()) {
            text.append(first ? "" : ", ");
            first = false;
            if (position.size() == 1) {
                text.append(position.get(0).getUniqueName());
            } else {
                text.append('(');
                for (int i = 0; i < position.size(); i++) {
                    Member member = position.get(i);
                    text.append(i == 0 ? "" : ", ").append(member.getUniqueName());
                }
                text.append(')');
            }
        }
        text.append('}');
        try {
            return connection.getContext().getMdxParserProvider()
                    .newParser(text.toString(), connection.getContext().getFunctionService().getPropertyWords())
                    .parseExpression();
        } catch (Exception e) {
            throw new OlapRuntimeException("The members of the set could not be kept: " + text, e);
        }
    }

    private static List<SelectWithClause> bodiesOf(List<Entry> entries) {
        List<SelectWithClause> bodies = new ArrayList<>(entries.size());
        entries.forEach(entry -> bodies.add(entry.body()));
        return bodies;
    }

    private static Kind kindOf(SelectWithClause body) {
        if (body instanceof CreateMemberBodyClause) {
            return Kind.MEMBER;
        }
        if (body instanceof CreateSetBodyClause) {
            return Kind.SET;
        }
        throw new OlapRuntimeException("Only a member or a set can be created in a session: " + body);
    }

    private static CompoundId compoundIdOf(SelectWithClause body) {
        return body instanceof CreateMemberBodyClause member ? member.compoundId()
                : ((CreateSetBodyClause) body).compoundId();
    }

    private static MdxExpression expressionOf(SelectWithClause body) {
        return body instanceof CreateMemberBodyClause member ? member.expression()
                : ((CreateSetBodyClause) body).expression();
    }

    /** Whether a member says VISIBLE = 0 (or false); a member without the property is visible. */
    private static boolean visible(SelectWithClause body) {
        if (!(body instanceof CreateMemberBodyClause member) || member.memberPropertyDefinitions() == null) {
            return true;
        }
        for (MemberPropertyDefinition property : member.memberPropertyDefinitions()) {
            if (property.objectIdentifier() instanceof NameObjectIdentifier named
                    && "VISIBLE".equalsIgnoreCase(named.name())) {
                String value = Util.unparse(MdxToQueryConverter.getExpression(property.expression())).trim();
                return !("0".equals(value) || "false".equalsIgnoreCase(value));
            }
        }
        return true;
    }

    /** A static set as the session keeps it: its name and the set of the members it held when it was created. */
    private record KeptSet(CompoundId compoundId, MdxExpression expression,
            List<? extends MemberPropertyDefinition> memberPropertyDefinitions) implements CreateSetBodyClause {
    }

    private static String lastName(IdImpl id) {
        String[] names = id.toStringArray();
        return names[names.length - 1];
    }
}
