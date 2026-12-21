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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.eclipse.daanse.olap.api.Context;
import org.eclipse.daanse.olap.api.connection.Connection;
import org.eclipse.daanse.olap.api.connection.ConnectionProps;
import org.eclipse.daanse.olap.xmla.connector.ContextListSupplyer;
import org.eclipse.daanse.olap.xmla.connector.session.SessionScenarios;
import org.eclipse.daanse.xmla.api.XmlaRequest;
import org.eclipse.daanse.xmla.model.xmla.Execute;
import org.eclipse.daanse.xmla.model.xmla.Properties;
import org.eclipse.daanse.xmla.model.xmla.PropertyList;
import org.eclipse.daanse.xmla.model.xmla.Statement;
import org.eclipse.daanse.xmla.model.xmla.XmlaFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * The roles an Execute opens its connection with are the ones the supplier
 * keeps for the caller, so one rule decides them for discover and execute
 * alike.
 */
class ExecuteRolesTest {

    private final ContextListSupplyer contexts = mock(ContextListSupplyer.class);
    private final Connection connection = mock(Connection.class);
    private final XmlaRequest caller = new XmlaRequest(() -> "someone", Set.of("reader", "employee"), Map.of(),
            "http://localhost/xmla", "127.0.0.1");
    private Context<?> context;
    private OlapExecute execute;

    @BeforeEach
    @SuppressWarnings({ "unchecked", "rawtypes" })
    void setUp() {
        Context raw = mock(Context.class);
        when(raw.getName()).thenReturn("Sales");
        when(raw.getConnection(any(ConnectionProps.class))).thenReturn(connection);
        context = raw;
        when(contexts.getContexts()).thenReturn(List.of(context));
        when(contexts.getContext("Sales")).thenReturn(Optional.of(context));
        when(contexts.rolesOf(caller, context)).thenReturn(List.of("reader"));
        execute = new OlapExecute(contexts, new SessionScenarios(), null, null);
    }

    @Test
    void aStatementRunsWithTheRolesTheSupplierKeeps() {
        // Stops the statement once its connection is open: the roles are what is asked here.
        when(connection.parseStatement(anyString())).thenThrow(new IllegalStateException("not parsed"));

        assertThatThrownBy(() -> execute.execute(statement("SELECT FROM [Sales]"), caller))
                .isInstanceOf(IllegalStateException.class);

        assertThat(rolesOpenedWith()).containsExactly("reader");
        verify(connection).close();
    }

    /**
     * A cancel opens no connection: one opened for it runs nothing, and a catalog that grants the caller no role
     * refuses it, which ended Power BI's session after its first query.
     */
    @Test
    void aCancelOpensNoConnection() {
        when(context.getConnection(any(ConnectionProps.class)))
                .thenThrow(new IllegalStateException("User doesn't have any roles assigned"));
        Execute cancel = XmlaFactory.eINSTANCE.createExecute();
        cancel.setCommand(XmlaFactory.eINSTANCE.createCancel());
        assertThat(execute.execute(cancel, caller)).as("the empty result").isNull();
        verify(context, never()).getConnection(any(ConnectionProps.class));
    }

    private List<String> rolesOpenedWith() {
        ArgumentCaptor<ConnectionProps> props = ArgumentCaptor.forClass(ConnectionProps.class);
        verify(context).getConnection(props.capture());
        return props.getValue().roles();
    }

    private static Execute statement(String text) {
        Statement statement = XmlaFactory.eINSTANCE.createStatement();
        statement.setStatement(text);
        PropertyList propertyList = XmlaFactory.eINSTANCE.createPropertyList();
        propertyList.setCatalog("Sales");
        Properties properties = XmlaFactory.eINSTANCE.createProperties();
        properties.setPropertyList(propertyList);
        Execute request = XmlaFactory.eINSTANCE.createExecute();
        request.setCommand(statement);
        request.setProperties(properties);
        return request;
    }
}
