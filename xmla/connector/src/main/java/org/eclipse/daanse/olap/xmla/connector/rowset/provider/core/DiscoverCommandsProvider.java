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

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import org.eclipse.daanse.olap.xmla.connector.ContextListSupplyer;
import org.eclipse.daanse.xmla.api.RowsetProvider;
import org.eclipse.daanse.xmla.api.RowsetScope;
import org.eclipse.daanse.xmla.api.XmlaSession;
import org.eclipse.daanse.xmla.api.XmlaSessionHandler;
import org.eclipse.daanse.xmla.model.rowset.server.DiscoverCommandsRow;
import org.eclipse.daanse.xmla.model.rowset.server.RowsetServerFactory;
import org.eclipse.emf.ecore.EObject;
import org.osgi.service.component.annotations.Component;
import org.osgi.service.component.annotations.Reference;
import org.osgi.service.component.annotations.ReferenceCardinality;
import org.osgi.service.component.annotations.ReferencePolicyOption;
import org.osgi.service.component.annotations.ServiceScope;

/**
 * {@code DISCOVER_COMMANDS}: the command each session ran last, or runs now -- its text, when it began, and when it
 * ended if it has. A caller sees the commands of its own sessions, an administrator those of every session, as
 * {@code DISCOVER_SESSIONS} does. A session that has run nothing yet has no row.
 * <p>
 * The columns of what a command cost -- CPU time, reads, writes -- are zero, as Analysis Services reports a command
 * that read nothing from disk: this server does not measure them.
 */
@Component(service = RowsetProvider.class, scope = ServiceScope.PROTOTYPE,
        property = RowsetProvider.PROPERTY_REQUEST_TYPE + "=DISCOVER_COMMANDS")
public class DiscoverCommandsProvider implements RowsetProvider<ContextListSupplyer> {

    @Reference(cardinality = ReferenceCardinality.OPTIONAL, policyOption = ReferencePolicyOption.GREEDY)
    private volatile XmlaSessionHandler sessions;

    public DiscoverCommandsProvider() {
        // for Declarative Services, which injects the handler
    }

    /** For an embedded host, which holds the sessions itself. */
    public DiscoverCommandsProvider(XmlaSessionHandler sessions) {
        this.sessions = sessions;
    }

    @Override
    public List<EObject> rows(RowsetScope<ContextListSupplyer> scope) {
        XmlaSessionHandler held = sessions;
        if (held == null) {
            return List.of();
        }
        Instant now = Instant.now();
        boolean everyone = DiscoverSessionsProvider.administers(scope);
        List<EObject> rows = new ArrayList<>();
        for (XmlaSession session : held.sessions()) {
            if (everyone || DiscoverSessionsProvider.belongsTo(session, scope.caller())) {
                session.lastCommandStartedAt().ifPresent(started -> rows.add(rowOf(session, started, now)));
            }
        }
        return rows;
    }

    private static DiscoverCommandsRow rowOf(XmlaSession session, Instant started, Instant now) {
        DiscoverCommandsRow row = RowsetServerFactory.eINSTANCE.createDiscoverCommandsRow();
        row.setSessionCommandCount((int) Math.min(session.commandCount(), Integer.MAX_VALUE));
        row.setCommandStartTime(DiscoverSessionsProvider.utc(started));
        // a command that still runs has run until now; one that ended, until its end
        Instant until = session.busy() ? now : session.lastCommandEndedAt().orElse(now);
        row.setCommandElapsedTimeMs(Math.max(Duration.between(started, until).toMillis(), 0L));
        row.setCommandCpuTimeMs(0L);
        row.setCommandReads(0L);
        row.setCommandReadKb(0L);
        row.setCommandWrites(0L);
        row.setCommandWriteKb(0L);
        row.setCommandText(session.lastCommand().orElse(""));
        if (!session.busy()) {
            session.lastCommandEndedAt().ifPresent(ended -> row.setCommandEndTime(DiscoverSessionsProvider.utc(ended)));
        }
        return row;
    }
}
