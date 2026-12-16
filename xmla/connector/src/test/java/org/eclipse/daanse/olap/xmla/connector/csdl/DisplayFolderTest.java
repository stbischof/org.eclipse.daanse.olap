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
package org.eclipse.daanse.olap.xmla.connector.csdl;

import static org.assertj.core.api.Assertions.assertThat;

import org.eclipse.daanse.olap.xmla.connector.discover.csdl.DisplayFolderBuilder;
import org.eclipse.daanse.xmla.model.csdl.v2.bi.BiFactory;
import org.eclipse.daanse.xmla.model.csdl.v2.bi.TDisplayFolder;
import org.eclipse.daanse.xmla.model.csdl.v2.bi.TEntityType;
import org.eclipse.daanse.xmla.model.csdl.v2.bi.THierarchyRef;
import org.eclipse.daanse.xmla.model.csdl.v2.bi.TPropertyRef;
import org.junit.jupiter.api.Test;

/** The folders a client groups the fields of an entity by. */
class DisplayFolderTest {

    private final DisplayFolderBuilder folders = new DisplayFolderBuilder();

    private static TEntityType entity() {
        return BiFactory.eINSTANCE.createTEntityType();
    }

    @Test
    void aPathOfOneSegmentIsOneFolderOfThatName() {
        TEntityType entity = entity();

        folders.forHierarchy(entity, "Money", "Grid_Grid");

        assertThat(entity.getDisplayFolders().getDisplayFolder()).extracting(TDisplayFolder::getName)
                .containsExactly("Money");
    }

    @Test
    void anElementWithoutAFolderIsInNone() {
        TEntityType entity = entity();

        folders.forProperty(entity, "", "Grid_Grid");
        folders.forProperty(entity, null, "Grid_Grid");

        assertThat(entity.getDisplayFolders()).isNull();
    }

    @Test
    void aPathOfTwoSegmentsIsAFolderInsideAFolder() {
        TEntityType entity = entity();

        folders.forHierarchy(entity, "a\\b", "Grid_Grid");

        assertThat(entity.getDisplayFolders().getDisplayFolder()).extracting(TDisplayFolder::getName)
                .containsExactly("a");
        assertThat(entity.getDisplayFolders().getDisplayFolder().get(0).getDisplayFolder())
                .extracting(TDisplayFolder::getName).containsExactly("b");
    }

    @Test
    void twoElementsInTheSamePathShareOneFolder() {
        TEntityType entity = entity();

        folders.forHierarchy(entity, "a\\b", "Grid_Grid");
        folders.forHierarchy(entity, "a\\b", "Grid_Flat");

        assertThat(entity.getDisplayFolders().getDisplayFolder()).extracting(TDisplayFolder::getName)
                .containsExactly("a");
    }

    @Test
    void theInnermostFolderNamesTheHierarchyThatBelongsInIt() {
        TEntityType entity = entity();

        folders.forHierarchy(entity, "a\\Money", "Grid_Grid");

        assertThat(entity.getDisplayFolders().getDisplayFolder().get(0).getDisplayFolder().get(0)
                .getHierarchyRef()).extracting(THierarchyRef::getName).containsExactly("Grid_Grid");
    }

    @Test
    void theInnermostFolderNamesThePropertyThatBelongsInIt() {
        TEntityType entity = entity();

        folders.forProperty(entity, "Money", "Store_City_Size");

        assertThat(entity.getDisplayFolders().getDisplayFolder().get(0).getPropertyRef())
                .extracting(TPropertyRef::getName).containsExactly("Store_City_Size");
    }
}
