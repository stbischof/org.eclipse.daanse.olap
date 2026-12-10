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
package org.eclipse.daanse.olap.xmla.connector.embedded.members;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.eclipse.daanse.olap.xmla.connector.embedded.slicer.ShopWorld;
import org.eclipse.daanse.xmla.model.rowset.multidimensional.MdschemaMembersRow;

/** The rows of MDSCHEMA_MEMBERS for the shop, restricted by name and value pairs. */
final class Members {

    private Members() {
    }

    static List<MdschemaMembersRow> of(ShopWorld shop, String... restrictions) {
        return shop.discover("MDSCHEMA_MEMBERS", restrictions(restrictions)).stream()
                .map(MdschemaMembersRow.class::cast).toList();
    }

    static List<MdschemaMembersRow> as(ShopWorld shop, String role, String... restrictions) {
        return shop.discoverAs(role, "MDSCHEMA_MEMBERS", restrictions(restrictions)).stream()
                .map(MdschemaMembersRow.class::cast).toList();
    }

    static List<String> names(List<MdschemaMembersRow> rows) {
        return rows.stream().map(MdschemaMembersRow::getMemberUniqueName).toList();
    }

    private static Map<String, String> restrictions(String... pairs) {
        Map<String, String> restrictions = new HashMap<>();
        restrictions.put("CATALOG_NAME", ShopWorld.CATALOG);
        restrictions.put("CUBE_NAME", ShopWorld.CUBE);
        for (int i = 0; i < pairs.length; i += 2) {
            if (pairs[i + 1] == null) {
                restrictions.remove(pairs[i]);
            } else {
                restrictions.put(pairs[i], pairs[i + 1]);
            }
        }
        return restrictions;
    }
}
