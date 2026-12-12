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
package org.eclipse.daanse.olap.xmla.connector.embedded.testkit;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.eclipse.daanse.olap.api.Context;
import org.eclipse.daanse.olap.api.ContextGroup;
import org.eclipse.daanse.olap.testkit.world.World;
import org.eclipse.daanse.olap.xmla.connector.OlapXmlaConnector;
import org.eclipse.daanse.olap.xmla.connector.embedded.EmbeddedXmla;
import org.eclipse.daanse.xmla.api.XmlaRequest;
import org.eclipse.daanse.xmla.model.xmla.Discover;
import org.eclipse.daanse.xmla.model.xmla.PropertyList;
import org.eclipse.daanse.xmla.model.xmla.RequestTypeEnum;
import org.eclipse.daanse.xmla.model.xmla.RestrictionEntry;
import org.eclipse.daanse.xmla.model.xmla.XmlaFactory;

/**
 * Worlds behind the embedded XMLA connector, one catalog each, asked the way a client asks: a Discover answers
 * readable rows, for example {@code XmlaWorld.of(shop).discover("MDSCHEMA_CUBES", Map.of()).column("CUBE_NAME")}.
 *
 * <p>
 * A request without a caller comes from an anonymous one. The worlds are the test's to close.
 */
public final class XmlaWorld {

    private final OlapXmlaConnector connector;

    private XmlaWorld(List<World> worlds) {
        List<Context<?>> contexts = new ArrayList<>();
        worlds.forEach(world -> contexts.add(world.context()));
        ContextGroup group = () -> contexts;
        this.connector = EmbeddedXmla.connector(group);
    }

    /** The connector serving these worlds, each as the catalog of its name. */
    public static XmlaWorld of(World... worlds) {
        return new XmlaWorld(List.of(worlds));
    }

    /** The connector serving the worlds, for a request the readable rowsets do not cover. */
    public OlapXmlaConnector connector() {
        return connector;
    }

    /** One rowset, without a Catalog property, as a client asks before it has chosen a catalog. */
    public Rowset discover(String requestType, Map<String, String> restrictions) {
        return discover(requestType, restrictions, null, XmlaRequest.anonymous());
    }

    /** One rowset with the Catalog property, as a connected client asks. */
    public Rowset discover(String requestType, Map<String, String> restrictions, String catalog) {
        return discover(requestType, restrictions, catalog, XmlaRequest.anonymous());
    }

    /** One rowset with the Catalog property ({@code null} for none), asked by this caller. */
    public Rowset discover(String requestType, Map<String, String> restrictions, String catalog, XmlaRequest caller) {
        Discover request = request(requestType, restrictions, catalog);
        return Rowset.of(request.getRequestType().getLiteral(), connector.discover(request, caller));
    }

    private static Discover request(String requestType, Map<String, String> restrictions, String catalog) {
        XmlaFactory factory = XmlaFactory.eINSTANCE;
        RequestTypeEnum type = RequestTypeEnum.get(requestType);
        if (type == null) {
            throw new IllegalArgumentException("no rowset is called " + requestType);
        }
        Discover request = factory.createDiscover();
        request.setRequestType(type);
        request.setRestrictions(factory.createRestrictions());
        restrictions.forEach((name, value) -> {
            RestrictionEntry entry = factory.createRestrictionEntry();
            entry.setName(name);
            entry.setValue(value);
            request.getRestrictions().getRestrictionList().add(entry);
        });
        if (catalog != null) {
            PropertyList properties = factory.createPropertyList();
            properties.setCatalog(catalog);
            request.setProperties(factory.createProperties());
            request.getProperties().setPropertyList(properties);
        }
        return request;
    }
}
