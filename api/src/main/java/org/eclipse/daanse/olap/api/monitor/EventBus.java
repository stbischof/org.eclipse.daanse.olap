/*
* Copyright (c) 2024 Contributors to the Eclipse Foundation.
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
package org.eclipse.daanse.olap.api.monitor;

import java.util.function.Consumer;

import org.eclipse.daanse.olap.api.monitor.event.Event;

public interface EventBus extends Consumer<Event> {

    /**
     * Accepts an Event
     *
     * @param event the event
     */
    @Override
    void accept(Event event);

}
