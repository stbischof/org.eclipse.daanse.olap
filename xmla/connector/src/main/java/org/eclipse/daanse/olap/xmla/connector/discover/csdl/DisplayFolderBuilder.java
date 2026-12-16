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
 */
package org.eclipse.daanse.olap.xmla.connector.discover.csdl;

import java.util.Arrays;
import java.util.List;

import org.eclipse.daanse.xmla.model.csdl.v2.bi.BiFactory;
import org.eclipse.daanse.xmla.model.csdl.v2.bi.TDisplayFolder;
import org.eclipse.daanse.xmla.model.csdl.v2.bi.TEntityType;
import org.eclipse.daanse.xmla.model.csdl.v2.bi.THierarchyRef;
import org.eclipse.daanse.xmla.model.csdl.v2.bi.TPropertyRef;

/**
 * The display-folder paths a client groups hierarchies and properties by in its
 * field list.
 */
public class DisplayFolderBuilder {

    private static BiFactory biFactory = BiFactory.eINSTANCE;

    public void forHierarchy(TEntityType biEntity, String displayFolder, String name) {
        TDisplayFolder folder = folderOfPath(biEntity, displayFolder);
        if (folder != null) {
            THierarchyRef hierarchy = biFactory.createTHierarchyRef();
            hierarchy.setName(name);
            folder.getHierarchyRef().add(hierarchy);
        }
    }

    public void forProperty(TEntityType biEntity, String displayFolder, String name) {
        TDisplayFolder folder = folderOfPath(biEntity, displayFolder);
        if (folder != null) {
            TPropertyRef property = biFactory.createTPropertyRef();
            property.setName(name);
            folder.getPropertyRef().add(property);
        }
    }

    /**
     * The innermost folder of the path, made where it is not there yet: a\b is one folder a holding
     * one folder b, and two elements of the same path share the one folder rather than writing it
     * twice.
     *
     * @param biEntity the entity the folders hang on
     * @param displayFolder the path, its segments parted by a backslash or a slash
     * @return the innermost folder, or null when there is no path
     */
    private TDisplayFolder folderOfPath(TEntityType biEntity, String displayFolder) {
        List<String> segments = getFolders(displayFolder);
        if (segments.isEmpty()) {
            return null;
        }
        if (biEntity.getDisplayFolders() == null) {
            biEntity.setDisplayFolders(biFactory.createTDisplayFolders());
        }
        List<TDisplayFolder> inside = biEntity.getDisplayFolders().getDisplayFolder();
        TDisplayFolder folder = null;
        for (String segment : segments) {
            folder = named(inside, segment);
            inside = folder.getDisplayFolder();
        }
        return folder;
    }

    private static TDisplayFolder named(List<TDisplayFolder> inside, String name) {
        for (TDisplayFolder folder : inside) {
            if (name.equals(folder.getName())) {
                return folder;
            }
        }
        TDisplayFolder folder = biFactory.createTDisplayFolder();
        folder.setName(name);
        inside.add(folder);
        return folder;
    }

    private List<String> getFolders(String displayFolder) {
        if (displayFolder == null || displayFolder.isBlank()) {
            return List.of();
        }
        return Arrays.asList(displayFolder.split("[\\\\/]"));
    }
}
