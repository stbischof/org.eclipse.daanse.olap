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
package org.eclipse.daanse.olap.xmla.connector.rowset.provider.core;

import java.math.BigInteger;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.eclipse.daanse.olap.xmla.connector.ContextListSupplyer;
import org.eclipse.daanse.xmla.api.RowsetProvider;
import org.eclipse.daanse.xmla.api.RowsetScope;
import org.eclipse.daanse.xmla.api.XmlaSession;
import org.eclipse.daanse.xmla.api.XmlaSessionHandler;
import org.eclipse.daanse.xmla.api.XmlaSessionRequest;
import org.eclipse.daanse.xmla.model.rowset.server.DaanseschemaSessionRequestsRow;
import org.eclipse.daanse.xmla.model.rowset.server.RowsetServerFactory;
import org.eclipse.emf.ecore.EObject;
import org.osgi.service.component.annotations.Component;
import org.osgi.service.component.annotations.Reference;
import org.osgi.service.component.annotations.ReferenceCardinality;
import org.osgi.service.component.annotations.ReferencePolicyOption;
import org.osgi.service.component.annotations.ServiceScope;

/**
 * {@code DAANSESCHEMA_SESSION_REQUESTS}: the latest requests of each of the caller's sessions and how each was
 * answered, the oldest first -- what {@code DISCOVER_SESSIONS} and {@code DISCOVER_COMMANDS} cannot tell, as they hold
 * only the last command of a session. A caller sees the requests of its own sessions, an administrator those of
 * every session, as {@code DISCOVER_SESSIONS} does; the request asking is not among them, as it is kept once it is
 * answered.
 * <p>
 * Restricted by {@code SESSION_ID} and by {@code REQUEST_ID}, the {@code DbpropMsmdRequestID} a client sent.
 */
@Component(service = RowsetProvider.class, scope = ServiceScope.PROTOTYPE,
        property = RowsetProvider.PROPERTY_REQUEST_TYPE + "=DAANSESCHEMA_SESSION_REQUESTS")
public class DaanseschemaSessionRequestsProvider implements RowsetProvider<ContextListSupplyer> {

    private static final String XMLA = "urn:schemas-microsoft-com:xml-analysis";

    @Reference(cardinality = ReferenceCardinality.OPTIONAL, policyOption = ReferencePolicyOption.GREEDY)
    private volatile XmlaSessionHandler sessions;

    public DaanseschemaSessionRequestsProvider() {
        // for Declarative Services, which injects the handler
    }

    /** For an embedded host, which holds the sessions itself. */
    public DaanseschemaSessionRequestsProvider(XmlaSessionHandler sessions) {
        this.sessions = sessions;
    }

    @Override
    public List<EObject> rows(RowsetScope<ContextListSupplyer> scope) {
        XmlaSessionHandler held = sessions;
        if (held == null) {
            return List.of();
        }
        Optional<String> sessionId = scope.restrictions().value("SESSION_ID");
        Optional<String> requestId = scope.restrictions().value("REQUEST_ID");
        boolean everyone = DiscoverSessionsProvider.administers(scope);
        List<EObject> rows = new ArrayList<>();
        for (XmlaSession session : held.sessions()) {
            if (!everyone && !DiscoverSessionsProvider.belongsTo(session, scope.caller())
                    || sessionId.filter(wanted -> !wanted.equals(session.id())).isPresent()) {
                continue;
            }
            for (XmlaSessionRequest request : session.requests()) {
                if (requestId.filter(wanted -> !wanted.equals(request.requestId())).isEmpty()) {
                    rows.add(rowOf(session.id(), request));
                }
            }
        }
        return rows;
    }

    private static DaanseschemaSessionRequestsRow rowOf(String sessionId, XmlaSessionRequest request) {
        DaanseschemaSessionRequestsRow row = RowsetServerFactory.eINSTANCE.createDaanseschemaSessionRequestsRow();
        row.setSessionId(sessionId);
        row.setRequestOrdinal(request.ordinal());
        row.setRequestId(request.requestId());
        row.setMethod(request.method());
        row.setRequestType(request.requestType());
        row.setCatalogName(request.catalog());
        row.setRestrictions(listed("RestrictionList", request.restrictions()));
        row.setProperties(listed("PropertyList", request.properties()));
        row.setCommandText(request.commandText());
        if (request.startedAt() != null) {
            row.setStartTime(DiscoverSessionsProvider.utc(request.startedAt()));
        }
        if (request.endedAt() != null) {
            row.setEndTime(DiscoverSessionsProvider.utc(request.endedAt()));
        }
        if (request.startedAt() != null && request.endedAt() != null) {
            row.setElapsedTimeMs(BigInteger
                    .valueOf(Math.max(Duration.between(request.startedAt(), request.endedAt()).toMillis(), 0L)));
        }
        row.setSucceeded(request.succeeded());
        row.setErrorCode(request.errorCode());
        row.setErrorDescription(request.error());
        return row;
    }

    /** Names and values as the XMLA element that carried them, or nothing for none. */
    private static String listed(String element, Map<String, String> entries) {
        if (entries.isEmpty()) {
            return null;
        }
        StringBuilder xml = new StringBuilder("<").append(element).append(" xmlns=\"").append(XMLA).append("\">");
        entries.forEach((name, value) -> xml.append('<').append(name).append('>').append(escaped(value)).append("</")
                .append(name).append('>'));
        return xml.append("</").append(element).append('>').toString();
    }

    private static String escaped(String text) {
        StringBuilder out = new StringBuilder(text.length());
        for (char each : text.toCharArray()) {
            switch (each) {
            case '<' -> out.append("&lt;");
            case '>' -> out.append("&gt;");
            case '&' -> out.append("&amp;");
            default -> out.append(each);
            }
        }
        return out.toString();
    }
}
